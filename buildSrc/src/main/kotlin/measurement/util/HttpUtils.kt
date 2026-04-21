package measurement.util

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

object HttpUtils {
    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    fun get(url: String, timeoutSeconds: Long = 10): String {
        val req = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .GET()
            .build()
        val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
        return resp.body()
    }

    fun post(url: String, body: String, contentType: String = "application/json"): Int {
        val req = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", contentType)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val resp = client.send(req, HttpResponse.BodyHandlers.discarding())
        return resp.statusCode()
    }

    /**
     * Polls the given URL until it returns any HTTP status in 200..499 or until timeoutMillis is reached.
     * Throws RuntimeException on timeout.
     */
    fun waitForUrl(url: String, timeoutMillis: Long = 30_000, intervalMillis: Long = 500) {
        val start = System.currentTimeMillis()
        while (true) {
            try {
                val req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(5)).GET().build()
                val resp = client.send(req, HttpResponse.BodyHandlers.discarding())
                val code = resp.statusCode()
                if (code in 200..499) return
            } catch (e: Exception) {
                // ignore and retry
            }
            if (System.currentTimeMillis() - start > timeoutMillis) {
                throw RuntimeException("Timeout waiting for $url")
            }
            Thread.sleep(intervalMillis)
        }
    }
}