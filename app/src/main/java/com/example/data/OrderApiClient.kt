package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DirectLoginResult(
    val token: String,
    val cookies: String,
    val apiPrefix: String
)

class OrderApiClient {

    companion object {
        const val BASE_ORIGIN = "http://yzwadmin.youjixin.asia"
        const val ADMIN_ORDER_PAGE_URL = "$BASE_ORIGIN/admin123/finance/order"
        const val ADMIN_LOGIN_PAGE_URL = "$BASE_ORIGIN/admin123/login"
        private const val CONNECT_TIMEOUT_SECONDS = 8L
        private const val READ_TIMEOUT_SECONDS = 12L
        private const val WRITE_TIMEOUT_SECONDS = 10L
        private const val CALL_TIMEOUT_SECONDS = 14L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 24
                maxRequestsPerHost = 12
            }
        )
        // Short keep-alive TTL avoids reusing half-open/dropped Nginx or mobile-NAT TCP sockets
        .connectionPool(ConnectionPool(5, 25, TimeUnit.SECONDS))
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    val baseClient: OkHttpClient
        get() = client

    /**
     * Evicts idle pooled TCP connections on OkHttp's background executor so callers on the
     * Android Main Thread never trigger NetworkOnMainThreadException when closing TLS sockets.
     */
    fun evictIdleConnections() {
        client.dispatcher.executorService.execute {
            runCatching { client.connectionPool.evictAll() }
        }
    }

    private suspend fun <T> executeCancellable(
        request: Request,
        parser: (response: Response, body: String) -> T
    ): T = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            call.cancel()
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        parser(resp, body)
                    }
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                } catch (t: Throwable) {
                    if (cont.isActive) {
                        cont.resumeWithException(t)
                    }
                }
            }
        })
    }

    private suspend fun <T> executeWithRetry(
        request: Request,
        maxAttempts: Int = 2,
        errorMessage: String,
        parser: (response: Response, body: String) -> T
    ): T {
        var lastError: IOException? = null
        for (attempt in 1..maxAttempts) {
            try {
                return executeCancellable(request, parser)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    // Drop any stale/half-open keep-alive sockets on IO thread so the retry opens a clean TCP connection
                    withContext(Dispatchers.IO) {
                        runCatching { client.connectionPool.evictAll() }
                    }
                }
            }
        }
        throw IOException(errorMessage, lastError)
    }

    /**
     * Attempts fast native REST login across standard Likeadmin login routes.
     * Falls back cleanly to null if the backend uses a custom SPA login flow or captcha.
     */
    suspend fun tryDirectLogin(account: String, password: String): DirectLoginResult? =
        withContext(Dispatchers.IO) {
            if (account.isBlank() || password.isBlank()) return@withContext null

            val candidatePaths = listOf(
                "/login/account" to "",
                "/adminapi/login/account" to "/adminapi",
                "/login/login" to "",
                "/adminapi/login/login" to "/adminapi",
                "/admin/login/account" to "/admin",
                "/login/index" to ""
            )

            val payloadJson = JSONObject().apply {
                put("account", account)
                put("username", account)
                put("password", password)
                put("terminal", 1)
            }.toString()

            for ((loginPath, apiPrefix) in candidatePaths) {
                try {
                    val request = Request.Builder()
                        .url("$BASE_ORIGIN$loginPath")
                        .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                        .header("Accept", "application/json, text/plain, */*")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Origin", BASE_ORIGIN)
                        .header("Referer", ADMIN_LOGIN_PAGE_URL)
                        .build()

                    val loginResult = executeCancellable(request) { response, body ->
                        if (!response.isSuccessful) return@executeCancellable null
                        val token = OrderJsonParser.extractTokenFromLoginJson(body)
                        if (!token.isNullOrBlank()) {
                            val cookieHeader = response.headers("Set-Cookie")
                                .mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }
                                .joinToString("; ")
                            DirectLoginResult(
                                token = token,
                                cookies = cookieHeader,
                                apiPrefix = apiPrefix
                            )
                        } else {
                            null
                        }
                    }
                    if (loginResult != null) return@withContext loginResult
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Try next candidate route; WebView fallback handles non-standard flows.
                }
            }
            null
        }

    suspend fun fetchOrderListPage(
        pageNo: Int,
        pageSize: Int,
        orderStatus: String,
        statusName: String,
        token: String,
        cookies: String,
        apiPrefix: String,
        outDeliveNo: String = "",
        orderNo: String = ""
    ): ParsedOrderPage = withContext(Dispatchers.IO) {
        val cleanPrefix = apiPrefix.trimEnd('/')
        val baseUrl = "$BASE_ORIGIN$cleanPrefix/order/lists".toHttpUrl()
        val url = baseUrl.newBuilder()
            .addQueryParameter("page_no", pageNo.toString())
            .addQueryParameter("page_size", pageSize.toString())
            .addQueryParameter("order_no", orderNo)
            .addQueryParameter("order_type", "")
            .addQueryParameter("transaction_id", "")
            .addQueryParameter("out_delive_no", outDeliveNo)
            .addQueryParameter("order_status", orderStatus)
            .addQueryParameter("pay_status", "")
            .addQueryParameter("pay_type", "")
            .addQueryParameter("user_id", "")
            .addQueryParameter("message", "")
            .addQueryParameter("is_delete", "")
            .addQueryParameter("create_time", "")
            .addQueryParameter("status_name", statusName)
            .addQueryParameter("remark", "")
            .addQueryParameter("_", System.currentTimeMillis().toString())
            .build()

        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", ADMIN_ORDER_PAGE_URL)
        if (token.isNotBlank()) {
            requestBuilder.header("token", token)
        }
        if (cookies.isNotBlank()) {
            requestBuilder.header("Cookie", cookies)
        }

        executeWithRetry(
            request = requestBuilder.build(),
            maxAttempts = 2,
            errorMessage = "网络连接异常或请求超时，请检查网络后重试"
        ) { response, body ->
            OrderJsonParser.parseOrderListResponse(body, response.code)
        }
    }

    suspend fun fetchOrderDetail(
        orderId: String,
        token: String,
        cookies: String,
        apiPrefix: String
    ): Result<ParsedLogistics> = withContext(Dispatchers.IO) {
        val cleanPrefix = apiPrefix.trimEnd('/')
        val url = "$BASE_ORIGIN$cleanPrefix/order/detail".toHttpUrl()
            .newBuilder()
            .addQueryParameter("id", orderId)
            .addQueryParameter("_", System.currentTimeMillis().toString())
            .build()

        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", ADMIN_ORDER_PAGE_URL)
        if (token.isNotBlank()) {
            requestBuilder.header("token", token)
        }
        if (cookies.isNotBlank()) {
            requestBuilder.header("Cookie", cookies)
        }

        try {
            executeWithRetry(
                request = requestBuilder.build(),
                maxAttempts = 2,
                errorMessage = "获取物流单号超时，请重试"
            ) { response, body ->
                OrderJsonParser.parseDetailResponse(body, response.code)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(e)
        }
    }

    suspend fun fetchFullOrderDetail(
        fallbackOrder: com.example.model.OrderItem,
        token: String,
        cookies: String,
        apiPrefix: String
    ): Result<ParsedOrderDetailBundle> = withContext(Dispatchers.IO) {
        val cleanPrefix = apiPrefix.trimEnd('/')
        val url = "$BASE_ORIGIN$cleanPrefix/order/detail".toHttpUrl()
            .newBuilder()
            .addQueryParameter("id", fallbackOrder.id)
            .addQueryParameter("_", System.currentTimeMillis().toString())
            .build()

        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", ADMIN_ORDER_PAGE_URL)
        if (token.isNotBlank()) {
            requestBuilder.header("token", token)
        }
        if (cookies.isNotBlank()) {
            requestBuilder.header("Cookie", cookies)
        }

        try {
            executeWithRetry(
                request = requestBuilder.build(),
                maxAttempts = 2,
                errorMessage = "获取订单详情超时，请检查网络后重试"
            ) { response, body ->
                OrderDetailParser.parseFullDetailResponse(
                    body = body,
                    fallbackOrder = fallbackOrder,
                    httpCode = response.code
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(e)
        }
    }
}
