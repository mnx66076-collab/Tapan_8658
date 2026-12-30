package com.example.mikasa.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

sealed class ChatResult {
    data class Success(
        val text: String,
        val model: String,
        val usedFallback: Boolean,
        val attempts: Int,
        val latencyMs: Long,
    ) : ChatResult()

    data class Failure(
        val error: String,
        val attempts: Int,
        val latencyMs: Long,
    ) : ChatResult()
}

sealed class ProbeResult {
    data class Success(
        val attempts: Int,
        val latencyMs: Long,
        val agents: List<AgentInfo>,
    ) : ProbeResult()

    data class Failure(
        val error: String,
        val attempts: Int,
        val latencyMs: Long,
    ) : ProbeResult()
}

sealed class TtsResult {
    data class Success(val mime: String, val audioBytes: ByteArray) : TtsResult()
    data class Failure(val error: String) : TtsResult()
}

sealed class MediaGenResult {
    data class Success(
        val mediaType: MediaType,
        val mediaUrl: String, // https URL or data:image/...;base64,...
        val model: String,
        val latencyMs: Long,
        val revisedPrompt: String? = null,
    ) : MediaGenResult()

    data class Failure(val error: String, val latencyMs: Long = 0L) : MediaGenResult()
}

private class HttpFailure(message: String, val status: Int?) : IOException(message)

class AiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    private fun clientForTimeout(timeoutMs: Int): OkHttpClient {
        val ms = timeoutMs.coerceIn(4_000, 60_000).toLong()
        return baseClient.newBuilder()
            .connectTimeout(ms, TimeUnit.MILLISECONDS)
            .readTimeout(ms, TimeUnit.MILLISECONDS)
            .writeTimeout(ms, TimeUnit.MILLISECONDS)
            .callTimeout(ms + 2_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    private fun validateHttpsUrl(raw: String): okhttp3.HttpUrl {
        val trimmed = raw.trim()
        val url = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Base URL must be a valid https:// URL.")
        if (!url.isHttps) {
            throw IllegalArgumentException("Base URL must use https:// for security.")
        }
        val host = url.host.lowercase()
        if (host.isBlank() || host == "0.0.0.0" || host == "169.254.169.254") {
            throw IllegalArgumentException("That host is not allowed.")
        }
        return url
    }

    private fun chatCompletionsUrl(baseRaw: String): String {
        val fallback = baseRaw.ifBlank { "https://api.x.ai/v1" }
        val parsed = validateHttpsUrl(fallback)
        val path = parsed.encodedPath.trimEnd('/')
        if (path.endsWith("/chat/completions")) {
            return parsed.newBuilder().query(null).fragment(null).build().toString()
        }
        val newPath = when {
            path.endsWith("/v1") || path.endsWith("/openai") -> "$path/chat/completions"
            path.isEmpty() || path == "/" -> "/v1/chat/completions"
            else -> "$path/chat/completions"
        }
        return parsed.newBuilder().encodedPath(newPath).query(null).fragment(null).build().toString()
    }

    private fun agentsUrl(baseRaw: String): String {
        val parsed = validateHttpsUrl(baseRaw)
        val path = parsed.encodedPath.trimEnd('/')
        val root = when {
            path.endsWith("/v1") -> path
            path.isEmpty() || path == "/" -> "/v1"
            else -> "$path/v1"
        }
        return parsed.newBuilder()
            .encodedPath("$root/agents")
            .query("limit=20")
            .fragment(null)
            .build()
            .toString()
    }

    private fun ttsUrl(baseRaw: String): String {
        val parsed = validateHttpsUrl(baseRaw.ifBlank { "https://api.x.ai/v1" })
        val path = parsed.encodedPath.trimEnd('/')
        val root = when {
            path.endsWith("/v1") -> path
            path.endsWith("/chat/completions") -> path.removeSuffix("/chat/completions")
            path.isEmpty() || path == "/" -> "/v1"
            else -> path
        }
        return parsed.newBuilder()
            .encodedPath("$root/tts")
            .query(null)
            .fragment(null)
            .build()
            .toString()
    }

    private fun cleanKey(key: String): String {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || trimmed.contains('\n') || trimmed.contains('\r')) {
            throw IllegalArgumentException("Add an API key in Settings first.")
        }
        return trimmed
    }

    private fun shouldRetry(status: Int?): Boolean {
        if (status == null) return true
        return status == 408 || status == 429 || status >= 500
    }

