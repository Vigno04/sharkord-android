package com.sharkord.android.data.network

import android.util.Log
import com.google.gson.Gson
import com.sharkord.android.data.model.LoginRequest
import com.sharkord.android.data.model.LoginResponse
import com.sharkord.android.data.model.ServerInfoResponse
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.RequestBody
import okio.source
import android.content.Context
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// handles all HTTP REST API calls to the Sharkord server
class SharkordHttpClient(private val client: OkHttpClient) {

    private val gson = Gson()

    companion object {
        private const val TAG = "SharkordHttpClient"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    // public API

    // post /login — authenticate with identity and password
    // @return [Result.success] with the [LoginResponse] (token + optional recoveryCode) on success,
    // [Result.failure] with a descriptive [SharkordApiException] on failure
    suspend fun login(serverUrl: String, identity: String, password: String): Result<LoginResponse> {
        val cleanUrl = serverUrl.trimEnd('/')
        val requestUrl = "$cleanUrl/login"
        val requestBody = gson.toJson(LoginRequest(identity, password))

        val request = Request.Builder()
            .url(requestUrl)
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            val response = client.awaitCall(request)
            val body = response.body?.string()
            val contentType = response.header("Content-Type").orEmpty()

            if (isHtmlChallengeResponse(response.code, contentType, body)) {
                return Result.failure(
                    ProxyAuthChallengeException(
                        challengeUrl = response.request.url.toString(),
                        message = "Server requires browser verification or proxy login",
                        httpCode = response.code
                    )
                )
            }

            if (!response.isSuccessful || body == null) {
                // try to parse validation errors from the server
                if (body != null) {
                    try {
                        val loginResponse = gson.fromJson(body, LoginResponse::class.java)
                        val errorMsg = loginResponse.error
                            ?: loginResponse.errors?.values?.firstOrNull()
                            ?: "Login failed (HTTP ${response.code})"
                        return Result.failure(SharkordApiException(errorMsg, response.code))
                    } catch (_: Exception) { /* fall through */ }
                }
                return Result.failure(SharkordApiException("Login failed (HTTP ${response.code})", response.code))
            }

            val loginResponse = gson.fromJson(body, LoginResponse::class.java)
            if (loginResponse.success && loginResponse.token != null) {
                Log.d(TAG, "Login successful, token obtained")
                Result.success(loginResponse)
            } else {
                val errorMsg = loginResponse.error
                    ?: loginResponse.errors?.values?.firstOrNull()
                    ?: "Login failed"
                Result.failure(SharkordApiException(errorMsg))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Login network error: ${e.message}")
            Result.failure(SharkordApiException("Network error: ${e.message}", cause = e))
        } catch (e: Exception) {
            Log.e(TAG, "Login error", e)
            Result.failure(SharkordApiException("Unexpected error: ${e.message}", cause = e))
        }
    }

    // post /reset-password — reset account password using a personal recovery code or admin reset code
    suspend fun resetPassword(
        serverUrl: String,
        identity: String,
        code: String,
        password: String
    ): Result<LoginResponse> {
        val cleanUrl = serverUrl.trimEnd('/')
        val requestUrl = "$cleanUrl/reset-password"
        val requestBody = gson.toJson(
            com.sharkord.android.data.model.ResetPasswordRequest(identity, code, password)
        )

        val request = Request.Builder()
            .url(requestUrl)
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            val response = client.awaitCall(request)
            val body = response.body?.string()

            if (response.code == 429) {
                return Result.failure(SharkordApiException("Too many attempts. Please try again later.", 429))
            }

            val contentType = response.header("Content-Type").orEmpty()
            if (isHtmlChallengeResponse(response.code, contentType, body)) {
                return Result.failure(
                    ProxyAuthChallengeException(
                        challengeUrl = response.request.url.toString(),
                        message = "Server requires browser verification or proxy login",
                        httpCode = response.code
                    )
                )
            }

            if (!response.isSuccessful || body == null) {
                if (body != null) {
                    try {
                        val parsed = gson.fromJson(body, LoginResponse::class.java)
                        val errorMsg = parsed.error
                            ?: parsed.errors?.values?.firstOrNull()
                            ?: "Password reset failed (HTTP ${response.code})"
                        return Result.failure(SharkordApiException(errorMsg, response.code))
                    } catch (_: Exception) { /* fall through */ }
                }
                return Result.failure(SharkordApiException("Password reset failed (HTTP ${response.code})", response.code))
            }

            val parsed = gson.fromJson(body, LoginResponse::class.java)
            if (parsed.token != null) {
                Result.success(parsed)
            } else {
                val errorMsg = parsed.error
                    ?: parsed.errors?.values?.firstOrNull()
                    ?: "Password reset failed"
                Result.failure(SharkordApiException(errorMsg))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Reset password network error: ${e.message}")
            Result.failure(SharkordApiException("Network error: ${e.message}", cause = e))
        } catch (e: Exception) {
            Log.e(TAG, "Reset password error", e)
            Result.failure(SharkordApiException("Unexpected error: ${e.message}", cause = e))
        }
    }

    // get /info — fetch server metadata (name, description, logo, version)
    suspend fun fetchServerInfo(serverUrl: String): Result<ServerInfoResponse> {
        val cleanUrl = serverUrl.trimEnd('/')
        val requestUrl = "$cleanUrl/info"

        val request = Request.Builder()
            .url(requestUrl)
            .get()
            .build()

        return try {
            val response = client.awaitCall(request)
            val body = response.body?.string()
            val contentType = response.header("Content-Type").orEmpty()

            if (isHtmlChallengeResponse(response.code, contentType, body) ||
                response.code in listOf(401, 403, 407, 503)
            ) {
                return Result.failure(
                    ProxyAuthChallengeException(
                        challengeUrl = cleanUrl,
                        message = "Server requires browser verification or proxy login",
                        httpCode = response.code
                    )
                )
            }

            if (!response.isSuccessful || body == null) {
                return Result.failure(
                    SharkordApiException("Failed to fetch server info (HTTP ${response.code})", response.code)
                )
            }

            val serverInfo = gson.fromJson(body, ServerInfoResponse::class.java)
            Log.d(TAG, "Server info fetched: name=${serverInfo.name}, logo=${serverInfo.logo}")
            Result.success(serverInfo)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Server info network error: ${e.message}")
            Result.failure(SharkordApiException("Network error: ${e.message}", cause = e))
        } catch (e: Exception) {
            Log.e(TAG, "Server info error", e)
            Result.failure(SharkordApiException("Unexpected error: ${e.message}", cause = e))
        }
    }

    // post /upload — upload a raw file attachment
    suspend fun uploadFile(
        serverUrl: String,
        token: String,
        originalName: String,
        fileBytes: ByteArray
    ): Result<com.sharkord.android.data.model.FileInfo> {
        val cleanUrl = serverUrl.trimEnd('/')
        val requestUrl = "$cleanUrl/upload"

        val mediaType = "application/octet-stream".toMediaType()
        val requestBody = fileBytes.toRequestBody(mediaType)

        val request = Request.Builder()
            .url(requestUrl)
            .post(requestBody)
            .addHeader("x-token", token)
            .addHeader("x-file-name", originalName)
            .build()

        return try {
            val response = client.awaitCall(request)
            val body = response.body?.string()

            if (!response.isSuccessful || body == null) {
                return Result.failure(
                    SharkordApiException("File upload failed (HTTP ${response.code})", response.code)
                )
            }

            val fileInfo = gson.fromJson(body, com.sharkord.android.data.model.FileInfo::class.java)
            Log.d(TAG, "File uploaded successfully: id=${fileInfo.id}, name=${fileInfo.name}")
            Result.success(fileInfo)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "File upload network error: ${e.message}")
            Result.failure(SharkordApiException("Network error: ${e.message}", cause = e))
        } catch (e: Exception) {
            Result.failure(SharkordApiException("Unexpected error: ${e.message}", cause = e))
        }
    }

