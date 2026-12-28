package com.letsmoe.otter.televisions

import com.letsmoe.otter.cast.LocalNetworkRouting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TIMEOUT_MILLISECONDS = 4_000

enum class AnswerResult { ACCEPTED, REFUSED, UNREACHABLE }

/** Posts the pairing answer to the first of the TV's addresses that answers, around a VPN that captures the home network. */
suspend fun answerTelevision(urls: List<String>, body: String): AnswerResult = withContext(Dispatchers.IO) {
    for (url in urls) {
        val status = postAnswer(url, body) ?: continue
        if (status == HttpURLConnection.HTTP_NO_CONTENT) {
            return@withContext AnswerResult.ACCEPTED
        }
        return@withContext AnswerResult.REFUSED
    }
    AnswerResult.UNREACHABLE
}

/** The HTTP status; null when nothing answers there. */
private fun postAnswer(url: String, body: String): Int? {
    try {
        val connection = LocalNetworkRouting.openConnection(URL(url)) as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = TIMEOUT_MILLISECONDS
        connection.readTimeout = TIMEOUT_MILLISECONDS
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { output -> output.write(body.toByteArray()) }
        val status = connection.responseCode
        connection.disconnect()
        return status
    } catch (error: IOException) {
        return null
    }
}