    private fun errorFromBody(status: Int, text: String): String {
        runCatching {
            val obj = JSONObject(text)
            val err = obj.opt("error")
            if (err is String && err.isNotBlank()) return err.take(180)
            if (err is JSONObject) {
                val msg = err.optString("message")
                if (msg.isNotBlank()) return msg.take(180)
            }
            val msg = obj.optString("message")
            if (msg.isNotBlank()) return msg.take(180)
        }
        return when (status) {
            401, 403 -> "The API key was rejected ($status)."
            404 -> "Model or endpoint path not found (404)."
            429 -> "Rate limit reached (429)."
            else -> "Request failed ($status)."
        }
    }

    private fun buildSystemPrompt(
        mode: AgentMode,
        screenContext: String,
        agent: AgentInfo?,
    ): String {
        val modePrompt = when (mode) {
            AgentMode.CODE -> "Help with coding and bug fixes. Name the likely cause, the change, and how to verify it."
            AgentMode.NAVIGATE -> "Help the user operate this device or app. Use short numbered steps. Only reference visible controls from screen context when provided."
            AgentMode.TALK -> "Talk plainly and briefly."
        }
        val parts = mutableListOf(
            "You are Mikasa, the assistant inside the Mikasa Android app. Reply in the user's language. No emoji.",
            modePrompt,
        )
        if (screenContext.isNotBlank()) {
            parts.add("Screen context:\n${screenContext.trim()}")
        }
        if (agent != null) {
            parts.add(
                "A Skydive agent is linked: ${agent.name} (${agent.model ?: "model unset"}). You cannot execute code inside that remote sandbox directly."
            )
        }
        return parts.joinToString("\n\n")
    }

    private suspend fun <T> withRetries(retries: Int, block: suspend () -> T): Pair<T, Int> {
        val total = (retries.coerceIn(0, 3)) + 1
        var lastError: Throwable? = null
        for (attempt in 1..total) {
            try {
                return block() to attempt
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                lastError = e
                val status = (e as? HttpFailure)?.status
                if (attempt == total || !shouldRetry(status)) break
                delay(350L * attempt)
            }
        }
        throw lastError ?: IOException("Request failed")
    }

