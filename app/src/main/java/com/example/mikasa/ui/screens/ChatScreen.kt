package com.example.mikasa.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.mikasa.R
import com.example.mikasa.data.AgentMode
import com.example.mikasa.data.MediaType
import com.example.mikasa.data.Message
import com.example.mikasa.data.SelectedNode
import com.example.mikasa.data.SkydiveState
import com.example.mikasa.data.formatClock
import com.example.mikasa.ui.MikasaUiState
import com.example.mikasa.ui.components.MikasaPrimaryButton
import com.example.mikasa.ui.components.MikasaTextField
import com.example.mikasa.ui.theme.MikasaAccent
import com.example.mikasa.ui.theme.MikasaAccentFg
import com.example.mikasa.ui.theme.MikasaBg
import com.example.mikasa.ui.theme.MikasaElevated
import com.example.mikasa.ui.theme.MikasaFg
import com.example.mikasa.ui.theme.MikasaLine
import com.example.mikasa.ui.theme.MikasaMuted
import com.example.mikasa.ui.theme.MikasaOk
import com.example.mikasa.ui.theme.MikasaSubtle
import com.example.mikasa.ui.theme.MikasaWarn

private val QUICK_PROMPTS = listOf(
    "What can you do here?",
    "Help me fix a bug in this screen",
    "How do I start a live call?",
)

