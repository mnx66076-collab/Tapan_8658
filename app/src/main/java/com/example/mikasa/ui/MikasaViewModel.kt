package com.example.mikasa.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mikasa.MikasaApplication
import com.example.mikasa.accessibility.MikasaAccessibilityService
import com.example.mikasa.data.AgentInfo
import com.example.mikasa.data.AgentMode
import com.example.mikasa.data.AiClient
import com.example.mikasa.data.AppView
import com.example.mikasa.data.Attachment
import com.example.mikasa.data.ChatResult
import com.example.mikasa.data.CommandMatcher
import com.example.mikasa.data.DeviceVoiceInfo
import com.example.mikasa.data.IN_APP_SCREEN_NODES
import com.example.mikasa.data.LogItem
import com.example.mikasa.data.LogLevel
import com.example.mikasa.data.MediaGenResult
import com.example.mikasa.data.MediaType
import com.example.mikasa.data.Message
import com.example.mikasa.data.PermState
import com.example.mikasa.data.PermissionsState
import com.example.mikasa.data.ProbeResult
import com.example.mikasa.data.ScreenNode
import com.example.mikasa.data.SelectedNode
import com.example.mikasa.data.Settings
import com.example.mikasa.data.SkydiveState
import com.example.mikasa.data.SkydiveStatus
import com.example.mikasa.data.VoiceCommand
import com.example.mikasa.data.detectInlineMedia
import com.example.mikasa.data.sanitizeLog
import com.example.mikasa.service.LiveCallControlEvent
import com.example.mikasa.service.LiveCallEventBus
import com.example.mikasa.service.LiveCallForegroundService
import com.example.mikasa.util.ImageUtils
import com.example.mikasa.voice.SpeechCallbacks
import com.example.mikasa.voice.TtsController
import com.example.mikasa.voice.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CallPhase(val label: String) {
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    MUTED("Muted"),
}

data class MikasaUiState(
    val view: AppView = AppView.CHAT,
    val mode: AgentMode = AgentMode.TALK,
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val attachment: Attachment? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val settings: Settings = Settings(),
    val logs: List<LogItem> = emptyList(),
    val agents: List<AgentInfo> = emptyList(),
    val skydive: SkydiveStatus = SkydiveStatus(),
    val permissions: PermissionsState = PermissionsState(),
    val selectMode: Boolean = false,
    val showMap: Boolean = false,
    val selected: SelectedNode? = null,
    val screenNodes: List<ScreenNode> = IN_APP_SCREEN_NODES,
    val listening: Boolean = false,
    val callPhase: CallPhase = CallPhase.LISTENING,
    val callLine: String = "Listening",
    val callMuted: Boolean = false,
    val modelTestNote: String = "",
    val skydiveNote: String = "",
    val deviceVoices: List<DeviceVoiceInfo> = emptyList(),
    val showAccessibilityDisclosure: Boolean = false,
)

class MikasaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MikasaApplication
    private val repository = app.repository
    private val aiClient = AiClient()
    private val voiceController = VoiceController(application)
    private val ttsController = TtsController(application, aiClient)

    private val _uiState = MutableStateFlow(MikasaUiState())
    val uiState: StateFlow<MikasaUiState> = _uiState.asStateFlow()

    private var callActive = false

    init {
        val snapshot = repository.load()
        _uiState.update {
            it.copy(
                mode = snapshot.mode,
                settings = snapshot.settings,
                messages = snapshot.messages,
                logs = snapshot.logs,
                agents = snapshot.agents,
                skydive = snapshot.skydive,
                draft = snapshot.draft,
            )
        }
        refreshPermissions()

        viewModelScope.launch {
            ttsController.deviceVoices.collect { voices ->
                _uiState.update { it.copy(deviceVoices = voices) }
            }
        }
        viewModelScope.launch {
            MikasaAccessibilityService.isConnected.collect { connected ->
                _uiState.update { state ->
                    state.copy(
                        permissions = state.permissions.copy(
                            accessibilityServiceConnected = connected,
                            accessibilityServiceEnabled = MikasaAccessibilityService.isServiceEnabled(app),
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            MikasaAccessibilityService.screenNodes.collect { nodes ->
                val merged = (nodes + IN_APP_SCREEN_NODES).distinctBy { "${it.source}:${it.id}" }
                _uiState.update { it.copy(screenNodes = merged) }
            }
        }
        viewModelScope.launch {
            LiveCallEventBus.events.collect { event ->
                when (event) {
                    LiveCallControlEvent.TOGGLE_MUTE -> if (callActive) toggleCallMute()
                    LiveCallControlEvent.END_CALL -> if (callActive) endLiveCall()
                }
            }
        }
    }

    fun refreshPermissions() {
        val micGranted = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camGranted = ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val overlayGranted = LiveCallForegroundService.canDrawOverlay(app)
        val a11yEnabled = MikasaAccessibilityService.isServiceEnabled(app)
        val a11yConnected = MikasaAccessibilityService.isConnected.value
        _uiState.update { state ->
            state.copy(
                permissions = state.permissions.copy(
                    microphone = if (micGranted) PermState.GRANTED else if (state.permissions.microphone == PermState.DENIED) PermState.DENIED else PermState.UNKNOWN,
                    camera = if (camGranted) PermState.GRANTED else if (state.permissions.camera == PermState.DENIED) PermState.DENIED else PermState.UNKNOWN,
                    notifications = when {
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> PermState.GRANTED
                        notifGranted -> PermState.GRANTED
                        state.permissions.notifications == PermState.DENIED -> PermState.DENIED
                        else -> PermState.UNKNOWN
                    },
                    overlayGranted = overlayGranted,
                    accessibilityServiceEnabled = a11yEnabled,
                    accessibilityServiceConnected = a11yConnected,
                )
            )
        }
        ttsController.refreshVoices()
    }

    fun onPermissionResult(kind: String, granted: Boolean) {
        val next = if (granted) PermState.GRANTED else PermState.DENIED
        _uiState.update { state ->
            val perms = when (kind) {
                "microphone" -> state.permissions.copy(microphone = next)
                "camera" -> state.permissions.copy(camera = next)
                "notifications" -> state.permissions.copy(notifications = next)
                else -> state.permissions
            }
            state.copy(permissions = perms)
        }
        val label = kind.replaceFirstChar { it.uppercase() }
        pushLog(if (granted) LogLevel.INFO else LogLevel.WARN, "$label ${if (granted) "allowed" else "denied"}")
        if (!granted) {
            setNotice("$label permission was denied.")
        }
    }

    fun setView(view: AppView) {
        if (view != AppView.CALL) {
            callActive = false
            voiceController.stopListening()
            ttsController.stop()
        }
        _uiState.update {
            it.copy(
                view = view,
                selectMode = false,
                showMap = false,
                listening = false,
            )
        }
    }

    fun setMode(mode: AgentMode) {
        _uiState.update { it.copy(mode = mode) }
        repository.saveMode(mode)
    }

    fun setDraft(draft: String) {
        _uiState.update { it.copy(draft = draft) }
        repository.saveDraft(draft)
    }

    fun setNotice(notice: String?) {
        _uiState.update { it.copy(notice = notice) }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(attachment = null) }
    }

    fun toggleShowMap() {
        val nodes = MikasaAccessibilityService.refreshSnapshotNow()
        _uiState.update {
            val merged = (nodes + IN_APP_SCREEN_NODES).distinctBy { n -> "${n.source}:${n.id}" }
            it.copy(showMap = !it.showMap, selectMode = false, screenNodes = merged)
        }
    }

    fun toggleSelectMode() {
        _uiState.update { it.copy(selectMode = !it.selectMode, showMap = false) }
    }

    fun selectNode(node: SelectedNode?) {
        _uiState.update {
            it.copy(
                selected = node,
                selectMode = false,
                showMap = false,
                notice = if (node != null) "Selected ${node.label}" else null,
            )
        }
    }

    fun showAccessibilityDisclosure(show: Boolean) {
        _uiState.update { it.copy(showAccessibilityDisclosure = show) }
    }

    fun openAccessibilitySettings() {
        _uiState.update { it.copy(showAccessibilityDisclosure = false) }
        val opened = MikasaAccessibilityService.openAccessibilitySettings(app)
        if (!opened) {
            setNotice("Could not open Android Accessibility Settings.")
        } else {
            pushLog(LogLevel.INFO, "Opened Android Accessibility Settings")
        }
    }

    fun openAppInfoForRestrictedSettings() {
        val opened = MikasaAccessibilityService.openAppDetailsSettings(app)
        if (!opened) {
            setNotice("Could not open App Info settings.")
        } else {
            pushLog(LogLevel.INFO, "Opened App Info (Allow restricted settings)")
        }
    }

    fun openOverlayPermissionSettings() {
        val opened = LiveCallForegroundService.openOverlayPermissionSettings(app)
        if (!opened) {
            setNotice("Could not open Overlay permission settings.")
        } else {
            pushLog(LogLevel.INFO, "Opened Overlay permission settings")
        }
    }

    fun copyMessageText(text: String) {
        if (text.isBlank()) return
        runCatching {
            val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Mikasa message", text))
            setNotice("Message copied.")
        }.onFailure {
            setNotice("Could not copy message.")
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        val updated = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = updated) }
        repository.saveSettings(updated)
    }

    fun toggleSkydiveEnabled(enabled: Boolean) {
        updateSettings { it.copy(skydiveEnabled = enabled) }
        val nextStatus = if (!enabled) {
            SkydiveStatus(SkydiveState.EMBEDDED, "Embedded runtime", System.currentTimeMillis(), null)
        } else {
            SkydiveStatus(SkydiveState.IDLE, "Not checked yet", null, null)
        }
        _uiState.update { it.copy(skydive = nextStatus) }
        repository.saveSkydive(nextStatus)
    }

    fun attachImageUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val attachment = ImageUtils.uriToAttachment(app, uri)
                _uiState.update { it.copy(attachment = attachment, notice = null) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Could not attach that image."
                setNotice(msg)
                pushLog(LogLevel.WARN, msg)
            }
        }
    }

    fun submitDraft() {
        val state = _uiState.value
        val trimmed = state.draft.trim()
        when {
            trimmed.startsWith("/image ", ignoreCase = true) -> {
                val prompt = trimmed.substring(7).trim()
                _uiState.update { it.copy(draft = "", attachment = null, notice = null) }
                repository.saveDraft("")
                generateMedia(MediaType.IMAGE, prompt)
            }
            trimmed.startsWith("/video ", ignoreCase = true) -> {
                val prompt = trimmed.substring(7).trim()
                _uiState.update { it.copy(draft = "", attachment = null, notice = null) }
                repository.saveDraft("")
                generateMedia(MediaType.VIDEO, prompt)
            }
            else -> {
                submitTurn(state.draft, state.attachment?.dataUrl, speakAfter = state.settings.speakReplies)
            }
        }
    }

    fun generateMedia(type: MediaType, prompt: String) {
        val snap = _uiState.value
        val trimmed = prompt.trim()
        if (snap.busy) {
            setNotice("Mikasa is still working.")
            return
        }
        if (trimmed.isEmpty()) {
            setNotice(if (type == MediaType.IMAGE) "Enter an image prompt." else "Enter a video prompt.")
            return
        }
        val label = if (type == MediaType.IMAGE) "Generate image: $trimmed" else "Generate video: $trimmed"
        val userMsg = Message(role = "user", text = label)
        val updated = (snap.messages + userMsg).takeLast(40)
        _uiState.update { it.copy(busy = true, messages = updated, notice = null) }
        repository.saveMessages(updated)

        viewModelScope.launch {
            val result = if (type == MediaType.IMAGE) {
                aiClient.generateImage(_uiState.value.settings, trimmed)
            } else {
                aiClient.generateVideo(_uiState.value.settings, trimmed)
            }
            when (result) {
                is MediaGenResult.Success -> {
                    val meta = "${result.model} · ${result.latencyMs}ms · ${type.name.lowercase()}"
                    val reply = Message(
                        role = "assistant",
                        text = result.revisedPrompt ?: "Generated ${type.name.lowercase()}",
                        mediaType = result.mediaType,
                        mediaUrl = result.mediaUrl,
                        meta = meta,
                    )
                    val newMsgs = (_uiState.value.messages + reply).takeLast(40)
                    _uiState.update { it.copy(busy = false, messages = newMsgs) }
                    repository.saveMessages(newMsgs)
                    pushLog(LogLevel.INFO, "Media · $meta")
                }
                is MediaGenResult.Failure -> {
                    val fail = Message(role = "assistant", text = result.error)
                    val newMsgs = (_uiState.value.messages + fail).takeLast(40)
                    _uiState.update { it.copy(busy = false, messages = newMsgs) }
                    repository.saveMessages(newMsgs)
                    pushLog(LogLevel.ERROR, result.error)
                }
            }
        }
    }

    fun submitPrompt(prompt: String) {
        val state = _uiState.value
        submitTurn(prompt, null, speakAfter = state.settings.speakReplies)
    }

    private fun submitTurn(
        rawText: String,
        imageDataUrl: String?,
        speakAfter: Boolean,
        onComplete: ((Boolean, String) -> Unit)? = null,
    ) {
        val snap = _uiState.value
        val trimmed = rawText.trim()
        if (snap.busy) {
            onComplete?.invoke(false, "Mikasa is still replying.")
            return
        }
        if (trimmed.isEmpty() && imageDataUrl.isNullOrBlank()) {
            onComplete?.invoke(false, "Write a message first.")
            return
        }

        val userMsg = Message(role = "user", text = trimmed, imageDataUrl = imageDataUrl)
        val updatedMessages = (snap.messages + userMsg).takeLast(40)
        _uiState.update {
            it.copy(
                busy = true,
                messages = updatedMessages,
                draft = "",
                attachment = null,
                notice = null,
            )
        }
        repository.saveDraft("")
        repository.saveMessages(updatedMessages)

        viewModelScope.launch {
            val mid = _uiState.value
            val needsSkyRefresh = mid.settings.skydiveEnabled && (
                mid.skydive.state == SkydiveState.IDLE ||
                    mid.skydive.state == SkydiveState.EMBEDDED ||
                    mid.skydive.checkedAt == null ||
                    System.currentTimeMillis() - (mid.skydive.checkedAt ?: 0L) > 60_000L
                )
            if (needsSkyRefresh) {
                refreshSkydiveInternal()
            }

            val current = _uiState.value
            val activeAgent = if (current.settings.skydiveEnabled) {
                current.agents.firstOrNull { it.id == current.settings.skydiveAgentId }
            } else null
            val screenCtx = if (current.settings.accessibilityEnabled) {
                MikasaAccessibilityService.buildScreenContext(IN_APP_SCREEN_NODES, current.selected)
            } else ""

            val result = aiClient.completeChat(
                settings = current.settings,
                messages = current.messages,
                mode = current.mode,
                screenContext = screenCtx,
                agent = activeAgent,
            )

            when (result) {
                is ChatResult.Success -> {
                    val via = if (_uiState.value.skydive.state == SkydiveState.ONLINE) "Skydive linked" else "Direct API"
                    val meta = buildList {
                        add(result.model)
                        add("${result.latencyMs}ms")
                        add("${result.attempts} attempt${if (result.attempts == 1) "" else "s"}")
                        if (result.usedFallback) add("fallback")
                        add(via)
                    }.joinToString(" · ")
                    val detected = detectInlineMedia(result.text)
                    val reply = Message(
                        role = "assistant",
                        text = result.text,
                        mediaType = detected?.first,
                        mediaUrl = detected?.second,
                        meta = meta,
                    )
                    val newMsgs = (_uiState.value.messages + reply).takeLast(40)
                    _uiState.update { it.copy(busy = false, messages = newMsgs) }
                    repository.saveMessages(newMsgs)
                    pushLog(LogLevel.INFO, "Reply · $meta")
                    onComplete?.invoke(true, result.text)
                    if (speakAfter && !callActive) {
                        speakReply(result.text)
                    }
                }
                is ChatResult.Failure -> {
                    val meta = if (result.attempts > 0) "${result.attempts} attempt(s)" else null
                    val fail = Message(role = "assistant", text = result.error, meta = meta)
                    val newMsgs = (_uiState.value.messages + fail).takeLast(40)
                    _uiState.update { it.copy(busy = false, messages = newMsgs) }
                    repository.saveMessages(newMsgs)
                    pushLog(LogLevel.ERROR, result.error)
                    onComplete?.invoke(false, result.error)
                }
            }
        }
    }

    fun testModelConnection() {
        val state = _uiState.value
        if (state.busy) {
            _uiState.update { it.copy(modelTestNote = "Wait for the current reply to finish.") }
            return
        }
        _uiState.update { it.copy(busy = true, modelTestNote = "Checking…") }
        viewModelScope.launch {
            val result = aiClient.completeChat(
                settings = _uiState.value.settings,
                messages = listOf(Message(role = "user", text = "Reply with the single word OK.")),
                mode = AgentMode.TALK,
                screenContext = "",
                agent = null,
                maxTokens = 16,
            )
            val note = when (result) {
                is ChatResult.Success -> {
                    val line = "Connected · ${result.model} · ${result.latencyMs}ms · ${result.attempts} attempt(s)" +
                        if (result.usedFallback) " · fallback" else ""
                    pushLog(LogLevel.INFO, line)
                    line
                }
                is ChatResult.Failure -> {
                    pushLog(LogLevel.ERROR, "Model test failed: ${result.error}")
                    result.error
                }
            }
            _uiState.update { it.copy(busy = false, modelTestNote = note) }
        }
    }

    fun refreshSkydive() {
        if (!_uiState.value.settings.skydiveEnabled) {
            toggleSkydiveEnabled(true)
        }
        _uiState.update { it.copy(skydiveNote = "Checking…") }
        viewModelScope.launch {
            val note = refreshSkydiveInternal()
            _uiState.update { it.copy(skydiveNote = note) }
        }
    }

    private suspend fun refreshSkydiveInternal(): String {
        val settings = _uiState.value.settings
        if (!settings.skydiveEnabled) {
            val status = SkydiveStatus(SkydiveState.EMBEDDED, "Embedded runtime", System.currentTimeMillis(), null)
            _uiState.update { it.copy(skydive = status) }
            repository.saveSkydive(status)
            return "Embedded runtime"
        }
        if (settings.skydiveKey.isBlank()) {
            val status = SkydiveStatus(SkydiveState.OFFLINE, "Add a Skydive key", System.currentTimeMillis(), null)
            _uiState.update { it.copy(skydive = status) }
            repository.saveSkydive(status)
            pushLog(LogLevel.WARN, "Skydive check skipped: no key")
            return "Add a Skydive key"
        }
        _uiState.update { it.copy(skydive = SkydiveStatus(SkydiveState.CHECKING, "Contacting Skydive")) }
        return when (
            val result = aiClient.probeSkydive(
                baseUrl = settings.skydiveBaseUrl,
                apiKey = settings.skydiveKey,
                timeoutMs = settings.timeoutMs,
                retries = settings.retries,
            )
        ) {
            is ProbeResult.Success -> {
                val chosenAgent = when {
                    settings.skydiveAgentId.isNotBlank() && result.agents.any { it.id == settings.skydiveAgentId } ->
                        settings.skydiveAgentId
                    else -> result.agents.firstOrNull()?.id.orEmpty()
                }
                if (chosenAgent != settings.skydiveAgentId) {
                    updateSettings { it.copy(skydiveAgentId = chosenAgent) }
                }
                val detail = "${result.agents.size} agent${if (result.agents.size == 1) "" else "s"}"
                val status = SkydiveStatus(SkydiveState.ONLINE, detail, System.currentTimeMillis(), result.latencyMs)
                _uiState.update { it.copy(skydive = status, agents = result.agents) }
                repository.saveSkydive(status)
                repository.saveAgents(result.agents)
                pushLog(LogLevel.INFO, "Skydive online · ${result.latencyMs}ms · $detail")
                "Online · $detail · ${result.latencyMs}ms"
            }
            is ProbeResult.Failure -> {
                val status = SkydiveStatus(SkydiveState.OFFLINE, result.error, System.currentTimeMillis(), result.latencyMs)
                _uiState.update { it.copy(skydive = status) }
                repository.saveSkydive(status)
                pushLog(LogLevel.ERROR, "Skydive offline: ${result.error}")
                result.error
            }
        }
    }

    fun speakReply(text: String, onFinished: (() -> Unit)? = null) {
        val settings = _uiState.value.settings
        viewModelScope.launch {
            try {
                val via = ttsController.speak(
                    text = text,
                    provider = settings.ttsProvider,
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    cloudVoice = settings.ttsVoice,
                    deviceVoice = settings.deviceVoice,
                    rate = settings.ttsRate,
                )
                pushLog(LogLevel.INFO, "Spoke with $via voice")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Speech failed."
                pushLog(LogLevel.WARN, msg)
                setNotice(msg)
            } finally {
                onFinished?.invoke()
            }
        }
    }

    fun toggleChatMic() {
        if (_uiState.value.listening) {
            voiceController.stopListening()
            _uiState.update { it.copy(listening = false) }
            return
        }
        if (!voiceController.isAvailable) {
            setNotice("Voice input is not available on this device.")
            pushLog(LogLevel.WARN, "Speech recognition unavailable")
            return
        }
        val started = voiceController.startListening(
            object : SpeechCallbacks {
                override fun onInterim(text: String) {
                    setNotice("Hearing: $text")
                }

                override fun onFinal(text: String) {
                    _uiState.update { it.copy(listening = false, notice = null) }
                    if (!handleVoiceCommand(text)) {
                        submitTurn(text, null, speakAfter = _uiState.value.settings.speakReplies)
                    }
                }

                override fun onEnd() {
                    _uiState.update { it.copy(listening = false) }
                }

                override fun onError(message: String, isFatal: Boolean) {
                    _uiState.update { it.copy(listening = false, notice = message) }
                    if (isFatal) pushLog(LogLevel.WARN, message)
                }
            }
        )
        _uiState.update { it.copy(listening = started) }
    }

    fun startLiveCall() {
        if (!voiceController.isAvailable) {
            setNotice("Voice input is not available on this device. You can still type.")
            pushLog(LogLevel.WARN, "Live call skipped: speech recognition unavailable")
            return
        }
        voiceController.stopListening()
        ttsController.stop()
        callActive = true
        _uiState.update {
            it.copy(
                view = AppView.CALL,
                listening = false,
                callMuted = false,
                callPhase = CallPhase.LISTENING,
                callLine = "Listening",
            )
        }
        LiveCallForegroundService.start(
            context = app,
            phase = CallPhase.LISTENING.label,
            subtitle = "Listening…",
            muted = false,
            showOverlay = _uiState.value.settings.subtitlesOverlayEnabled,
        )
        beginCallListen()
    }

    fun endLiveCall() {
        callActive = false
        voiceController.stopListening()
        ttsController.stop()
        LiveCallForegroundService.stop(app)
        _uiState.update { it.copy(view = AppView.CHAT, notice = "Call ended.") }
    }

    fun toggleCallMute() {
        val nextMuted = !_uiState.value.callMuted
        val nextPhase = if (nextMuted) CallPhase.MUTED else CallPhase.LISTENING
        val nextLine = if (nextMuted) "Muted" else "Listening"
        _uiState.update {
            it.copy(
                callMuted = nextMuted,
                callPhase = nextPhase,
                callLine = nextLine,
            )
        }
        syncLiveCallService(nextPhase, nextLine, nextMuted)
        if (nextMuted) {
            voiceController.stopListening()
            ttsController.stop()
        } else {
            beginCallListen()
        }
    }

    private fun syncLiveCallService(phase: CallPhase, subtitle: String, muted: Boolean = _uiState.value.callMuted) {
        if (!callActive) return
        LiveCallForegroundService.update(
            context = app,
            phase = phase.label,
            subtitle = subtitle,
            muted = muted,
            showOverlay = _uiState.value.settings.subtitlesOverlayEnabled,
        )
    }

    private fun beginCallListen() {
        if (!callActive || _uiState.value.callMuted || _uiState.value.view != AppView.CALL) return
        _uiState.update { it.copy(callPhase = CallPhase.LISTENING, callLine = "Listening") }
        syncLiveCallService(CallPhase.LISTENING, "Listening…")
        voiceController.startListening(
            object : SpeechCallbacks {
                override fun onInterim(text: String) {
                    if (callActive) {
                        _uiState.update { it.copy(callLine = text) }
                        syncLiveCallService(CallPhase.LISTENING, text)
                    }
                }

                override fun onFinal(text: String) {
                    if (!callActive) return
                    voiceController.stopListening()
                    _uiState.update { it.copy(callLine = text) }
                    syncLiveCallService(CallPhase.THINKING, text)
                    if (handleVoiceCommand(text)) {
                        if (callActive && _uiState.value.view == AppView.CALL && !_uiState.value.callMuted) {
                            beginCallListen()
                        }
                        return
                    }
                    _uiState.update { it.copy(callPhase = CallPhase.THINKING) }
                    submitTurn(text, null, speakAfter = false) { ok, replyOrErr ->
                        if (!callActive || _uiState.value.view != AppView.CALL) return@submitTurn
                        if (ok) {
                            _uiState.update { it.copy(callPhase = CallPhase.SPEAKING, callLine = replyOrErr) }
                            syncLiveCallService(CallPhase.SPEAKING, replyOrErr)
                            speakReply(replyOrErr) {
                                if (callActive && !_uiState.value.callMuted && _uiState.value.view == AppView.CALL) {
                                    beginCallListen()
                                }
                            }
                        } else {
                            _uiState.update { it.copy(callLine = replyOrErr) }
                            syncLiveCallService(CallPhase.LISTENING, replyOrErr)
                            if (callActive && !_uiState.value.callMuted && _uiState.value.view == AppView.CALL) {
                                beginCallListen()
                            }
                        }
                    }
                }

                override fun onEnd() {
                    if (callActive && !_uiState.value.callMuted && _uiState.value.callPhase == CallPhase.LISTENING) {
                        beginCallListen()
                    }
                }

                override fun onError(message: String, isFatal: Boolean) {
                    if (!callActive) return
                    _uiState.update {
                        it.copy(
                            callLine = message,
                            callMuted = if (isFatal) true else it.callMuted,
                            callPhase = if (isFatal) CallPhase.MUTED else it.callPhase,
                        )
                    }
                    syncLiveCallService(
                        if (isFatal) CallPhase.MUTED else _uiState.value.callPhase,
                        message,
                        muted = if (isFatal) true else _uiState.value.callMuted,
                    )
                    if (isFatal) pushLog(LogLevel.WARN, message)
                }
            }
        )
    }

    private fun handleVoiceCommand(raw: String): Boolean {
        val cmd = CommandMatcher.match(raw) ?: return false
        when (cmd) {
            VoiceCommand.OpenSettings -> setView(AppView.SETTINGS)
            VoiceCommand.OpenChat -> setView(AppView.CHAT)
            VoiceCommand.GoBack -> {
                if (_uiState.value.view == AppView.CHAT) {
                    val ok = MikasaAccessibilityService.performBack()
                    if (!ok) setNotice("Enable Accessibility Service to navigate back across apps.")
                } else {
                    setView(AppView.CHAT)
                }
            }
            VoiceCommand.GoHome -> {
                val ok = MikasaAccessibilityService.performHome()
                if (!ok) setNotice("Enable Accessibility Service for Home command.")
                else pushLog(LogLevel.INFO, "Action: Home")
            }
            VoiceCommand.OpenRecents -> {
                val ok = MikasaAccessibilityService.performRecents()
                if (!ok) setNotice("Enable Accessibility Service for Recents command.")
                else pushLog(LogLevel.INFO, "Action: Recents")
            }
            VoiceCommand.OpenNotifications -> {
                val ok = MikasaAccessibilityService.performNotifications()
                if (!ok) setNotice("Enable Accessibility Service for Notifications command.")
                else pushLog(LogLevel.INFO, "Action: Notifications")
            }
            is VoiceCommand.Scroll -> {
                val ok = MikasaAccessibilityService.performScroll(cmd.direction)
                if (!ok) setNotice("Enable Accessibility Service to scroll across apps.")
                else {
                    setNotice("Scrolled ${cmd.direction}.")
                    pushLog(LogLevel.INFO, "Action: Scroll ${cmd.direction}")
                }
            }
            is VoiceCommand.Swipe -> {
                val ok = MikasaAccessibilityService.performSwipe(cmd.direction)
                if (!ok) setNotice("Enable Accessibility Service to swipe across apps.")
                else {
                    setNotice("Swiped ${cmd.direction}.")
                    pushLog(LogLevel.INFO, "Action: Swipe ${cmd.direction}")
                }
            }
            is VoiceCommand.TapTarget -> {
                val ok = MikasaAccessibilityService.performTapByText(cmd.label)
                if (!ok) setNotice("Could not tap \"${cmd.label}\". Check Accessibility Service or label.")
                else {
                    setNotice("Tapped \"${cmd.label}\".")
                    pushLog(LogLevel.INFO, "Action: Tap ${cmd.label}")
                }
            }
            is VoiceCommand.GenerateImage -> {
                setView(AppView.CHAT)
                generateMedia(MediaType.IMAGE, cmd.prompt)
            }
            is VoiceCommand.GenerateVideo -> {
                setView(AppView.CHAT)
                generateMedia(MediaType.VIDEO, cmd.prompt)
            }
            VoiceCommand.EndCall -> endLiveCall()
            VoiceCommand.StartCall -> startLiveCall()
            VoiceCommand.ClearChat -> {
                _uiState.update { it.copy(messages = emptyList(), notice = "Chat cleared.") }
                repository.saveMessages(emptyList())
                pushLog(LogLevel.INFO, "Chat cleared")
            }
            is VoiceCommand.SetMode -> {
                setMode(cmd.mode)
                setNotice("${cmd.mode.label} mode")
            }
            VoiceCommand.Inspect, VoiceCommand.StopInspect, VoiceCommand.ShowMap -> {
                if (!_uiState.value.settings.accessibilityEnabled) {
                    setNotice("Turn on Access in Settings first.")
                    return true
                }
                setView(AppView.CHAT)
                when (cmd) {
                    VoiceCommand.Inspect -> _uiState.update { it.copy(selectMode = true, showMap = false) }
                    VoiceCommand.StopInspect -> _uiState.update { it.copy(selectMode = false) }
                    VoiceCommand.ShowMap -> toggleShowMap()
                    else -> Unit
                }
            }
            VoiceCommand.Repeat -> {
                val last = _uiState.value.messages.lastOrNull { it.role == "assistant" }
                if (last == null) setNotice("Nothing to repeat yet.") else speakReply(last.text)
            }
        }
        return true
    }

    fun pushLog(level: LogLevel, message: String) {
        val item = LogItem(level = level, message = sanitizeLog(message))
        val updated = (_uiState.value.logs + item).takeLast(50)
        _uiState.update { it.copy(logs = updated) }
        repository.saveLogs(updated)
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
        repository.saveLogs(emptyList())
    }

    fun copyLogsToClipboard() {
        val logs = _uiState.value.logs
        val text = if (logs.isEmpty()) {
            "No diagnostics yet."
        } else {
            logs.joinToString("\n") { "${it.at} ${it.level.name} ${it.message}" }
        }
        runCatching {
            val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Mikasa diagnostics", text))
            setNotice("Diagnostics copied.")
        }.onFailure {
            setNotice("Could not copy diagnostics.")
        }
    }

    fun resetAllData() {
        callActive = false
        voiceController.stopListening()
        ttsController.stop()
        repository.clearAll()
        _uiState.update {
            MikasaUiState(
                notice = "App data cleared on this device.",
                deviceVoices = it.deviceVoices,
                permissions = it.permissions,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        callActive = false
        voiceController.destroy()
        ttsController.shutdown()
    }
}
