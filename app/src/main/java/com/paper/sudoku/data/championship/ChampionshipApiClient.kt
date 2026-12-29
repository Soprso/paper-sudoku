package com.paper.sudoku.data.championship

import android.os.SystemClock
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.auth.GoogleAuthRepository
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.HttpURLConnection

internal class ContestError(val code: String, val status: Int = 0) : Exception(code)

internal interface ContestIdentity {
    val uid: String?
    suspend fun token(owner: String, refresh: Boolean): String
}

internal class FirebaseContestIdentity(private val auth: GoogleAuthRepository) : ContestIdentity {
    override val uid get() = auth.currentAccount.value?.uid
    override suspend fun token(owner: String, refresh: Boolean) = auth.idToken(owner, refresh)
}

internal class HttpRequest(val url: String, val method: String, val headers: Map<String, String>, val body: String?)
internal class HttpResponse(val status: Int, val body: String)
internal fun interface ContestTransport { fun execute(request: HttpRequest): HttpResponse }

private object HttpTransport : ContestTransport {
    override fun execute(request: HttpRequest): HttpResponse {
        val connection = URI(request.url).toURL().openConnection() as HttpURLConnection
        try {
            connection.apply {
                instanceFollowRedirects = false
                useCaches = false
                val activation = request.url.endsWith("/v1/sight/use")
                connectTimeout = if (activation) 4_000 else 15_000
                readTimeout = if (activation) 7_000 else 70_000
                requestMethod = request.method
                request.headers.forEach { (key, value) -> setRequestProperty(key, value) }
                request.body?.toByteArray()?.let { bytes ->
                    doOutput = true
                    setFixedLengthStreamingMode(bytes.size)
                    outputStream.use { it.write(bytes) }
                }
            }
            val status = connection.responseCode
            val stream = if (status == 200) connection.inputStream else connection.errorStream
            val body = ByteArrayOutputStream()
            stream?.use {
                val buffer = ByteArray(4096)
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    if (body.size() + count > 131072) throw ContestError("INVALID_RESPONSE")
                    body.write(buffer, 0, count)
                }
            }
            return HttpResponse(status, body.toString("UTF-8"))
        } finally { connection.disconnect() }
    }
}

internal class Reply(val json: JSONObject, val serverNow: Long, val sentAt: Long)

private const val LOCAL_INTEGRATION_ORIGIN = "http://127.0.0.1:18080"

internal fun validateChampionshipOrigin(origin: String, allowLocalHttp: Boolean) {
    val uri = URI(origin)
    val validHttps = uri.scheme == "https" && uri.host != null
    val validLocalHttp = allowLocalHttp && origin == LOCAL_INTEGRATION_ORIGIN
    require((validHttps || validLocalHttp) && uri.userInfo == null &&
        uri.rawPath.isEmpty() && uri.query == null && uri.fragment == null)
}

internal class ChampionshipApiClient(
    val origin: String, private val identity: ContestIdentity,
    private val transport: ContestTransport = HttpTransport,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) {
    init {
        validateChampionshipOrigin(
            origin,
            BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "com.paper.sudoku.staging" &&
                BuildConfig.CHAMPIONSHIP_ENABLED
        )
    }

    fun checkOwner(owner: String) {
        if (owner.isBlank() || identity.uid != owner) throw ContestError("ACCOUNT_CHANGED")
    }

    suspend fun request(path: String, owner: String? = null, method: String = "GET",
                        body: JSONObject? = null, key: String? = null): Reply = withContext(Dispatchers.IO) {
        require(path.startsWith('/') && ".." !in path)
        val payload = body?.toString()
        withTimeoutOrNull(90_000) {
            for (refresh in listOf(false, true)) {
                val headers = mutableMapOf("Accept" to "application/json")
                if (path.startsWith("/pencils")) headers["X-Pencil-Buckets"] = "earned"
                if (owner != null) {
                    checkOwner(owner)
                    val token = try { identity.token(owner, refresh) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { throw ContestError("AUTH") }
                    checkOwner(owner)
                    if (token.isBlank()) throw ContestError("AUTH")
                    headers["Authorization"] = "Bearer $token"
                }
                if (key != null) headers["Idempotency-Key"] = key
                if (payload != null) headers["Content-Type"] = "application/json"
                currentCoroutineContext().ensureActive()
                val sent = elapsed()
                val response = try {
                    transport.execute(HttpRequest("$origin/v1$path", method, headers, payload))
                } catch (_: SocketTimeoutException) { throw ContestError("TIMEOUT") }
                catch (_: IOException) { throw ContestError("OFFLINE") }
                if (owner != null) checkOwner(owner)
                if (response.status == 401 && owner != null && !refresh) continue
                val obj = runCatching { JSONObject(response.body) }.getOrNull()
                if (response.status != 200) {
                    val code = (obj?.opt("error") as? String)?.takeIf {
                        obj.opt("api") == 1 && it.matches(Regex("[A-Z_]{1,48}"))
                    }
                    throw ContestError(code ?: "UNAVAILABLE", response.status)
                }
                return@withTimeoutOrNull decode {
                    check(obj != null && obj.number("api") == 1L)
                    Reply(obj, obj.number("serverNow"), sent)
                }
            }
            throw ContestError("AUTH")
        } ?: throw ContestError("TIMEOUT")
    }
}
