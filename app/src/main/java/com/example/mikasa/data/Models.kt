package com.example.mikasa.data

import java.text.DateFormat
import java.util.Date
import java.util.UUID

enum class AgentMode(val label: String, val shortLabel: String, val detail: String) {
    TALK("Talk", "Talk", "Everyday answers"),
    CODE("Code", "Code", "Bugs and code fixes"),
    NAVIGATE("Navigate", "Nav", "Steps for this screen"),
}

enum class ProviderMode { BUILTIN, CUSTOM }

enum class TtsProvider(val label: String) {
    AUTO("Auto"),
    CLOUD("Cloud"),
    DEVICE("Device"),
}

enum class PermState(val label: String) {
    UNKNOWN("Not asked"),
    GRANTED("Allowed"),
    DENIED("Denied"),
    UNSUPPORTED("Unavailable"),
}

enum class AppView { CHAT, SETTINGS, CALL }

enum class SkydiveState { EMBEDDED, IDLE, CHECKING, ONLINE, OFFLINE }

enum class LogLevel { INFO, WARN, ERROR }

data class ProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val fallbackModel: String,
)

data class ModelPreset(
    val id: String,
    val label: String,
)

enum class MediaType { IMAGE, VIDEO }

data class Settings(
    val provider: ProviderMode = ProviderMode.CUSTOM,
    val baseUrl: String = "https://api.x.ai/v1",
    val apiKey: String = "",
    val model: String = "grok-4.5",
    val fallbackModel: String = "grok-4",
    val imageModel: String = "grok-2-image",
    val videoModel: String = "grok-imagine-video",
    val timeoutMs: Int = 12_000,
    val retries: Int = 1,
    val ttsProvider: TtsProvider = TtsProvider.AUTO,
    val ttsVoice: String = "eve",
    val deviceVoice: String = "",
    val ttsRate: Float = 1.0f,
    val speakReplies: Boolean = false,
    val subtitlesOverlayEnabled: Boolean = true,
    val skydiveEnabled: Boolean = false,
    val skydiveBaseUrl: String = "https://api.skydive.com/v1",
    val skydiveKey: String = "",
    val skydiveAgentId: String = "",
    val accessibilityEnabled: Boolean = false,
)

data class Message(
    val id: String = newId(),
    val role: String, // "user" | "assistant"
    val text: String,
    val imageDataUrl: String? = null,
    val mediaType: MediaType? = null,
    val mediaUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val meta: String? = null,
)

data class LogItem(
    val id: String = newId(),
    val at: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val message: String,
)

data class AgentInfo(
    val id: String,
    val name: String,
    val url: String? = null,
    val model: String? = null,
)

data class SkydiveStatus(
    val state: SkydiveState = SkydiveState.EMBEDDED,
    val detail: String = "Embedded runtime",
    val checkedAt: Long? = null,
    val latencyMs: Long? = null,
)

data class PermissionsState(
    val microphone: PermState = PermState.UNKNOWN,
    val camera: PermState = PermState.UNKNOWN,
    val notifications: PermState = PermState.UNKNOWN,
    val overlayGranted: Boolean = false,
    val accessibilityServiceEnabled: Boolean = false,
    val accessibilityServiceConnected: Boolean = false,
)

data class SelectedNode(
    val id: String,
    val label: String,
    val source: String = "in_app",
)

data class ScreenNode(
    val id: String,
    val label: String,
    val source: String = "in_app",
    val isClickable: Boolean = true,
)

data class Attachment(
    val name: String,
    val dataUrl: String,
)

data class DeviceVoiceInfo(
    val name: String,
    val locale: String,
    val displayLabel: String,
)

val PROVIDER_PRESETS = listOf(
    ProviderPreset(
        id = "xai",
        label = "xAI Grok",
        baseUrl = "https://api.x.ai/v1",
        defaultModel = "grok-4.5",
        fallbackModel = "grok-4",
    ),
    ProviderPreset(
        id = "openai",
        label = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        fallbackModel = "gpt-4o-mini",
    ),
    ProviderPreset(
        id = "openrouter",
        label = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "x-ai/grok-4",
        fallbackModel = "openai/gpt-4o-mini",
    ),
    ProviderPreset(
        id = "groq",
        label = "Groq",
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        fallbackModel = "llama-3.1-8b-instant",
    ),
    ProviderPreset(
        id = "gemini",
        label = "Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
        fallbackModel = "gemini-2.5-flash-lite",
    ),
)

val MODEL_PRESETS = listOf(
    ModelPreset("grok-4.5", "Grok 4.5"),
    ModelPreset("grok-4", "Grok 4"),
    ModelPreset("grok-3", "Grok 3"),
    ModelPreset("gpt-4.1-mini", "GPT-4.1 mini"),
    ModelPreset("llama-3.3-70b-versatile", "Llama 3.3 70B"),
)

val IMAGE_MODEL_PRESETS = listOf(
    ModelPreset("grok-2-image", "Grok 2 Image"),
    ModelPreset("gpt-image-1", "GPT Image 1"),
    ModelPreset("dall-e-3", "DALL-E 3"),
)

val VIDEO_MODEL_PRESETS = listOf(
    ModelPreset("grok-imagine-video", "Grok Video"),
    ModelPreset("sora-2", "Sora 2"),
)

private val VIDEO_URL_REGEX = Regex("https://[^\\s)\"'>]+\\.(?:mp4|webm|mov)(?:\\?[^\\s)\"'>]*)?", RegexOption.IGNORE_CASE)
private val IMAGE_URL_REGEX = Regex("https://[^\\s)\"'>]+\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s)\"'>]*)?", RegexOption.IGNORE_CASE)

fun detectInlineMedia(text: String): Pair<MediaType, String>? {
    VIDEO_URL_REGEX.find(text)?.value?.let { return MediaType.VIDEO to it }
    IMAGE_URL_REGEX.find(text)?.value?.let { return MediaType.IMAGE to it }
    return null
}

val CLOUD_VOICES = listOf("eve", "ara", "rex", "sal", "leo")

val IN_APP_SCREEN_NODES = listOf(
    ScreenNode("mic", "Voice command microphone"),
    ScreenNode("camera", "Camera or image attachment"),
    ScreenNode("mode", "Mode selector (Talk / Code / Nav)"),
    ScreenNode("open-settings", "Open Settings"),
    ScreenNode("screen-map", "Toggle screen map"),
    ScreenNode("select-control", "Select control mode"),
    ScreenNode("composer", "Message text input"),
    ScreenNode("live-call", "Start live voice call"),
    ScreenNode("send", "Send message"),
)

fun newId(): String = UUID.randomUUID().toString()

fun sanitizeLog(message: String): String {
    return message
        .replace(Regex("sky_live_[a-zA-Z0-9_-]+"), "sky_live_…")
        .replace(Regex("sk-[a-zA-Z0-9_-]{8,}"), "sk-…")
        .replace(Regex("AIza[0-9A-Za-z_-]{16,}"), "AIza…")
        .replace(Regex("Bearer\\s+\\S+", RegexOption.IGNORE_CASE), "Bearer …")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(240)
}

fun formatClock(timestamp: Long): String {
    return try {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp))
    } catch (_: Exception) {
        ""
    }
}
