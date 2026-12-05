package com.missingtable.scorer.data.api

import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.Response

/**
 * A longer read timeout for one call (SB-2023). A Retrofit method opts in
 * with `@Headers("X-Read-Timeout: <seconds>")`; the header is stripped here
 * and never reaches the server. Every other call keeps the client's 30 s.
 */
object ReadTimeout : Interceptor {
    const val HEADER = "X-Read-Timeout"

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val seconds = request.header(HEADER)?.toIntOrNull()
            ?: return chain.proceed(request)
        return chain
            .withReadTimeout(seconds, TimeUnit.SECONDS)
            .proceed(request.newBuilder().removeHeader(HEADER).build())
    }
}
