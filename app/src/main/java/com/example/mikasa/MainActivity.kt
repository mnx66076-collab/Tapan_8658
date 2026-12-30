package com.example.mikasa

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mikasa.data.AppView
import com.example.mikasa.ui.MikasaViewModel
import com.example.mikasa.ui.screens.CallScreen
import com.example.mikasa.ui.screens.ChatScreen
import com.example.mikasa.ui.screens.SettingsScreen
import com.example.mikasa.ui.theme.MikasaBg
import com.example.mikasa.ui.theme.MikasaTheme
import com.example.mikasa.util.ImageUtils

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            MikasaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MikasaBg,
                ) {
                    val vm: MikasaViewModel = viewModel()
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    val lifecycleOwner = LocalLifecycleOwner.current

                    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
                    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

                    // Refresh runtime & Accessibility Service permissions whenever user returns to app
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                vm.refreshPermissions()
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    val micPermissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        vm.onPermissionResult("microphone", granted)
                        if (granted) {
                            pendingMicAction?.invoke()
                        }
                        pendingMicAction = null
                    }

                    val cameraCaptureLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.TakePicture()
                    ) { success ->
                        val uri = pendingCameraUri
                        pendingCameraUri = null
                        if (success && uri != null) {
                            vm.attachImageUri(uri)
                        }
                    }

                    val cameraPermissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        vm.onPermissionResult("camera", granted)
                        if (granted) {
                            val outUri = ImageUtils.createCameraOutputUri(this)
                            pendingCameraUri = outUri
                            cameraCaptureLauncher.launch(outUri)
                        }
                    }

                    val photoPickerLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.PickVisualMedia()
                    ) { uri ->
                        if (uri != null) {
                            vm.attachImageUri(uri)
                        }
                    }

                    val notifPermissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        vm.onPermissionResult("notifications", granted)
                    }

                    fun ensureMicThen(action: () -> Unit) {
                        val granted = ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            action()
                        } else {
                            pendingMicAction = action
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }

                    fun launchCamera() {
                        val granted = ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            val outUri = ImageUtils.createCameraOutputUri(this)
                            pendingCameraUri = outUri
                            cameraCaptureLauncher.launch(outUri)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }

                    when (state.view) {
                        AppView.SETTINGS -> SettingsScreen(
                            state = state,
                            onBack = { vm.setView(AppView.CHAT) },
                            onUpdateSettings = vm::updateSettings,
                            onToggleSkydive = vm::toggleSkydiveEnabled,
                            onTestModel = vm::testModelConnection,
                            onTestSkydive = vm::refreshSkydive,
                            onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onRequestCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.onPermissionResult("notifications", true)
                                }
                            },
                            onOpenOverlaySettings = vm::openOverlayPermissionSettings,
                            onShowAccessibilityDisclosure = vm::showAccessibilityDisclosure,
                            onOpenAccessibilitySettings = vm::openAccessibilitySettings,
                            onOpenAppInfoForRestricted = vm::openAppInfoForRestrictedSettings,
                            onCopyLogs = vm::copyLogsToClipboard,
                            onClearLogs = vm::clearLogs,
                            onResetAll = vm::resetAllData,
                        )

                        AppView.CALL -> CallScreen(
                            state = state,
                            onToggleMute = vm::toggleCallMute,
                            onEndCall = vm::endLiveCall,
                        )

                        AppView.CHAT -> ChatScreen(
                            state = state,
                            onMicClick = { ensureMicThen { vm.toggleChatMic() } },
                            onCameraClick = { launchCamera() },
                            onPhotoPickerClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onGenerateMedia = vm::generateMedia,
                            onCopyMessage = vm::copyMessageText,
                            onSelectMode = vm::setMode,
                            onOpenSettings = { vm.setView(AppView.SETTINGS) },
                            onStartCall = { ensureMicThen { vm.startLiveCall() } },
                            onDraftChange = vm::setDraft,
                            onSendDraft = vm::submitDraft,
                            onSendPrompt = vm::submitPrompt,
                            onDismissNotice = { vm.setNotice(null) },
                            onRemoveAttachment = vm::clearAttachment,
                            onToggleMap = vm::toggleShowMap,
                            onToggleSelectMode = vm::toggleSelectMode,
                            onPickNode = vm::selectNode,
                        )
                    }
                }
            }
        }
    }
}
