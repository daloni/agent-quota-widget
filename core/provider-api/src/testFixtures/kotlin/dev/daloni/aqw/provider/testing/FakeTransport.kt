package dev.daloni.aqw.provider.testing

import dev.daloni.aqw.provider.HttpRequest
import dev.daloni.aqw.provider.HttpResponse
import dev.daloni.aqw.provider.HttpTransport

class FakeTransport : HttpTransport {
    private val responses = ArrayDeque<Pair<(HttpRequest) -> Boolean, HttpResponse>>()
    private val recorded = mutableListOf<HttpRequest>()
    val requests: List<HttpRequest> get() = synchronized(this) { recorded.toList() }

    @Synchronized
    fun enqueue(
        code: Int,
        body: String = "",
        headers: Map<String, List<String>> = emptyMap(),
        matches: (HttpRequest) -> Boolean = { true },
    ) {
        responses.addLast(matches to HttpResponse(code, headers, body.encodeToByteArray()))
    }

    override suspend fun execute(request: HttpRequest): HttpResponse = synchronized(this) {
        recorded.add(request)
        val (matches, response) = checkNotNull(responses.removeFirstOrNull()) { "Unexpected request" }
        check(matches(request)) { "Request did not match the test expectation" }
        response
    }
}
