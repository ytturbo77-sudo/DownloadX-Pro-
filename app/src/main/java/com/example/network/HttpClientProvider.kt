package com.example.network

import com.example.core.security.UrlValidationResult
import com.example.core.security.UrlValidator
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Validates every HTTP redirect hop against allowed schemes, redirect depth,
 * and private/localhost address restrictions before following.
 * Strips Authorization headers when crossing origins.
 */
class ValidatedRedirectInterceptor(
    private val maxRedirects: Int = 8,
    private val blockPrivateIps: Boolean = true,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var currentRequest = chain.request()
        var redirectCount = 0

        while (true) {
            val response = chain.proceed(currentRequest)
            if (!isRedirect(response.code)) {
                return response
            }
            val location = response.header("Location") ?: return response
            val nextHttpUrl = currentRequest.url.resolve(location)
                ?: run {
                    response.close()
                    throw IOException("Invalid redirect Location header: $location")
                }

            redirectCount++
            if (redirectCount > maxRedirects) {
                response.close()
                throw IOException("Too many redirects (max $maxRedirects)")
            }

            val validation = UrlValidator.validate(nextHttpUrl.toString(), blockPrivateIps = blockPrivateIps)
            if (validation is UrlValidationResult.Invalid) {
                response.close()
                throw IOException("Redirect blocked: ${validation.detail}")
            }

            val sameOrigin = currentRequest.url.scheme == nextHttpUrl.scheme &&
                currentRequest.url.host == nextHttpUrl.host &&
                currentRequest.url.port == nextHttpUrl.port

            val nextBuilder = currentRequest.newBuilder().url(nextHttpUrl)
            if (!sameOrigin) {
                nextBuilder.removeHeader("Authorization")
            }
            // RFC 7231: 303 switches method to GET (keep HEAD if originally HEAD)
            if (response.code == 303 && currentRequest.method != "HEAD") {
                nextBuilder.method("GET", null)
            }

            response.close()
            currentRequest = nextBuilder.build()
        }
    }

    private fun isRedirect(code: Int): Boolean = code in setOf(301, 302, 303, 307, 308)
}

object HttpClientProvider {
    private val sharedPool = ConnectionPool(12, 5, TimeUnit.MINUTES)

    fun createClient(
        connectTimeoutSeconds: Int = 20,
        readTimeoutSeconds: Int = 45,
        blockPrivateIps: Boolean = true,
        maxRedirects: Int = 8,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(connectTimeoutSeconds.toLong().coerceIn(5, 120), TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds.toLong().coerceIn(10, 300), TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "DownloadXPro/2.0 (Android)")
                    .build()
                chain.proceed(request)
            }
            .addInterceptor(
                ValidatedRedirectInterceptor(
                    maxRedirects = maxRedirects,
                    blockPrivateIps = blockPrivateIps
                )
            )
            .build()
    }
}
