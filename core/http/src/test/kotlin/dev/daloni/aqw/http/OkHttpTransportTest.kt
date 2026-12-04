package dev.daloni.aqw.http

import dev.daloni.aqw.provider.HttpRequest
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer

class OkHttpTransportTest {
    @Test
    fun forwardsHeadersAndBody() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("example").build())
            val response = transport(server).execute(
                HttpRequest("GET", server.url("/").toString(), mapOf("Authorization" to "Bearer FAKE"))
            )
            assertEquals(200, response.code)
            assertEquals("example", response.bodyString())
            assertTrue(server.takeRequest().headers["Authorization"] == "Bearer FAKE")
        }
    }

    @Test
    fun doesNotFollowRedirects() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/elsewhere").build())
            assertEquals(302, transport(server).execute(HttpRequest("GET", server.url("/").toString())).code)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun disallowsUntrustedOriginsBeforeNetworkIo() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            assertFailsWith<IOException> {
                OkHttpTransport().execute(HttpRequest("GET", server.url("/").toString()))
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun cancellationClosesTheCall() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val gotHeaders = CompletableDeferred<Unit>()
            val reachedEof = CompletableDeferred<Int>()
            launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream().bufferedReader()
                    while (input.readLine()?.isNotEmpty() == true) {
                        // Consume request headers while withholding the response.
                    }
                    gotHeaders.complete(Unit)
                    reachedEof.complete(input.read())
                }
            }
            val client = OkHttpTransport(HostAllowList(setOf("127.0.0.1"), allowCleartext = true))
            val request = launch {
                client.execute(HttpRequest("GET", "http://127.0.0.1:${server.localPort}/"))
            }
            withTimeout(5_000) { gotHeaders.await() }
            request.cancelAndJoin()
            assertEquals(-1, withTimeout(5_000) { reachedEof.await() })
        }
    }

    private fun transport(server: MockWebServer) = OkHttpTransport(
        HostAllowList(setOf(server.url("/").host), allowCleartext = true)
    )
}
