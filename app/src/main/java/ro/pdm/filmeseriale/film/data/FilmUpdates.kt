package ro.pdm.filmeseriale.film.data

import java.io.IOException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.retryWhen
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

class FilmUpdates(private val client: OkHttpClient, private val url: String) {
    fun observe(token: String) = callbackFlow {
        val authorization = JSONObject()
            .put("type", "authorization")
            .put("payload", JSONObject().put("token", token))
            .toString()
        val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket.send(authorization)) {
                    trySend(Unit)
                } else {
                    close(IOException("WebSocket authorization could not be sent"))
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val type = runCatching { JSONObject(text).optString("type") }.getOrNull()
                if (type == "created" || type == "updated" || type == "deleted") {
                    trySend(Unit)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
                // The server uses 1008 when the token is rejected.
                if (code == 1008) close() else close(IOException("WebSocket closed: $code"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(IOException("WebSocket disconnected", t))
            }
        })
        awaitClose { socket.cancel() }
    }.conflate().retryWhen { error, attempt ->
        if (error !is IOException) return@retryWhen false
        delay(1_000L * (attempt.coerceAtMost(7) + 1))
        true
    }.conflate()
}
