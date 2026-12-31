package com.example.data

import com.example.model.AiCallUsageMetadata
import com.example.model.AiErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Direct OpenAI-compatible client for Qiniu Cloud AI (`https://api.qnaigc.com/v1/chat/completions`,
 * model `qiniu/conatus-free`). Uses Bearer API Key authentication stored locally via Android Keystore.
 */
class QiniuChatClient(baseClient: OkHttpClient? = null) {

    private val client: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectionPool(ConnectionPool(2, 30, TimeUnit.SECONDS))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(55, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun generateContent(
        apiKey: String,
        systemInstruction: String,
        userPrompt: String,
        maxOutputTokens: Int = 1024,
        jsonOutput: Boolean = false
    ): GeminiGenerationResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw GeminiApiException(
                kind = AiErrorKind.MISSING_KEY,
                message = "请先在设置中填写并保存七牛云 API Key"
            )
        }

        val startMs = System.currentTimeMillis()
        try {
            val bodyWithFormat = buildRequestBodyJson(
                systemInstruction = systemInstruction,
                userPrompt = userPrompt,
                maxOutputTokens = maxOutputTokens,
                jsonOutput = jsonOutput
            )
            return awaitCall(buildRequest(cleanKey, bodyWithFormat), startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiException) {
            // Gracefully retry without response_format if the endpoint rejects JSON mode
            if (jsonOutput && e.httpCode == 400 && e.message.contains("response_format", ignoreCase = true)) {
                val fallbackBody = buildRequestBodyJson(
                    systemInstruction = systemInstruction,
                    userPrompt = userPrompt,
                    maxOutputTokens = maxOutputTokens,
                    jsonOutput = false
                )
                return awaitCall(buildRequest(cleanKey, fallbackBody), startMs)
            }
            throw e
        } catch (e: Exception) {
            throw mapThrowable(e)
        }
    }