    suspend fun uploadFileStream(
        context: Context,
        serverUrl: String,
        token: String,
        originalName: String,
        localUri: String,
        onProgress: ((Int) -> Unit)? = null
    ): Result<com.sharkord.android.data.model.FileInfo> {
        val cleanUrl = serverUrl.trimEnd('/')
        val requestUrl = "$cleanUrl/upload"

        val uri = android.net.Uri.parse(localUri)
        val resolver = context.contentResolver
        
        var fileLength = -1L
        if (uri.scheme == "content") {
            val cursor = resolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val index = it.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (index != -1 && !it.isNull(index)) {
                        fileLength = it.getLong(index)
                    }
                }
            }
        } else if (uri.scheme == "file") {
            uri.path?.let { path ->
                val file = java.io.File(path)
                if (file.exists()) {
                    fileLength = file.length()
                }
            }
        }

        val mediaType = "application/octet-stream".toMediaType()
        val requestBody = object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength() = fileLength
            override fun writeTo(sink: okio.BufferedSink) {
                resolver.openInputStream(uri)?.use { inputStream ->
                    val source = inputStream.source()
                    try {
                        var totalBytesRead = 0L
                        val buffer = okio.Buffer()
                        var read: Long
                        while (source.read(buffer, 8192).also { read = it } != -1L) {
                            sink.write(buffer, read)
                            totalBytesRead += read
                            if (fileLength > 0 && onProgress != null) {
                                val progress = ((totalBytesRead.toFloat() / fileLength.toFloat()) * 100).toInt()
                                onProgress.invoke(progress)
                            }
                        }
                    } finally {
                        source.close()
                    }
                }
            }
        }

        val request = Request.Builder()
            .url(requestUrl)
            .post(requestBody)
            .addHeader("x-token", token)
            .addHeader("x-file-name", originalName)
            .build()

        return try {
            val response = client.awaitCall(request)
            val body = response.body?.string()

            if (!response.isSuccessful || body == null) {
                return Result.failure(
                    SharkordApiException("File upload failed (HTTP ${response.code})", response.code)
                )
            }

            val fileInfo = gson.fromJson(body, com.sharkord.android.data.model.FileInfo::class.java)
            Log.d(TAG, "File uploaded successfully: id=${fileInfo.id}, name=${fileInfo.name}")
            Result.success(fileInfo)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "File upload network error: ${e.message}")
            Result.failure(SharkordApiException("Network error: ${e.message}", cause = e))
        } catch (e: Exception) {
            Log.e(TAG, "File upload error", e)
            Result.failure(SharkordApiException("Unexpected error: ${e.message}", cause = e))
        }
    }

    // Detects HTML responses from a reverse-proxy auth gate or browser verification page
    // (e.g., Cloudflare Access/Turnstile, Authelia, Authentik, Pangolin) instead of Sharkord JSON.
    private fun isHtmlChallengeResponse(code: Int, contentType: String, body: String?): Boolean {
        val trimmed = body?.trimStart().orEmpty()
        val looksLikeHtml = contentType.contains("text/html", ignoreCase = true) ||
            trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true)
        if (!looksLikeHtml) return false
        return code in listOf(200, 302, 401, 403, 407, 429, 503)
    }

    // internal Utilities

    // bridge from OkHttp's callback-based API to Kotlin coroutines
    private suspend fun OkHttpClient.awaitCall(request: Request): Response {
        return suspendCancellableCoroutine { continuation ->
            val call = this.newCall(request)

            continuation.invokeOnCancellation {
                call.cancel()
            }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) {
                        continuation.resume(response)
                    }
                }
            })
        }
    }
}

// exception type for Sharkord API errors, carrying an optional HTTP status code
class SharkordApiException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

// thrown when the server or reverse proxy returns an HTML auth/verification page
// so the app can present a visible in-app WebView for the user to complete it
class ProxyAuthChallengeException(
    val challengeUrl: String,
    message: String,
    val httpCode: Int
) : Exception(message)
