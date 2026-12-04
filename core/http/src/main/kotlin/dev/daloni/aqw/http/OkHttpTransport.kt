package dev.daloni.aqw.http

import dev.daloni.aqw.provider.HttpRequest
import dev.daloni.aqw.provider.HttpResponse
import dev.daloni.aqw.provider.HttpTransport
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class OkHttpTransport(
    private val allowList: HostAllowList = HostAllowList(HostAllowList.PROVIDERS),
    private val defaultUserAgent: String = userAgent("JVM"),
) : HttpTransport {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val url = request.url.toHttpUrlOrNull() ?: throw IOException("Invalid request URL")
        allowList.check(url)
        val outgoing = try {
            Request.Builder().url(url)
                .header("User-Agent", defaultUserAgent)
                .apply { request.headers.forEach { (name, value) -> header(name, value) } }
                .method(request.method, request.body?.toRequestBody(request.contentType?.toMediaType()))
                .build()
        } catch (_: IllegalArgumentException) {
            throw IOException("Invalid request parameters")
        }
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(outgoing)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(IOException("Request failed"))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use {
                            HttpResponse(it.code, it.headers.toMultimap(), it.body.bytes())
                        }
                        continuation.resume(result)
                    } catch (_: IOException) {
                        continuation.resumeWithException(IOException("Could not read response"))
                    }
                }
            })
        }
    }
}
