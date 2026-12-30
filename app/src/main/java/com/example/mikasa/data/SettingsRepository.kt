package com.example.mikasa.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class PersistedSnapshot(
    val mode: AgentMode = AgentMode.TALK,
    val settings: Settings = Settings(),
    val messages: List<Message> = emptyList(),
    val logs: List<LogItem> = emptyList(),
    val agents: List<AgentInfo> = emptyList(),
    val skydive: SkydiveStatus = SkydiveStatus(),
    val draft: String = "",
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): PersistedSnapshot {
        val settings = Settings(
            provider = prefs.getString(KEY_PROVIDER, null)
                ?.let { runCatching { ProviderMode.valueOf(it) }.getOrNull() }
                ?: ProviderMode.CUSTOM,
            baseUrl = prefs.getString(KEY_BASE_URL, "https://api.x.ai/v1") ?: "https://api.x.ai/v1",
            apiKey = KeystoreCrypto.decrypt(prefs.getString(KEY_API_KEY, "") ?: ""),
            model = prefs.getString(KEY_MODEL, "grok-4.5") ?: "grok-4.5",
            fallbackModel = prefs.getString(KEY_FALLBACK_MODEL, "grok-4") ?: "grok-4",
            imageModel = prefs.getString(KEY_IMAGE_MODEL, "grok-2-image") ?: "grok-2-image",
            videoModel = prefs.getString(KEY_VIDEO_MODEL, "grok-imagine-video") ?: "grok-imagine-video",
            timeoutMs = prefs.getInt(KEY_TIMEOUT_MS, 12_000).coerceIn(4_000, 60_000),
            retries = prefs.getInt(KEY_RETRIES, 1).coerceIn(0, 3),
            ttsProvider = prefs.getString(KEY_TTS_PROVIDER, null)
                ?.let { runCatching { TtsProvider.valueOf(it) }.getOrNull() }
                ?: TtsProvider.AUTO,
            ttsVoice = prefs.getString(KEY_TTS_VOICE, "eve") ?: "eve",
            deviceVoice = prefs.getString(KEY_DEVICE_VOICE, "") ?: "",
            ttsRate = prefs.getFloat(KEY_TTS_RATE, 1.0f).coerceIn(0.6f, 1.6f),
            speakReplies = prefs.getBoolean(KEY_SPEAK_REPLIES, false),
            subtitlesOverlayEnabled = prefs.getBoolean(KEY_SUBTITLES_OVERLAY, true),
            skydiveEnabled = prefs.getBoolean(KEY_SKYDIVE_ENABLED, false),
            skydiveBaseUrl = prefs.getString(KEY_SKYDIVE_BASE_URL, "https://api.skydive.com/v1")
                ?: "https://api.skydive.com/v1",
            skydiveKey = KeystoreCrypto.decrypt(prefs.getString(KEY_SKYDIVE_KEY, "") ?: ""),
            skydiveAgentId = prefs.getString(KEY_SKYDIVE_AGENT_ID, "") ?: "",
            accessibilityEnabled = prefs.getBoolean(KEY_ACCESSIBILITY_ENABLED, false),
        )

        val mode = prefs.getString(KEY_MODE, null)
            ?.let { runCatching { AgentMode.valueOf(it) }.getOrNull() }
            ?: AgentMode.TALK

        val messages = decodeMessages(prefs.getString(KEY_MESSAGES, null))
        val logs = decodeLogs(prefs.getString(KEY_LOGS, null))
        val agents = decodeAgents(prefs.getString(KEY_AGENTS, null))
        val skydiveState = prefs.getString(KEY_SKY_STATE, null)
            ?.let { runCatching { SkydiveState.valueOf(it) }.getOrNull() }
            ?.let { if (it == SkydiveState.CHECKING) SkydiveState.IDLE else it }
            ?: SkydiveState.EMBEDDED
        val skydiveDetail = if (skydiveState == SkydiveState.IDLE) {
            "Not checked yet"
        } else {
            prefs.getString(KEY_SKY_DETAIL, "Embedded runtime") ?: "Embedded runtime"
        }

        val lastCrash = prefs.getString(KEY_LAST_CRASH, null)
        val mergedLogs = if (!lastCrash.isNullOrBlank()) {
            prefs.edit().remove(KEY_LAST_CRASH).apply()
            (logs + LogItem(level = LogLevel.ERROR, message = sanitizeLog("Recovered from crash: $lastCrash")))
                .takeLast(MAX_LOGS)
        } else {
            logs
        }

        return PersistedSnapshot(
            mode = mode,
            settings = settings,
            messages = messages,
            logs = mergedLogs,
            agents = agents,
            skydive = SkydiveStatus(
                state = skydiveState,
                detail = skydiveDetail,
                checkedAt = prefs.getLong(KEY_SKY_CHECKED_AT, 0L).takeIf { it > 0L },
                latencyMs = prefs.getLong(KEY_SKY_LATENCY_MS, -1L).takeIf { it >= 0L },
            ),
            draft = prefs.getString(KEY_DRAFT, "") ?: "",
        )
    }

    fun saveSettings(settings: Settings) {
        prefs.edit()
            .putString(KEY_PROVIDER, settings.provider.name)
            .putString(KEY_BASE_URL, settings.baseUrl)
            .putString(KEY_API_KEY, KeystoreCrypto.encrypt(settings.apiKey))
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_FALLBACK_MODEL, settings.fallbackModel)
            .putString(KEY_IMAGE_MODEL, settings.imageModel)
            .putString(KEY_VIDEO_MODEL, settings.videoModel)
            .putInt(KEY_TIMEOUT_MS, settings.timeoutMs)
            .putInt(KEY_RETRIES, settings.retries)
            .putString(KEY_TTS_PROVIDER, settings.ttsProvider.name)
            .putString(KEY_TTS_VOICE, settings.ttsVoice)
            .putString(KEY_DEVICE_VOICE, settings.deviceVoice)
            .putFloat(KEY_TTS_RATE, settings.ttsRate)
            .putBoolean(KEY_SPEAK_REPLIES, settings.speakReplies)
            .putBoolean(KEY_SUBTITLES_OVERLAY, settings.subtitlesOverlayEnabled)
            .putBoolean(KEY_SKYDIVE_ENABLED, settings.skydiveEnabled)
            .putString(KEY_SKYDIVE_BASE_URL, settings.skydiveBaseUrl)
            .putString(KEY_SKYDIVE_KEY, KeystoreCrypto.encrypt(settings.skydiveKey))
            .putString(KEY_SKYDIVE_AGENT_ID, settings.skydiveAgentId)
            .putBoolean(KEY_ACCESSIBILITY_ENABLED, settings.accessibilityEnabled)
            .apply()
    }

    fun saveMode(mode: AgentMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
    }

    fun saveDraft(draft: String) {
        prefs.edit().putString(KEY_DRAFT, draft.take(4000)).apply()
    }

    fun saveMessages(messages: List<Message>) {
        val arr = JSONArray()
        messages.takeLast(MAX_SAVED_MESSAGES).forEach { msg ->
            arr.put(
                JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role)
                    put("text", msg.text.take(6000))
                    put("createdAt", msg.createdAt)
                    if (msg.mediaType != null) put("mediaType", msg.mediaType.name)
                    if (!msg.mediaUrl.isNullOrBlank() && msg.mediaUrl.startsWith("https://")) {
                        put("mediaUrl", msg.mediaUrl)
                    }
                    if (msg.meta != null) put("meta", msg.meta)
                }
            )
        }
        prefs.edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    fun saveLogs(logs: List<LogItem>) {
        val arr = JSONArray()
        logs.takeLast(MAX_LOGS).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("at", item.at)
                    put("level", item.level.name)
                    put("message", sanitizeLog(item.message))
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, arr.toString()).apply()
    }

    fun saveAgents(agents: List<AgentInfo>) {
        val arr = JSONArray()
        agents.take(20).forEach { agent ->
            arr.put(
                JSONObject().apply {
                    put("id", agent.id)
                    put("name", agent.name)
                    if (agent.url != null) put("url", agent.url)
                    if (agent.model != null) put("model", agent.model)
                }
            )
        }
        prefs.edit().putString(KEY_AGENTS, arr.toString()).apply()
    }

    fun saveSkydive(status: SkydiveStatus) {
        prefs.edit()
            .putString(KEY_SKY_STATE, status.state.name)
            .putString(KEY_SKY_DETAIL, status.detail)
            .putLong(KEY_SKY_CHECKED_AT, status.checkedAt ?: 0L)
            .putLong(KEY_SKY_LATENCY_MS, status.latencyMs ?: -1L)
            .apply()
    }

    fun recordCrashSync(reason: String) {
        prefs.edit().putString(KEY_LAST_CRASH, sanitizeLog(reason)).commit()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun decodeMessages(raw: String?): List<Message> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val mediaType = obj.optString("mediaType").takeIf { it.isNotEmpty() }
                        ?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
                    val mediaUrl = obj.optString("mediaUrl").takeIf { it.isNotEmpty() }
                    add(
                        Message(
                            id = obj.optString("id", newId()),
                            role = obj.optString("role", "assistant"),
                            text = obj.optString("text", ""),
                            imageDataUrl = null,
                            mediaType = mediaType,
                            mediaUrl = mediaUrl,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            meta = obj.optString("meta").takeIf { it.isNotEmpty() },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeLogs(raw: String?): List<LogItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val level = runCatching {
                        LogLevel.valueOf(obj.optString("level", "INFO"))
                    }.getOrDefault(LogLevel.INFO)
                    add(
                        LogItem(
                            id = obj.optString("id", newId()),
                            at = obj.optLong("at", System.currentTimeMillis()),
                            level = level,
                            message = obj.optString("message", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeAgents(raw: String?): List<AgentInfo> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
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
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "mikasa_ai_v1"
        private const val MAX_SAVED_MESSAGES = 30
        private const val MAX_LOGS = 50

        private const val KEY_PROVIDER = "provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "api_key_enc"
        private const val KEY_MODEL = "model"
        private const val KEY_FALLBACK_MODEL = "fallback_model"
        private const val KEY_IMAGE_MODEL = "image_model"
        private const val KEY_VIDEO_MODEL = "video_model"
        private const val KEY_TIMEOUT_MS = "timeout_ms"
        private const val KEY_RETRIES = "retries"
        private const val KEY_TTS_PROVIDER = "tts_provider"
        private const val KEY_TTS_VOICE = "tts_voice"
        private const val KEY_DEVICE_VOICE = "device_voice"
        private const val KEY_TTS_RATE = "tts_rate"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_SUBTITLES_OVERLAY = "subtitles_overlay_enabled"
        private const val KEY_SKYDIVE_ENABLED = "skydive_enabled"
        private const val KEY_SKYDIVE_BASE_URL = "skydive_base_url"
        private const val KEY_SKYDIVE_KEY = "skydive_key_enc"
        private const val KEY_SKYDIVE_AGENT_ID = "skydive_agent_id"
        private const val KEY_ACCESSIBILITY_ENABLED = "accessibility_enabled"
        private const val KEY_MODE = "mode"
        private const val KEY_MESSAGES = "messages"
        private const val KEY_LOGS = "logs"
        private const val KEY_AGENTS = "agents"
        private const val KEY_SKY_STATE = "sky_state"
        private const val KEY_SKY_DETAIL = "sky_detail"
        private const val KEY_SKY_CHECKED_AT = "sky_checked_at"
        private const val KEY_SKY_LATENCY_MS = "sky_latency_ms"
        private const val KEY_DRAFT = "draft"
        private const val KEY_LAST_CRASH = "last_crash"
    }
}
