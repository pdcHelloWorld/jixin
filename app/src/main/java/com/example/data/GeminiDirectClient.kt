package com.example.data

import com.example.model.AiCallUsageMetadata
import com.example.model.AiErrorKind
import com.example.model.AiThinkingLevel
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

class GeminiApiException(
    val kind: AiErrorKind,
    override val message: String,
    val usage: AiCallUsageMetadata? = null,
    val httpCode: Int? = null
) : IOException(message)

data class GeminiGenerationResult(
    val text: String,
    val usage: AiCallUsageMetadata,
    val latencyMs: Long
)

/**
 * Direct-only client for Google AI Studio REST API (`gemini-3.5-flash-lite`).
 * Uses a dedicated OkHttp ConnectionPool so HTTPS TLS sockets stay isolated from
 * backend order API calls (preventing main-thread eviction issues).
 *
 * Authentication uses the `x-goog-api-key` header (never URL query params).
 * Follows Gemini 3.5 Flash-Lite spec: omits temperature/topP/topK and uses `thinkingConfig.thinkingLevel`.
 */
class GeminiDirectClient(baseClient: OkHttpClient? = null) {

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
        thinkingLevel: AiThinkingLevel = AiThinkingLevel.MINIMAL,
        maxOutputTokens: Int = 1024,
        jsonOutput: Boolean = false
    ): GeminiGenerationResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw GeminiApiException(
                kind = AiErrorKind.MISSING_KEY,
                message = "请先在设置中填写并保存 Google AI Studio API Key"
            )
        }

        val requestJson = buildRequestBodyJson(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            thinkingLevel = thinkingLevel,
            maxOutputTokens = maxOutputTokens,
            jsonOutput = jsonOutput
        )
        val request = Request.Builder()
            .url(ENDPOINT_URL)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("x-goog-api-key", cleanKey)
            .post(requestJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val startMs = System.currentTimeMillis()
        try {
            return awaitCall(request, startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiException) {
            throw e
        } catch (e: Exception) {
            throw mapThrowable(e)
        }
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
                            val mapped = mapHttpError(res.code, bodyString)
                            if (!cont.isCancelled) {
                                cont.resumeWithException(mapped)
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
        const val MODEL_ID = "gemini-3.5-flash-lite"
        const val ENDPOINT_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_ID:generateContent"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun buildRequestBodyJson(
            systemInstruction: String,
            userPrompt: String,
            thinkingLevel: AiThinkingLevel,
            maxOutputTokens: Int,
            jsonOutput: Boolean
        ): String {
            val root = JSONObject()
            if (systemInstruction.isNotBlank()) {
                root.put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
            }
            root.put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", userPrompt))
                        )
                )
            )
            val generationConfig = JSONObject()
                .put("maxOutputTokens", maxOutputTokens.coerceIn(64, 4096))
                .put(
                    "thinkingConfig",
                    JSONObject().put("thinkingLevel", thinkingLevel.apiValue)
                )
            if (jsonOutput) {
                generationConfig.put("responseMimeType", "application/json")
            }
            root.put("generationConfig", generationConfig)
            return root.toString()
        }

        internal fun parseResponseJson(rawBody: String): Result<Pair<String, AiCallUsageMetadata>> {
            return runCatching {
                val root = JSONObject(rawBody)
                val usageJson = root.optJSONObject("usageMetadata")
                val inputTokens = usageJson?.optInt("promptTokenCount", 0) ?: 0
                val outputTokens = usageJson?.optInt("candidatesTokenCount", 0) ?: 0
                val totalTokens = usageJson?.optInt("totalTokenCount", inputTokens + outputTokens)
                    ?: (inputTokens + outputTokens)
                val usage = AiCallUsageMetadata(
                    inputTokens = inputTokens.coerceAtLeast(0),
                    outputTokens = outputTokens.coerceAtLeast(0),
                    totalTokens = totalTokens.coerceAtLeast(0)
                )

                val candidates = root.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                    val msg = if (blockReason.isNotBlank()) {
                        "请求内容被安全策略拦截（$blockReason），请调整提问后重试"
                    } else {
                        "Google AI Studio 未返回有效内容，请重试"
                    }
                    throw GeminiApiException(AiErrorKind.BAD_RESPONSE, msg, usage = usage)
                }

                val firstCandidate = candidates.optJSONObject(0)
                val parts = firstCandidate?.optJSONObject("content")?.optJSONArray("parts")
                val sb = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        val chunk = part.optString("text", "")
                        if (chunk.isNotEmpty()) {
                            sb.append(chunk)
                        }
                    }
                }
                val text = sb.toString().trim()
                if (text.isEmpty()) {
                    throw GeminiApiException(
                        AiErrorKind.BAD_RESPONSE,
                        "模型返回为空，请换个说法重试",
                        usage = usage
                    )
                }
                text to usage
            }.recoverCatching { err ->
                if (err is GeminiApiException) throw err
                throw GeminiApiException(
                    AiErrorKind.BAD_RESPONSE,
                    "无法解析 Google AI Studio 返回的数据格式"
                )
            }
        }

        internal fun mapHttpError(httpCode: Int, bodySnippet: String): GeminiApiException {
            val apiErrorMessage = runCatching {
                JSONObject(bodySnippet).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            val lower = apiErrorMessage.lowercase()

            return when {
                httpCode == 401 || httpCode == 403 ||
                    (httpCode == 400 && (lower.contains("api key") || lower.contains("key not valid"))) -> {
                    GeminiApiException(
                        kind = AiErrorKind.INVALID_KEY,
                        message = "API Key 无效或未开通 $MODEL_ID 访问权限，请前往设置核对",
                        httpCode = httpCode
                    )
                }
                httpCode == 404 -> {
                    GeminiApiException(
                        kind = AiErrorKind.INVALID_KEY,
                        message = "未找到模型 $MODEL_ID，请确认 Google AI Studio 密钥权限",
                        httpCode = httpCode
                    )
                }
                httpCode == 429 || lower.contains("quota") || lower.contains("resource_exhausted") -> {
                    GeminiApiException(
                        kind = AiErrorKind.RATE_LIMITED,
                        message = "Google AI Studio 调用频率或额度受限，请稍后再试",
                        httpCode = httpCode
                    )
                }
                httpCode in 500..599 -> {
                    GeminiApiException(
                        kind = AiErrorKind.TIMEOUT_OR_UNREACHABLE,
                        message = "Google AI Studio 服务暂时繁忙（HTTP $httpCode），请稍后重试",
                        httpCode = httpCode
                    )
                }
                else -> {
                    GeminiApiException(
                        kind = AiErrorKind.UNKNOWN,
                        message = if (apiErrorMessage.isNotBlank()) {
                            "请求失败（HTTP $httpCode）：${apiErrorMessage.take(80)}"
                        } else {
                            "请求失败（HTTP $httpCode），请稍后重试"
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
                    message = "直连 Google AI Studio 超时或网络不可达，请检查当前网络环境后重试"
                )
                else -> GeminiApiException(
                    kind = AiErrorKind.UNKNOWN,
                    message = error.message?.takeIf { it.isNotBlank() }?.let { "请求异常：$it" }
                        ?: "直连 Google AI Studio 失败，请重试"
                )
            }
        }
    }
}