@Composable
fun ChatScreen(
    state: MikasaUiState,
    onMicClick: () -> Unit,
    onCameraClick: () -> Unit,
    onPhotoPickerClick: () -> Unit,
    onGenerateMedia: (MediaType, String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onSelectMode: (AgentMode) -> Unit,
    onOpenSettings: () -> Unit,
    onStartCall: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSendDraft: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onToggleMap: () -> Unit,
    onToggleSelectMode: () -> Unit,
    onPickNode: (SelectedNode?) -> Unit,
) {
    var modeMenuOpen by remember { mutableStateOf(false) }
    var mediaMenuOpen by remember { mutableStateOf(false) }
    var pendingMediaType by remember { mutableStateOf<MediaType?>(null) }
    var mediaPromptDraft by remember { mutableStateOf("") }
    var fullscreenImage by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    if (pendingMediaType != null) {
        val targetType = pendingMediaType!!
        AlertDialog(
            onDismissRequest = { pendingMediaType = null },
            containerColor = MikasaElevated,
            title = {
                Text(
                    text = if (targetType == MediaType.IMAGE) "Generate Image" else "Generate Video",
                    style = MaterialTheme.typography.titleLarge,
                    color = MikasaFg,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (targetType == MediaType.IMAGE) {
                            "Uses model: ${state.settings.imageModel.ifBlank { "grok-2-image" }}"
                        } else {
                            "Uses model: ${state.settings.videoModel.ifBlank { "grok-imagine-video" }}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                    )
                    MikasaTextField(
                        value = mediaPromptDraft,
                        onValueChange = { mediaPromptDraft = it },
                        placeholder = if (targetType == MediaType.IMAGE) "Describe the image…" else "Describe the video scene…",
                        singleLine = false,
                        modifier = Modifier.testTag("media_prompt_input"),
                    )
                }
            },
            confirmButton = {
                MikasaPrimaryButton(
                    text = "Generate",
                    enabled = mediaPromptDraft.isNotBlank(),
                    onClick = {
                        val prompt = mediaPromptDraft.trim()
                        mediaPromptDraft = ""
                        pendingMediaType = null
                        onGenerateMedia(targetType, prompt)
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingMediaType = null }) {
                    Text("Cancel", color = MikasaMuted)
                }
            },
        )
    }

    if (fullscreenImage != null) {
        val imgSrc = fullscreenImage!!
        Dialog(
            onDismissRequest = { fullscreenImage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MikasaBg.copy(alpha = 0.96f))
                    .clickable { fullscreenImage = null },
                contentAlignment = Alignment.Center,
            ) {
                if (imgSrc.startsWith("data:image")) {
                    val bmp = remember(imgSrc) { decodeDataUrlBitmap(imgSrc) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Fullscreen generated image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                        )
                    }
                } else {
                    AsyncImage(
                        model = imgSrc,
                        contentDescription = "Fullscreen image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                    )
                }
                IconButton(
                    onClick = { fullscreenImage = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = MikasaFg)
                }
            }
        }
    }

    LaunchedEffect(state.messages.size, state.busy) {
        val total = state.messages.size + if (state.busy) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val statusColor = when (state.skydive.state) {
        SkydiveState.ONLINE -> MikasaOk
        SkydiveState.OFFLINE -> MikasaAccent
        SkydiveState.CHECKING -> MikasaWarn
        SkydiveState.IDLE, SkydiveState.EMBEDDED -> if (state.settings.apiKey.isNotBlank()) MikasaOk else MikasaMuted
    }
    val statusLabel = when (state.skydive.state) {
        SkydiveState.ONLINE -> "Skydive · ${state.skydive.detail}"
        SkydiveState.OFFLINE -> "Skydive offline"
        SkydiveState.CHECKING -> "Checking Skydive"
        SkydiveState.IDLE -> "Skydive not checked"
        SkydiveState.EMBEDDED -> if (state.settings.apiKey.isNotBlank()) {
            state.settings.model.ifBlank { "Ready" }
        } else {
            "Embedded · Set key"
        }
    }

    val selectBorder = if (state.selectMode) BorderStroke(1.5.dp, MikasaAccent) else null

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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mikasa_mark),
                contentDescription = "Mikasa logo",
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Mikasa",
                    style = MaterialTheme.typography.titleLarge,
                    color = MikasaFg,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Mic button
            IconButton(
                onClick = {
                    if (state.selectMode) {
                        onPickNode(SelectedNode("mic", "Voice command microphone"))
                    } else {
                        onMicClick()
                    }
                },
                modifier = Modifier.testTag("mic_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = if (state.listening) "Stop voice" else "Voice command",
                    tint = if (state.listening) MikasaAccent else MikasaFg,
                    modifier = Modifier.size(22.dp),
                )
            }

            // Camera / Photo Picker button
            Box {
                IconButton(
                    onClick = {
                        if (state.selectMode) {
                            onPickNode(SelectedNode("camera", "Camera or attachment"))
                        } else {
                            mediaMenuOpen = true
                        }
                    },
                    modifier = Modifier.testTag("camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = "Camera or attachment",
                        tint = MikasaFg,
                        modifier = Modifier.size(22.dp),
                    )
                }
                DropdownMenu(
                    expanded = mediaMenuOpen,
                    onDismissRequest = { mediaMenuOpen = false },
                    containerColor = MikasaElevated,
                ) {
                    DropdownMenuItem(
                        text = { Text("Take photo", color = MikasaFg) },
                        leadingIcon = { Icon(Icons.Filled.CameraAlt, null, tint = MikasaFg) },
                        onClick = {
                            mediaMenuOpen = false
                            onCameraClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Choose from gallery", color = MikasaFg) },
                        leadingIcon = { Icon(Icons.Filled.PhotoLibrary, null, tint = MikasaFg) },
                        onClick = {
                            mediaMenuOpen = false
                            onPhotoPickerClick()
                        },
                    )
                    HorizontalDivider(color = MikasaLine, modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = { Text("Generate image", color = MikasaFg) },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, tint = MikasaAccent) },
                        onClick = {
                            mediaMenuOpen = false
                            pendingMediaType = MediaType.IMAGE
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Generate video", color = MikasaFg) },
                        leadingIcon = { Icon(Icons.Filled.Videocam, null, tint = MikasaAccent) },
                        onClick = {
                            mediaMenuOpen = false
                            pendingMediaType = MediaType.VIDEO
                        },
                    )
                }
            }

            // Mode + Settings menu
            Box {
                TextButton(
                    onClick = {
                        if (state.selectMode) {
                            onPickNode(SelectedNode("mode", "Mode selector (${state.mode.label})"))
                        } else {
                            modeMenuOpen = true
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mode_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        text = state.mode.shortLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MikasaFg,
                    )
                }
                DropdownMenu(
                    expanded = modeMenuOpen,
                    onDismissRequest = { modeMenuOpen = false },
                    containerColor = MikasaElevated,
                    modifier = Modifier.widthIn(min = 216.dp),
                ) {
                    AgentMode.entries.forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (state.mode == item) MikasaAccent else MikasaFg,
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MikasaMuted,
                                    )
                                }
                            },
                            onClick = {
                                modeMenuOpen = false
                                onSelectMode(item)
                            },
                        )
                    }
                    HorizontalDivider(color = MikasaLine, modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = { Text("Settings", style = MaterialTheme.typography.bodyMedium, color = MikasaFg) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                tint = MikasaFg,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            modeMenuOpen = false
                            onOpenSettings()
                        },
                        modifier = Modifier.testTag("open_settings_item"),
                    )
                }
            }
        }

        HorizontalDivider(color = MikasaLine, thickness = 1.dp)

        // Optional Accessibility toolbar
        if (state.settings.accessibilityEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (state.showMap) MikasaSubtle else MikasaBg,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onToggleMap)
                        .testTag("screen_map_button"),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text("Map", style = MaterialTheme.typography.labelLarge, color = MikasaFg)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (state.selectMode) MikasaAccent else MikasaBg,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onToggleSelectMode)
                        .testTag("select_control_button"),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            text = if (state.selectMode) "Tap a control" else "Select",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.selectMode) MikasaAccentFg else MikasaFg,
                        )
                    }
                }
                val chipLabel = state.selected?.label ?: if (state.permissions.accessibilityServiceConnected) {
                    "Service live"
                } else {
                    "Access on"
                }
                Text(
                    text = chipLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.selected != null) MikasaFg else MikasaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = state.selected != null) { onPickNode(null) }
                        .padding(vertical = 8.dp),
                )
            }
            HorizontalDivider(color = MikasaLine, thickness = 1.dp)
        }

        // Expandable Screen Map drawer
        if (state.showMap) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .background(MikasaElevated)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (state.screenNodes.isEmpty()) {
                    item {
                        Text(
                            text = "No controls detected on this screen yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MikasaMuted,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(state.screenNodes, key = { "${it.source}:${it.id}" }) { node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onPickNode(SelectedNode(node.id, node.label, node.source)) }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = node.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MikasaFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (node.source == "accessibility") "system" else "app",
                                style = MaterialTheme.typography.labelSmall,
                                color = MikasaMuted,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MikasaLine, thickness = 1.dp)
        }

        // Main conversation or empty state
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (state.messages.isEmpty() && !state.busy) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 520.dp)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Ask Mikasa.",
                        style = MaterialTheme.typography.displaySmall,
                        color = MikasaFg,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Chat, a voice command, or a live call. Nothing is sent until you do.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MikasaMuted,
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        QUICK_PROMPTS.forEach { prompt ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MikasaElevated,
                                border = selectBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        if (state.selectMode) {
                                            onPickNode(SelectedNode("prompt", prompt))
                                        } else {
                                            onSendPrompt(prompt)
                                        }
                                    },
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MikasaFg,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                )
                            }
                        }
                    }
                    if (state.settings.apiKey.isBlank()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MikasaBg,
                            border = BorderStroke(1.dp, MikasaLine),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenSettings)
                                .testTag("configure_api_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Configure Model, Base URL & API Key",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MikasaMuted,
                                )
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MikasaAccent,
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        MessageItem(
                            message = msg,
                            onCopy = { onCopyMessage(msg.text) },
                            onOpenImage = { url -> fullscreenImage = url },
                        )
                    }
                    if (state.busy) {
                        item(key = "thinking") {
                            Text(
                                text = "Thinking",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MikasaMuted,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Composer footer
        HorizontalDivider(color = MikasaLine, thickness = 1.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MikasaBg)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!state.notice.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismissNotice,
                        modifier = Modifier.testTag("dismiss_notice_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss notice",
                            tint = MikasaMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (state.attachment != null) {
                val bmp = remember(state.attachment.dataUrl) {
                    decodeDataUrlBitmap(state.attachment.dataUrl)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Attached image preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                    }
                    Text(
                        text = state.attachment.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MikasaMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onRemoveAttachment) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove attachment",
                            tint = MikasaFg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Input pill matching screenshot
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MikasaElevated,
                border = selectBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.draft.isEmpty()) {
                            Text(
                                text = if (state.mode == AgentMode.CODE) "Describe the bug" else "Message Mikasa",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MikasaMuted,
                            )
                        }
                        BasicTextField(
                            value = state.draft,
                            onValueChange = onDraftChange,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MikasaFg),
                            cursorBrush = SolidColor(MikasaAccent),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (!state.busy && (state.draft.isNotBlank() || state.attachment != null)) {
                                    onSendDraft()
                                }
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("composer_input"),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MikasaBg.copy(alpha = 0f),
                        border = BorderStroke(1.dp, MikasaLine),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                if (state.selectMode) {
                                    onPickNode(SelectedNode("live-call", "Live call button"))
                                } else {
                                    onStartCall()
                                }
                            }
                            .testTag("live_call_button"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "Live",
                                style = MaterialTheme.typography.labelLarge,
                                color = MikasaFg,
                            )
                        }
                    }

                    val canSend = !state.busy && (state.draft.isNotBlank() || state.attachment != null)
                    IconButton(
                        onClick = {
                            if (state.selectMode) {
                                onPickNode(SelectedNode("send", "Send message button"))
                            } else if (canSend) {
                                onSendDraft()
                            }
                        },
                        enabled = state.selectMode || canSend,
                        modifier = Modifier.testTag("send_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (canSend) MikasaAccent else MikasaAccent.copy(alpha = 0.42f),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = MikasaAccentFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    message: Message,
    onCopy: () -> Unit,
    onOpenImage: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val isUser = message.role == "user"
    val longPressCopy: () -> Unit = {
        if (message.text.isNotBlank()) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onCopy()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        if (isUser) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MikasaSubtle,
                modifier = Modifier
                    .padding(start = 40.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = longPressCopy,
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (!message.imageDataUrl.isNullOrBlank()) {
                        val bmp = remember(message.imageDataUrl) {
                            decodeDataUrlBitmap(message.imageDataUrl)
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenImage(message.imageDataUrl) },
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MikasaFg,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatClock(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MikasaMuted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .padding(end = 32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = {},
                        onLongClick = longPressCopy,
                    )
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Inline generated or linked media
                if (!message.mediaUrl.isNullOrBlank() && message.mediaType == MediaType.IMAGE) {
                    val mediaUrl = message.mediaUrl
                    if (mediaUrl.startsWith("data:image")) {
                        val bmp = remember(mediaUrl) { decodeDataUrlBitmap(mediaUrl) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Generated image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenImage(mediaUrl) },
                            )
                        }
                    } else {
                        AsyncImage(
                            model = mediaUrl,
                            contentDescription = "Fetched image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MikasaElevated)
                                .clickable { onOpenImage(mediaUrl) },
                        )
                    }
                } else if (!message.mediaUrl.isNullOrBlank() && message.mediaType == MediaType.VIDEO) {
                    val videoUrl = message.mediaUrl
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MikasaElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(Uri.parse(videoUrl))
                                    setOnErrorListener { _, _, _ -> true }
                                    seekTo(1)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MikasaFg,
                    )
                }
                if (!message.meta.isNullOrBlank()) {
                    Text(
                        text = message.meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MikasaMuted,
                    )
                }
            }
        }
    }
}

private fun decodeDataUrlBitmap(dataUrl: String) = runCatching {
    val base64Part = dataUrl.substringAfter("base64,", "")
    if (base64Part.isEmpty()) return@runCatching null
    val bytes = Base64.decode(base64Part, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()