    private suspend fun executePost(
        url: String,
        apiKey: String,
        payload: String,
        timeoutMs: Int,
    ): Triple<Int, String, Long> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $apiKey")
            .build()
        try {
            clientForTimeout(timeoutMs).newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(0L)
                if (response.code in 300..399) {
                    throw HttpFailure("The endpoint tried to redirect, which is blocked.", response.code)
                }
                Triple(response.code, body, latency)
            }
        } catch (e: SocketTimeoutException) {
            throw HttpFailure("Request timed out.", null)
        } catch (e: HttpFailure) {
            throw e
        } catch (e: IOException) {
            throw HttpFailure("Could not reach endpoint: ${e.message ?: "network error"}", null)
        }
    }

    private suspend fun completeOnce(
        url: String,
        apiKey: String,
        model: String,
        messages: List<Message>,
        mode: AgentMode,
        screenContext: String,
        agent: AgentInfo?,
        maxTokens: Int,
        timeoutMs: Int,
        retries: Int,
    ): Triple<String, Long, Int> {
        val history = messages.takeLast(12)
        val lastIdx = history.lastIndex
        val jsonMessages = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", buildSystemPrompt(mode, screenContext, agent))
                }
            )
            history.forEachIndexed { idx, msg ->
                put(
                    JSONObject().apply {
                        put("role", if (msg.role == "user") "user" else "assistant")
                        val imageUrl = if (idx == lastIdx) msg.imageDataUrl else null
                        if (!imageUrl.isNullOrBlank()) {
                            val parts = JSONArray().apply {
                                put(
                                    JSONObject().apply {
                                        put("type", "text")
                                        put("text", msg.text.ifBlank { "What do you see in this image?" })
                                    }
                                )
                                put(
                                    JSONObject().apply {
                                        put("type", "image_url")
                                        put("image_url", JSONObject().put("url", imageUrl))
                                    }
                                )
                            }
                            put("content", parts)
                        } else {
                            put("content", msg.text)
                        }
                    }
                )
            }
        }

        val bodyJson = JSONObject().apply {
            put("model", model.trim())
            put("max_tokens", maxTokens)
            put("messages", jsonMessages)
        }.toString()

        val (result, attempts) = withRetries(retries) {
            val res = executePost(url, apiKey, bodyJson, timeoutMs)
            if (res.first !in 200..299) {
                throw HttpFailure(errorFromBody(res.first, res.second), res.first)
            }
            res
        }

        val replyText = runCatching {
            val root = JSONObject(result.second)
            val choices = root.optJSONArray("choices")
            val msgObj = choices?.optJSONObject(0)?.optJSONObject("message")
            val content = msgObj?.opt("content")
            when (content) {
                is String -> content
                is JSONArray -> buildString {
                    for (i in 0 until content.length()) {
                        append(content.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
                else -> ""
            }
        }.getOrElse {
            throw IOException("The model returned an unreadable response.")
        }.trim()

        if (replyText.isEmpty()) {
            throw IOException("The model returned an empty reply.")
        }
        return Triple(replyText, result.third, attempts)
    }

    suspend fun completeChat(
        settings: Settings,
        messages: List<Message>,
        mode: AgentMode,
        screenContext: String,
        agent: AgentInfo?,
        maxTokens: Int = 700,
    ): ChatResult {
        val started = System.currentTimeMillis()
        if (messages.isEmpty()) {
            return ChatResult.Failure("Write a message first.", 0, 0L)
        }
        val key = try {
            cleanKey(settings.apiKey)
        } catch (e: IllegalArgumentException) {
            return ChatResult.Failure(e.message ?: "Add an API key in Settings.", 0, 0L)
        }
        val url = try {
            chatCompletionsUrl(settings.baseUrl)
        } catch (e: IllegalArgumentException) {
            return ChatResult.Failure(e.message ?: "Invalid Base URL.", 0, 0L)
        }
        val primaryModel = settings.model.trim()
        if (primaryModel.isEmpty()) {
            return ChatResult.Failure("Enter an AI model ID in Settings.", 0, 0L)
        }

        return try {
            val (text, latency, attempts) = completeOnce(
                url = url,
                apiKey = key,
                model = primaryModel,
                messages = messages,
                mode = mode,
                screenContext = screenContext,
                agent = agent,
                maxTokens = maxTokens,
                timeoutMs = settings.timeoutMs,
                retries = settings.retries,
            )
            ChatResult.Success(text, primaryModel, false, attempts, latency)
        } catch (ce: CancellationException) {
            throw ce
        } catch (primaryErr: Throwable) {
            val status = (primaryErr as? HttpFailure)?.status
            val fallback = settings.fallbackModel.trim()
            val canFallback = fallback.isNotEmpty() && fallback != primaryModel && status != 401 && status != 403
            if (!canFallback) {
                return ChatResult.Failure(
                    error = primaryErr.message ?: "Request failed.",
                    attempts = settings.retries + 1,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
                )
            }
            try {
                val (text, _, secondAttempts) = completeOnce(
                    url = url,
                    apiKey = key,
                    model = fallback,
                    messages = messages,
                    mode = mode,
                    screenContext = screenContext,
                    agent = agent,
                    maxTokens = maxTokens,
                    timeoutMs = settings.timeoutMs,
                    retries = 0,
                )
                ChatResult.Success(
                    text = text,
                    model = fallback,
                    usedFallback = true,
                    attempts = settings.retries + 1 + secondAttempts,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (fallbackErr: Throwable) {
                ChatResult.Failure(
                    error = fallbackErr.message ?: primaryErr.message ?: "Request failed.",
                    attempts = settings.retries + 2,
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
                )
            }
        }
    }

    suspend fun probeSkydive(
        baseUrl: String,
        apiKey: String,
        timeoutMs: Int,
        retries: Int,
    ): ProbeResult {
        val started = System.currentTimeMillis()
        val key = try {
            cleanKey(apiKey)
        } catch (_: IllegalArgumentException) {
            return ProbeResult.Failure("Add a Skydive key first.", 0, 0L)
        }
        val url = try {
            agentsUrl(baseUrl)
        } catch (e: IllegalArgumentException) {
            return ProbeResult.Failure(e.message ?: "Invalid Skydive URL.", 0, 0L)
        }

        return try {
            val (result, attempts) = withRetries(retries) {
                withContext(Dispatchers.IO) {
                    val callStart = System.currentTimeMillis()
                    val request = Request.Builder()
                        .url(url)
                        .get()
                        .header("Authorization", "Bearer $key")
                        .header("Accept", "application/json")
                        .build()
                    try {
                        clientForTimeout(timeoutMs).newCall(request).execute().use { response ->
                            val body = response.body?.string().orEmpty()
                            val latency = (System.currentTimeMillis() - callStart).coerceAtLeast(0L)
                            if (response.code in 300..399) {
                                throw HttpFailure("Skydive endpoint redirected.", response.code)
                            }
                            if (response.code !in 200..299) {
                                throw HttpFailure(errorFromBody(response.code, body), response.code)
                            }
                            body to latency
                        }
                    } catch (e: SocketTimeoutException) {
                        throw HttpFailure("Skydive timed out.", null)
                    } catch (e: HttpFailure) {
                        throw e
                    } catch (e: IOException) {
                        throw HttpFailure("Could not reach Skydive.", null)
                    }
                }
            }
            val agents = runCatching {
                val root = JSONObject(result.first)
                val arr = root.optJSONArray("agents") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length().coerceAtMost(20)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        if (id.isNotBlank() && name.isNotBlank()) {
                            add(
                                AgentInfo(
                                    id = id,
                                    name = name,
                                    url = obj.optString("url").takeIf { it.isNotEmpty() },
                                    model = obj.optString("model").takeIf { it.isNotEmpty() },
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())

            ProbeResult.Success(attempts, result.second, agents)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            ProbeResult.Failure(
                error = e.message ?: "Skydive could not be reached.",
                attempts = retries + 1,
                latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
            )
        }
    }

    suspend fun synthesizeSpeech(
        baseUrl: String,
        apiKey: String,
        text: String,
        voice: String,
    ): TtsResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext TtsResult.Failure("Cloud voice requires an API key in Settings.")
        }
        val cleanVoice = voice.trim()
        if (!Regex("^[a-zA-Z0-9_-]{1,40}$").matches(cleanVoice)) {
            return@withContext TtsResult.Failure("Unknown voice ID.")
        }
        val url = try {
            ttsUrl(baseUrl)
        } catch (e: IllegalArgumentException) {
            return@withContext TtsResult.Failure(e.message ?: "Invalid Base URL for TTS.")
        }
        val payload = JSONObject().apply {
            put("text", text.take(500))
            put("voice_id", cleanVoice)
        }.toString()
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .build()
        try {
            clientForTimeout(20_000).newCall(request).execute().use { response ->
                val bytes = response.body?.bytes() ?: ByteArray(0)
                if (response.code in 300..399) {
                    return@withContext TtsResult.Failure("Voice endpoint redirected.")
                }
                if (response.code !in 200..299) {
                    val bodyText = String(bytes, Charsets.UTF_8)
                    return@withContext TtsResult.Failure(errorFromBody(response.code, bodyText))
                }
                val mime = response.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                    .ifBlank { "audio/mpeg" }
                if (mime.contains("json", ignoreCase = true) || bytes.size < 32 || bytes.size > 1_500_000) {
                    return@withContext TtsResult.Failure("Cloud voice returned unusable audio.")
                }
                TtsResult.Success(mime, bytes)
            }
        } catch (e: SocketTimeoutException) {
            TtsResult.Failure("Cloud voice timed out.")
        } catch (e: IOException) {
            TtsResult.Failure("Cloud voice unavailable.")
        }
    }

    private fun mediaEndpointUrl(baseRaw: String, suffix: String): String {
        val parsed = validateHttpsUrl(baseRaw.ifBlank { "https://api.x.ai/v1" })
        val path = parsed.encodedPath.trimEnd('/')
        val root = when {
            path.endsWith("/chat/completions") -> path.removeSuffix("/chat/completions")
            path.endsWith("/v1") || path.endsWith("/openai") -> path
            path.isEmpty() || path == "/" -> "/v1"
            else -> path
        }
        return parsed.newBuilder()
            .encodedPath("$root/$suffix")
            .query(null)
            .fragment(null)
            .build()
            .toString()
    }

    suspend fun generateImage(
        settings: Settings,
        prompt: String,
    ): MediaGenResult {
        val started = System.currentTimeMillis()
        val trimmedPrompt = prompt.trim()
        if (trimmedPrompt.isEmpty()) {
            return MediaGenResult.Failure("Describe the image first.")
        }
        val key = try {
            cleanKey(settings.apiKey)
        } catch (e: IllegalArgumentException) {
            return MediaGenResult.Failure(e.message ?: "Add an API key in Settings.")
        }
        val url = try {
            mediaEndpointUrl(settings.baseUrl, "images/generations")
        } catch (e: IllegalArgumentException) {
            return MediaGenResult.Failure(e.message ?: "Invalid Base URL.")
        }
        val model = settings.imageModel.trim().ifBlank { "grok-2-image" }
        val payload = JSONObject().apply {
            put("model", model)
            put("prompt", trimmedPrompt)
            put("n", 1)
            put("response_format", "b64_json")
        }.toString()

        return try {
            val res = executePost(url, key, payload, settings.timeoutMs.coerceAtLeast(30_000))
            if (res.first !in 200..299) {
                // Retry once without response_format in case provider only returns URLs
                val fallbackPayload = JSONObject().apply {
                    put("model", model)
                    put("prompt", trimmedPrompt)
                    put("n", 1)
                }.toString()
                val retryRes = if (res.first == 400) {
                    executePost(url, key, fallbackPayload, settings.timeoutMs.coerceAtLeast(30_000))
                } else res
                if (retryRes.first !in 200..299) {
                    return MediaGenResult.Failure(
                        errorFromBody(retryRes.first, retryRes.second),
                        (System.currentTimeMillis() - started).coerceAtLeast(0L),
                    )
                }
                parseImageGenResponse(retryRes.second, model, retryRes.third)
            } else {
                parseImageGenResponse(res.second, model, res.third)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            MediaGenResult.Failure(
                e.message ?: "Image generation failed.",
                (System.currentTimeMillis() - started).coerceAtLeast(0L),
            )
        }
    }

    private fun parseImageGenResponse(raw: String, model: String, latencyMs: Long): MediaGenResult {
        return runCatching {
            val root = JSONObject(raw)
            val first = root.optJSONArray("data")?.optJSONObject(0)
                ?: return MediaGenResult.Failure("No image returned by model.", latencyMs)
            val revised = first.optString("revised_prompt").takeIf { it.isNotBlank() }
            val b64 = first.optString("b64_json")
            val remoteUrl = first.optString("url")
            val mediaUrl = when {
                b64.isNotBlank() -> "data:image/png;base64,$b64"
                remoteUrl.startsWith("https://") -> remoteUrl
                else -> return MediaGenResult.Failure("Image response was empty.", latencyMs)
            }
            MediaGenResult.Success(MediaType.IMAGE, mediaUrl, model, latencyMs, revised)
        }.getOrElse {
            MediaGenResult.Failure("Unreadable image response.", latencyMs)
        }
    }

    suspend fun generateVideo(
        settings: Settings,
        prompt: String,
    ): MediaGenResult {
        val started = System.currentTimeMillis()
        val trimmedPrompt = prompt.trim()
        if (trimmedPrompt.isEmpty()) {
            return MediaGenResult.Failure("Describe the video first.")
        }
        val key = try {
            cleanKey(settings.apiKey)
        } catch (e: IllegalArgumentException) {
            return MediaGenResult.Failure(e.message ?: "Add an API key in Settings.")
        }
        val url = try {
            mediaEndpointUrl(settings.baseUrl, "videos/generations")
        } catch (e: IllegalArgumentException) {
            return MediaGenResult.Failure(e.message ?: "Invalid Base URL.")
        }
        val model = settings.videoModel.trim().ifBlank { "grok-imagine-video" }
        val payload = JSONObject().apply {
            put("model", model)
            put("prompt", trimmedPrompt)
        }.toString()

        return try {
            val res = executePost(url, key, payload, settings.timeoutMs.coerceAtLeast(45_000))
            if (res.first !in 200..299) {
                return MediaGenResult.Failure(
                    errorFromBody(res.first, res.second),
                    (System.currentTimeMillis() - started).coerceAtLeast(0L),
                )
            }
            val root = JSONObject(res.second)
            val directUrl = root.optJSONObject("video")?.optString("url")
                ?.takeIf { it.startsWith("https://") }
                ?: root.optJSONArray("data")?.optJSONObject(0)?.optString("url")
                    ?.takeIf { it.startsWith("https://") }
                ?: root.optString("url").takeIf { it.startsWith("https://") }

            if (directUrl != null) {
                MediaGenResult.Success(MediaType.VIDEO, directUrl, model, res.third)
            } else {
                val requestId = root.optString("request_id").ifBlank { root.optString("id") }
                if (requestId.isNotBlank()) {
                    MediaGenResult.Failure(
                        "Video job queued (id: $requestId). Paste the resulting https:// .mp4 URL in chat once ready.",
                        res.third,
                    )
                } else {
                    MediaGenResult.Failure("No video URL returned by provider.", res.third)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            MediaGenResult.Failure(
                e.message ?: "Video generation failed.",
                (System.currentTimeMillis() - started).coerceAtLeast(0L),
            )
        }
    }
}
