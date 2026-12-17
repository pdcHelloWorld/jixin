package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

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
        private const val REQUEST_TIMEOUT_SECONDS = 15L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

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

                    client.newCall(request).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        val token = OrderJsonParser.extractTokenFromLoginJson(body)
                        if (!token.isNullOrBlank()) {
                            val cookieHeader = response.headers("Set-Cookie")
                                .mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }
                                .joinToString("; ")
                            return@withContext DirectLoginResult(
                                token = token,
                                cookies = cookieHeader,
                                apiPrefix = apiPrefix
                            )
                        }
                    }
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
        apiPrefix: String
    ): ParsedOrderPage = withContext(Dispatchers.IO) {
        val cleanPrefix = apiPrefix.trimEnd('/')
        val baseUrl = "$BASE_ORIGIN$cleanPrefix/order/lists".toHttpUrl()
        val url = baseUrl.newBuilder()
            .addQueryParameter("page_no", pageNo.toString())
            .addQueryParameter("page_size", pageSize.toString())
            .addQueryParameter("order_no", "")
            .addQueryParameter("order_type", "")
            .addQueryParameter("transaction_id", "")
            .addQueryParameter("out_delive_no", "")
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

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                OrderJsonParser.parseOrderListResponse(body, response.code)
            }
        } catch (e: IOException) {
            throw IOException("网络连接异常或请求超时，请检查网络后重试", e)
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
            client.newCall(requestBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                OrderJsonParser.parseDetailResponse(body, response.code)
            }
        } catch (e: IOException) {
            Result.failure(IOException("获取物流单号超时，请重试", e))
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
            client.newCall(requestBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                OrderDetailParser.parseFullDetailResponse(
                    body = body,
                    fallbackOrder = fallbackOrder,
                    httpCode = response.code
                )
            }
        } catch (e: IOException) {
            Result.failure(IOException("获取订单详情超时，请检查网络后重试", e))
        }
    }
}
