package com.example.mikasa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mikasa.data.CLOUD_VOICES
import com.example.mikasa.data.IMAGE_MODEL_PRESETS
import com.example.mikasa.data.LogLevel
import com.example.mikasa.data.MODEL_PRESETS
import com.example.mikasa.data.PROVIDER_PRESETS
import com.example.mikasa.data.ProviderMode
import com.example.mikasa.data.Settings
import com.example.mikasa.data.TtsProvider
import com.example.mikasa.data.VIDEO_MODEL_PRESETS
import com.example.mikasa.data.formatClock
import com.example.mikasa.ui.MikasaUiState
import com.example.mikasa.ui.components.AccessibilityDisclosureDialog
import com.example.mikasa.ui.components.MikasaChoiceButton
import com.example.mikasa.ui.components.MikasaFieldLabel
import com.example.mikasa.ui.components.MikasaOutlineButton
import com.example.mikasa.ui.components.MikasaPanel
import com.example.mikasa.ui.components.MikasaPrimaryButton
import com.example.mikasa.ui.components.MikasaSoftButton
import com.example.mikasa.ui.components.MikasaTextField
import com.example.mikasa.ui.components.MikasaToggleRow
import com.example.mikasa.ui.theme.MikasaAccent
import com.example.mikasa.ui.theme.MikasaBg
import com.example.mikasa.ui.theme.MikasaElevated
import com.example.mikasa.ui.theme.MikasaFg
import com.example.mikasa.ui.theme.MikasaLine
import com.example.mikasa.ui.theme.MikasaMuted
import com.example.mikasa.ui.theme.MikasaOk
import com.example.mikasa.ui.theme.MikasaWarn

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MikasaUiState,
    onBack: () -> Unit,
    onUpdateSettings: ((Settings) -> Settings) -> Unit,
    onToggleSkydive: (Boolean) -> Unit,
    onTestModel: () -> Unit,
    onTestSkydive: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestCamera: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onShowAccessibilityDisclosure: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoForRestricted: () -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onResetAll: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var showApiKey by remember { mutableStateOf(false) }
    var showSkyKey by remember { mutableStateOf(false) }
    var cloudVoiceExpanded by remember { mutableStateOf(false) }
    var deviceVoiceExpanded by remember { mutableStateOf(false) }
    var armReset by remember { mutableStateOf(false) }

    val settings = state.settings
    val perms = state.permissions

    if (state.showAccessibilityDisclosure) {
        AccessibilityDisclosureDialog(
            onConfirm = onOpenAccessibilitySettings,
            onOpenRestrictedSettings = {
                onShowAccessibilityDisclosure(false)
                onOpenAppInfoForRestricted()
            },
            onDismiss = { onShowAccessibilityDisclosure(false) },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MikasaBg)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("settings_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to chat",
                    tint = MikasaFg,
                )
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                color = MikasaFg,
            )
        }
        HorizontalDivider(color = MikasaLine, thickness = 1.dp)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Model & Provider panel
                MikasaPanel(title = "Model") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MikasaChoiceButton(
                            text = "Preset",
                            active = settings.provider == ProviderMode.BUILTIN,
                            onClick = { onUpdateSettings { it.copy(provider = ProviderMode.BUILTIN) } },
                            modifier = Modifier.weight(1f),
                            testTag = "provider_builtin",
                        )
                        MikasaChoiceButton(
                            text = "Custom",
                            active = settings.provider == ProviderMode.CUSTOM,
                            onClick = { onUpdateSettings { it.copy(provider = ProviderMode.CUSTOM) } },
                            modifier = Modifier.weight(1f),
                            testTag = "provider_custom",
                        )
                    }

                    MikasaFieldLabel("Quick provider select")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PROVIDER_PRESETS.forEach { preset ->
                            val isActive = settings.baseUrl.trimEnd('/') == preset.baseUrl.trimEnd('/')
                            MikasaChoiceButton(
                                text = preset.label,
                                active = isActive,
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(
                                            baseUrl = preset.baseUrl,
                                            model = preset.defaultModel,
                                            fallbackModel = preset.fallbackModel,
                                        )
                                    }
                                },
                                testTag = "provider_preset_${preset.id}",
                            )
                        }
                    }

                    MikasaFieldLabel("Model presets")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MODEL_PRESETS.forEach { preset ->
                            MikasaChoiceButton(
                                text = preset.label,
                                active = settings.model == preset.id,
                                onClick = { onUpdateSettings { it.copy(model = preset.id) } },
                                testTag = "model_preset_${preset.id}",
                            )
                        }
                    }

                    Column {
                        MikasaFieldLabel("Model id (type any model)")
                        MikasaTextField(
                            value = settings.model,
                            onValueChange = { value -> onUpdateSettings { it.copy(model = value) } },
                            placeholder = "e.g. grok-4.5, gpt-4.1-mini",
                            modifier = Modifier.testTag("model_id_input"),
                        )
                    }

                    Column {
                        MikasaFieldLabel("Fallback model")
                        MikasaTextField(
                            value = settings.fallbackModel,
                            onValueChange = { value -> onUpdateSettings { it.copy(fallbackModel = value) } },
                            placeholder = "Optional backup model id",
                            modifier = Modifier.testTag("fallback_model_input"),
                        )
                    }

                    Text(
                        text = "Tap a preset above or manually type any OpenAI-compatible model ID. If the primary model fails, Mikasa tries the fallback once.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                    )
                }

                // 2. API Connection panel (Base URL & API Key always editable)
                MikasaPanel(title = "API") {
                    Column {
                        MikasaFieldLabel("Base URL / Endpoint")
                        MikasaTextField(
                            value = settings.baseUrl,
                            onValueChange = { value -> onUpdateSettings { it.copy(baseUrl = value) } },
                            placeholder = "https://api.x.ai/v1",
                            keyboardType = KeyboardType.Uri,
                            modifier = Modifier.testTag("base_url_input"),
                        )
                    }

                    Column {
                        MikasaFieldLabel("API key (encrypted on device)")
                        MikasaTextField(
                            value = settings.apiKey,
                            onValueChange = { value -> onUpdateSettings { it.copy(apiKey = value) } },
                            placeholder = "Paste your API key",
                            isSecret = !showApiKey,
                            keyboardType = KeyboardType.Password,
                            modifier = Modifier.testTag("api_key_input"),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showApiKey = !showApiKey },
                                    modifier = Modifier.testTag("toggle_api_key_icon"),
                                ) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showApiKey) "Hide key" else "Show key",
                                        tint = MikasaMuted,
                                    )
                                }
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MikasaSoftButton(
                            text = if (showApiKey) "Hide key" else "Show key",
                            onClick = { showApiKey = !showApiKey },
                            modifier = Modifier.testTag("toggle_key_button"),
                        )
                        MikasaPrimaryButton(
                            text = if (state.busy) "Checking…" else "Test connection",
                            onClick = onTestModel,
                            enabled = !state.busy,
                            modifier = Modifier.testTag("test_model_button"),
                        )
                    }

                    if (state.modelTestNote.isNotBlank()) {
                        Text(
                            text = state.modelTestNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.modelTestNote.startsWith("Connected")) MikasaOk else MikasaMuted,
                        )
                    }

                    Column {
                        MikasaFieldLabel("Timeout")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(8_000, 12_000, 20_000).forEach { ms ->
                                MikasaChoiceButton(
                                    text = "${ms / 1000}s",
                                    active = settings.timeoutMs == ms,
                                    onClick = { onUpdateSettings { it.copy(timeoutMs = ms) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    Column {
                        MikasaFieldLabel("Retries")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0, 1, 2).forEach { count ->
                                MikasaChoiceButton(
                                    text = count.toString(),
                                    active = settings.retries == count,
                                    onClick = { onUpdateSettings { it.copy(retries = count) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // 3. Voice panel
                MikasaPanel(title = "Voice") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TtsProvider.entries.forEach { provider ->
                            MikasaChoiceButton(
                                text = provider.label,
                                active = settings.ttsProvider == provider,
                                onClick = { onUpdateSettings { it.copy(ttsProvider = provider) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Text(
                        text = "Auto tries cloud speech first, then Android Text-to-Speech on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                    )

                    // Cloud voice picker
                    Column {
                        MikasaFieldLabel("Cloud voice")
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MikasaBg,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MikasaLine),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { cloudVoiceExpanded = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(settings.ttsVoice, style = MaterialTheme.typography.bodyMedium, color = MikasaFg)
                                    Icon(Icons.Filled.ArrowDropDown, null, tint = MikasaMuted)
                                }
                            }
                            DropdownMenu(
                                expanded = cloudVoiceExpanded,
                                onDismissRequest = { cloudVoiceExpanded = false },
                                containerColor = MikasaElevated,
                            ) {
                                CLOUD_VOICES.forEach { voice ->
                                    DropdownMenuItem(
                                        text = { Text(voice, color = MikasaFg) },
                                        onClick = {
                                            cloudVoiceExpanded = false
                                            onUpdateSettings { it.copy(ttsVoice = voice) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Device voice picker
                    Column {
                        MikasaFieldLabel("Device voice")
                        Box {
                            val selectedLabel = state.deviceVoices.firstOrNull { it.name == settings.deviceVoice }?.displayLabel
                                ?: "System default"
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MikasaBg,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MikasaLine),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { deviceVoiceExpanded = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = selectedLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MikasaFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, null, tint = MikasaMuted)
                                }
                            }
                            DropdownMenu(
                                expanded = deviceVoiceExpanded,
                                onDismissRequest = { deviceVoiceExpanded = false },
                                containerColor = MikasaElevated,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("System default", color = MikasaFg) },
                                    onClick = {
                                        deviceVoiceExpanded = false
                                        onUpdateSettings { it.copy(deviceVoice = "") }
                                    },
                                )
                                state.deviceVoices.forEach { voice ->
                                    DropdownMenuItem(
                                        text = { Text(voice.displayLabel, color = MikasaFg, maxLines = 1) },
                                        onClick = {
                                            deviceVoiceExpanded = false
                                            onUpdateSettings { it.copy(deviceVoice = voice.name) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Column {
                        MikasaFieldLabel("Speed")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0.92f to "Slow", 1.0f to "Normal", 1.08f to "Fast").forEach { (rate, label) ->
                                MikasaChoiceButton(
                                    text = label,
                                    active = kotlin.math.abs(settings.ttsRate - rate) < 0.02f,
                                    onClick = { onUpdateSettings { it.copy(ttsRate = rate) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    MikasaToggleRow(
                        label = "Speak replies",
                        detail = "Live calls always speak. This also speaks chat replies.",
                        checked = settings.speakReplies,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(speakReplies = checked) } },
                    )
                    MikasaToggleRow(
                        label = "Floating live subtitles overlay",
                        detail = "Shows draggable real-time subtitles over other apps during a live voice call.",
                        checked = settings.subtitlesOverlayEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(subtitlesOverlayEnabled = checked) } },
                        testTag = "subtitles_overlay_switch",
                    )
                }

                // 3b. Media Models panel (Image & Video generation)
                MikasaPanel(title = "Media Models") {
                    MikasaFieldLabel("Image generation model")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IMAGE_MODEL_PRESETS.forEach { preset ->
                            MikasaChoiceButton(
                                text = preset.label,
                                active = settings.imageModel == preset.id,
                                onClick = { onUpdateSettings { it.copy(imageModel = preset.id) } },
                            )
                        }
                    }
                    MikasaTextField(
                        value = settings.imageModel,
                        onValueChange = { value -> onUpdateSettings { it.copy(imageModel = value) } },
                        placeholder = "e.g. grok-2-image, gpt-image-1",
                        modifier = Modifier.testTag("image_model_input"),
                    )

                    MikasaFieldLabel("Video generation model")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VIDEO_MODEL_PRESETS.forEach { preset ->
                            MikasaChoiceButton(
                                text = preset.label,
                                active = settings.videoModel == preset.id,
                                onClick = { onUpdateSettings { it.copy(videoModel = preset.id) } },
                            )
                        }
                    }
                    MikasaTextField(
                        value = settings.videoModel,
                        onValueChange = { value -> onUpdateSettings { it.copy(videoModel = value) } },
                        placeholder = "e.g. grok-imagine-video",
                        modifier = Modifier.testTag("video_model_input"),
                    )
                    Text(
                        text = "Use the Camera menu, type /image or /video, or say \"generate image of …\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                    )
                }

                // 4. Skydive panel
                MikasaPanel(title = "Skydive") {
                    MikasaToggleRow(
                        label = "Remote Skydive",
                        detail = "Lists agents and keeps a live connection status. Chat still uses the model above.",
                        checked = settings.skydiveEnabled,
                        onCheckedChange = onToggleSkydive,
                    )
                    Column {
                        MikasaFieldLabel("Endpoint")
                        MikasaTextField(
                            value = settings.skydiveBaseUrl,
                            onValueChange = { value -> onUpdateSettings { it.copy(skydiveBaseUrl = value) } },
                            placeholder = "https://api.skydive.com/v1",
                            keyboardType = KeyboardType.Uri,
                        )
                    }
                    Column {
                        MikasaFieldLabel("Skydive key")
                        MikasaTextField(
                            value = settings.skydiveKey,
                            onValueChange = { value -> onUpdateSettings { it.copy(skydiveKey = value) } },
                            placeholder = "sky_live_…",
                            isSecret = !showSkyKey,
                            keyboardType = KeyboardType.Password,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikasaSoftButton(
                            text = if (showSkyKey) "Hide key" else "Show key",
                            onClick = { showSkyKey = !showSkyKey },
                        )
                        MikasaPrimaryButton(
                            text = "Test Skydive",
                            onClick = onTestSkydive,
                        )
                    }
                    Text(
                        text = buildString {
                            append(state.skydive.state.name.lowercase())
                            append(" · ")
                            append(state.skydive.detail)
                            if (state.skydive.latencyMs != null) append(" · ${state.skydive.latencyMs}ms")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                    )
                    if (state.skydiveNote.isNotBlank()) {
                        Text(state.skydiveNote, style = MaterialTheme.typography.bodySmall, color = MikasaMuted)
                    }
                    if (state.agents.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.agents.forEach { agent ->
                                MikasaChoiceButton(
                                    text = agent.name,
                                    active = settings.skydiveAgentId == agent.id,
                                    onClick = { onUpdateSettings { it.copy(skydiveAgentId = agent.id) } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // 5. Accessibility Service panel (Full permission & restricted settings handling)
                MikasaPanel(title = "Accessibility Service") {
                    val statusColor = when {
                        perms.accessibilityServiceConnected -> MikasaOk
                        perms.accessibilityServiceEnabled -> MikasaWarn
                        else -> MikasaAccent
                    }
                    val statusText = when {
                        perms.accessibilityServiceConnected -> "Connected & active"
                        perms.accessibilityServiceEnabled -> "Enabled (waiting to bind)"
                        else -> "Not enabled in Android Settings"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MikasaFg,
                        )
                    }

                    MikasaToggleRow(
                        label = "Screen Access Toolbar",
                        detail = "Show Map & Select tools in chat and attach screen context to prompts.",
                        checked = settings.accessibilityEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(accessibilityEnabled = checked) } },
                        testTag = "access_enabled_switch",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MikasaPrimaryButton(
                            text = if (perms.accessibilityServiceEnabled) "Manage Service" else "Enable Service",
                            onClick = {
                                if (perms.accessibilityServiceEnabled) {
                                    onOpenAccessibilitySettings()
                                } else {
                                    onShowAccessibilityDisclosure(true)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("enable_accessibility_button"),
                        )
                        MikasaSoftButton(
                            text = "Restricted Fix",
                            onClick = onOpenAppInfoForRestricted,
                            modifier = Modifier.testTag("restricted_settings_button"),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "1. Tap \"Enable Service\" and toggle Mikasa Screen Assistant ON.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MikasaMuted,
                        )
                        Text(
                            text = "2. On Android 13+, if the switch is grayed out (\"Restricted setting\"), tap \"Restricted Fix\", open the 3-dot menu (top-right), tap \"Allow restricted settings\", then return and enable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MikasaMuted,
                        )
                        Text(
                            text = "3. Cross-app voice commands: \"scroll down\", \"scroll up\", \"swipe left/right\", \"tap <button>\", \"home\", \"recents\", \"notifications\", or \"back\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MikasaMuted,
                        )
                    }
                }

                // 6. Permissions panel
                MikasaPanel(title = "Permissions") {
                    PermissionRow("Microphone", perms.microphone.label, onRequestMic, "allow_mic_button")
                    PermissionRow("Camera", perms.camera.label, onRequestCamera, "allow_camera_button")
                    PermissionRow("Notifications", perms.notifications.label, onRequestNotifications, "allow_notif_button")
                    PermissionRow(
                        label = "Overlay Subtitles",
                        status = if (perms.overlayGranted) "Allowed" else "Off",
                        onAllow = onOpenOverlaySettings,
                        testTag = "allow_overlay_button",
                    )
                    PermissionRow(
                        label = "Accessibility Service",
                        status = if (perms.accessibilityServiceConnected) "Active" else if (perms.accessibilityServiceEnabled) "Enabled" else "Off",
                        onAllow = {
                            if (perms.accessibilityServiceEnabled) onOpenAccessibilitySettings()
                            else onShowAccessibilityDisclosure(true)
                        },
                        testTag = "allow_a11y_button",
                    )
                }

                // 7. Diagnostics panel
                MikasaPanel(title = "Diagnostics") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MikasaSoftButton(text = "Copy", onClick = onCopyLogs, modifier = Modifier.testTag("copy_logs_button"))
                        MikasaSoftButton(text = "Clear logs", onClick = onClearLogs, modifier = Modifier.testTag("clear_logs_button"))
                        if (armReset) {
                            MikasaPrimaryButton(
                                text = "Confirm reset",
                                onClick = {
                                    armReset = false
                                    onResetAll()
                                },
                                modifier = Modifier.testTag("confirm_reset_button"),
                            )
                        } else {
                            MikasaOutlineButton(
                                text = "Reset app",
                                onClick = { armReset = true },
                                modifier = Modifier.testTag("reset_app_button"),
                            )
                        }
                    }

                    if (state.logs.isEmpty()) {
                        Text(
                            text = "No diagnostics yet. Tests and failures land here. Keys are never written.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MikasaMuted,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.logs.asReversed().take(30).forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${formatClock(item.at)} ${item.level.name.lowercase()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.level == LogLevel.ERROR) MikasaAccent else MikasaMuted,
                                    )
                                    Text(
                                        text = item.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MikasaFg,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    status: String,
    onAllow: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MikasaFg)
            Text(text = status, style = MaterialTheme.typography.bodySmall, color = MikasaMuted)
        }
        MikasaSoftButton(
            text = "Allow",
            onClick = onAllow,
            modifier = Modifier.testTag(testTag),
        )
    }
}