    private fun buildRequest(apiKey: String, bodyJson: String): Request {
        return Request.Builder()
            .url(ENDPOINT_URL)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json; charset=utf-8")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private suspend fun awaitCall(request: Request, startMs: Long): GeminiGenerationResult {
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isCancelled) return
                    cont.resumeWithException(mapThrowable(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val bodyString = try {
                            res.body?.string().orEmpty()
                        } catch (e: IOException) {
                            if (cont.isCancelled) return
                            cont.resumeWithException(mapThrowable(e))
                            return
                        }
                        if (!res.isSuccessful) {
                            if (!cont.isCancelled) {
                                cont.resumeWithException(mapHttpError(res.code, bodyString))
                            }
                            return
                        }
                        val parsed = parseResponseJson(bodyString)
                        val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        parsed.fold(
                            onSuccess = { (text, usage) ->
                                if (!cont.isCancelled) {
                                    cont.resume(
                                        GeminiGenerationResult(
                                            text = text,
                                            usage = usage,
                                            latencyMs = latencyMs
                                        )
                                    )
                                }
                            },
                            onFailure = { err ->
                                if (!cont.isCancelled) {
                                    cont.resumeWithException(err)
                                }
                            }
                        )
                    }
                }
            })
        }
    }

    companion object {
        const val MODEL_ID = "qiniu/conatus-free"
        const val ENDPOINT_URL = "https://api.qnaigc.com/v1/chat/completions"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun buildRequestBodyJson(
            systemInstruction: String,
            userPrompt: String,
            maxOutputTokens: Int = 1024,
            jsonOutput: Boolean = false
        ): String {
            val messages = JSONArray()
            if (systemInstruction.isNotBlank()) {
                messages.put(
                    JSONObject()
                        .put("role", "system")
                        .put("content", systemInstruction)
                )
            }
            messages.put(
                JSONObject()
                    .put("role", "user")
                    .put("content", userPrompt)
            )
            val root = JSONObject()
                .put("stream", false)
                .put("model", MODEL_ID)
                .put("messages", messages)
                .put("max_tokens", maxOutputTokens.coerceIn(64, 4096))
            if (jsonOutput) {
                root.put("response_format", JSONObject().put("type", "json_object"))
            }
            return root.toString()
        }

        internal fun parseResponseJson(rawBody: String): Result<Pair<String, AiCallUsageMetadata>> {
            return runCatching {
                val root = JSONObject(rawBody)
                val usageJson = root.optJSONObject("usage")
                val inputTokens = usageJson?.optInt("prompt_tokens", 0) ?: 0
                val outputTokens = usageJson?.optInt("completion_tokens", 0) ?: 0
                val totalTokens = usageJson?.optInt("total_tokens", inputTokens + outputTokens)
                    ?: (inputTokens + outputTokens)
                val usage = AiCallUsageMetadata(
                    inputTokens = inputTokens.coerceAtLeast(0),
                    outputTokens = outputTokens.coerceAtLeast(0),
                    totalTokens = totalTokens.coerceAtLeast(0)
                )

                val choices = root.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    throw GeminiApiException(
                        kind = AiErrorKind.BAD_RESPONSE,
                        message = "七牛云未返回有效内容，请重试",
                        usage = usage
                    )
                }

                val message = choices.optJSONObject(0)?.optJSONObject("message")
                val rawContent = when (val c = message?.opt("content")) {
                    is String -> c
                    is JSONArray -> {
                        buildString {
                            for (i in 0 until c.length()) {
                                val part = c.optJSONObject(i) ?: continue
                                append(part.optString("text", ""))
                            }
                        }
                    }
                    else -> ""
                }.trim()

                if (rawContent.isEmpty()) {
                    throw GeminiApiException(
                        kind = AiErrorKind.BAD_RESPONSE,
                        message = "模型返回为空，请换个说法重试",
                        usage = usage
                    )
                }
                rawContent to usage
            }.recoverCatching { err ->
                if (err is GeminiApiException) throw err
                throw GeminiApiException(
                    kind = AiErrorKind.BAD_RESPONSE,
                    message = "无法解析七牛云返回的数据格式"
                )
            }
        }

        internal fun mapHttpError(httpCode: Int, bodySnippet: String): GeminiApiException {
            val apiErrorMessage = runCatching {
                val json = JSONObject(bodySnippet)
                when (val err = json.opt("error")) {
                    is JSONObject -> err.optString("message", "")
                    is String -> err
                    else -> json.optString("message", "")
                }
            }.getOrDefault("")
            val lower = apiErrorMessage.lowercase()

            return when {
                httpCode == 401 || httpCode == 403 ||
                    lower.contains("invalid api key") || lower.contains("unauthorized") -> {
                    GeminiApiException(
                        kind = AiErrorKind.INVALID_KEY,
                        message = "七牛云 API Key 无效或未授权，请前往设置核对",
                        httpCode = httpCode
                    )
                }
                httpCode == 404 -> {
                    GeminiApiException(
                        kind = AiErrorKind.INVALID_KEY,
                        message = "未找到七牛云模型 $MODEL_ID，请确认账号权限",
                        httpCode = httpCode
                    )
                }
                httpCode == 429 || lower.contains("rate limit") || lower.contains("quota") -> {
                    GeminiApiException(
                        kind = AiErrorKind.RATE_LIMITED,
                        message = "七牛云调用频率或额度受限，请稍后再试",
                        httpCode = httpCode
                    )
                }
                httpCode in 500..599 -> {
                    GeminiApiException(
                        kind = AiErrorKind.TIMEOUT_OR_UNREACHABLE,
                        message = "七牛云服务暂时繁忙（HTTP $httpCode），请稍后重试",
                        httpCode = httpCode
                    )
                }
                else -> {
                    GeminiApiException(
                        kind = AiErrorKind.UNKNOWN,
                        message = if (apiErrorMessage.isNotBlank()) {
                            "七牛云请求失败（HTTP $httpCode）：${apiErrorMessage.take(80)}"
                        } else {
                            "七牛云请求失败（HTTP $httpCode），请稍后重试"
                        },
                        httpCode = httpCode
                    )
                }
            }
        }

        internal fun mapThrowable(error: Throwable): GeminiApiException {
            if (error is GeminiApiException) return error
            return when (error) {
                is SocketTimeoutException,
                is InterruptedIOException,
                is UnknownHostException,
                is ConnectException,
                is SSLException -> GeminiApiException(
                    kind = AiErrorKind.TIMEOUT_OR_UNREACHABLE,
                    message = "连接七牛云接口超时或网络不可达，请检查网络后重试"
                )
                else -> GeminiApiException(
                    kind = AiErrorKind.UNKNOWN,
                    message = error.message?.takeIf { it.isNotBlank() }?.let { "七牛云请求异常：$it" }
                        ?: "连接七牛云接口失败，请重试"
                )
            }
        }
    }
}
