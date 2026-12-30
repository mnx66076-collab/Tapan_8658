package com.example.mikasa.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import com.example.mikasa.data.ScreenNode
import com.example.mikasa.data.SelectedNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MikasaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            serviceInfo = serviceInfo?.apply {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_VIEW_CLICKED or
                    AccessibilityEvent.TYPE_VIEW_FOCUSED
                feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
                flags = flags or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                notificationTimeout = 120L
            }
            instance = this
            _isConnected.value = true
            captureCurrentNodes()
            Log.i(TAG, "MikasaAccessibilityService connected")
        } catch (e: Exception) {
            Log.w(TAG, "Failed configuring AccessibilityService", e)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()
        // Throttle snapshot refresh to stay lightweight and avoid battery drain
        if (now - lastCaptureMs < 350L) return
        lastCaptureMs = now
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            _lastPackageName.value = pkg
        }
        captureCurrentNodes()
    }

    override fun onInterrupt() {
        // No continuous audio/feedback streams to tear down
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
    }

    fun captureCurrentNodes(): List<ScreenNode> {
        val collected = mutableListOf<ScreenNode>()
        try {
            val root = rootInActiveWindow ?: return emptyList()
            traverseNode(root, collected, depth = 0)
            recycleSafe(root)
        } catch (e: SecurityException) {
            Log.w(TAG, "Window access denied transiently", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Window recycled during traversal", e)
        } catch (e: Exception) {
            Log.w(TAG, "Node traversal failed", e)
        }
        _screenNodes.value = collected
        return collected
    }

    private fun traverseNode(node: AccessibilityNodeInfo?, out: MutableList<ScreenNode>, depth: Int) {
        if (node == null || out.size >= MAX_NODES || depth > MAX_DEPTH) return
        try {
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val label = when {
                desc.isNotBlank() -> desc
                text.isNotBlank() -> text
                else -> ""
            }.replace(Regex("\\s+"), " ").take(72)

            if (label.isNotBlank() && (node.isClickable || node.isFocusable || node.isEditable || node.isCheckable)) {
                val viewId = node.viewIdResourceName?.substringAfterLast("/")?.takeIf { it.isNotBlank() }
                val nodeId = viewId ?: "node_${out.size + 1}"
                if (out.none { it.id == nodeId && it.label == label }) {
                    out.add(
                        ScreenNode(
                            id = nodeId,
                            label = label,
                            source = "accessibility",
                            isClickable = node.isClickable,
                        )
                    )
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (out.size >= MAX_NODES) break
                val child = node.getChild(i) ?: continue
                traverseNode(child, out, depth + 1)
                recycleSafe(child)
            }
        } catch (_: Exception) {
            // Skip unstable nodes cleanly
        }
    }

    fun performSafeGlobalBack(): Boolean = runCatching {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }.getOrDefault(false)

    fun performSafeHome(): Boolean = runCatching {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun recycleSafe(node: AccessibilityNodeInfo?) {
        if (node == null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    companion object {
        private const val TAG = "MikasaA11y"
        private const val MAX_NODES = 40
        private const val MAX_DEPTH = 10

        @Volatile
        private var instance: MikasaAccessibilityService? = null

        @Volatile
        private var lastCaptureMs: Long = 0L

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _screenNodes = MutableStateFlow<List<ScreenNode>>(emptyList())
        val screenNodes: StateFlow<List<ScreenNode>> = _screenNodes.asStateFlow()

        private val _lastPackageName = MutableStateFlow("")
        val lastPackageName: StateFlow<String> = _lastPackageName.asStateFlow()

        fun refreshSnapshotNow(): List<ScreenNode> {
            return instance?.captureCurrentNodes() ?: emptyList()
        }

        fun performBack(): Boolean = instance?.performSafeGlobalBack() ?: false

        fun performHome(): Boolean = instance?.performSafeHome() ?: false

        fun isServiceEnabled(context: Context): Boolean {
            return try {
                val expected = ComponentName(context, MikasaAccessibilityService::class.java)
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                val enabledList = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                if (enabledList?.any {
                        val svc = it.resolveInfo?.serviceInfo
                        svc != null && svc.packageName == expected.packageName && svc.name == expected.className
                    } == true
                ) {
                    return true
                }

                val enabledSetting = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false

                val splitter = TextUtils.SimpleStringSplitter(':')
                splitter.setString(enabledSetting)
                while (splitter.hasNext()) {
                    val component = ComponentName.unflattenFromString(splitter.next())
                    if (component != null && component == expected) {
                        return true
                    }
                }
                false
            } catch (e: Exception) {
                Log.w(TAG, "Unable to query accessibility service status", e)
                false
            }
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed opening Accessibility Settings", e)
                openAppDetailsSettings(context)
            }
        }

        /**
         * Android 13+ blocks sideloaded APKs from toggling Accessibility until the user taps
         * App Info -> overflow menu (3 dots) -> "Allow restricted settings".
         */
        fun openAppDetailsSettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed opening App Details Settings", e)
                false
            }
        }

        fun buildScreenContext(
            inAppNodes: List<ScreenNode>,
            selected: SelectedNode?,
        ): String {
            val a11yNodes = _screenNodes.value
            val merged = (a11yNodes + inAppNodes).distinctBy { "${it.source}:${it.id}" }.take(40)
            val lines = merged.mapIndexed { idx, node ->
                "${idx + 1}. [${node.source}] ${node.id}: ${node.label}"
            }
            val picked = if (selected != null) {
                "Selected control: ${selected.id} — ${selected.label} (${selected.source})"
            } else {
                "No control selected."
            }
            val pkg = _lastPackageName.value.takeIf { it.isNotBlank() }?.let { "Last active app: $it" }
            return buildList {
                add(picked)
                if (pkg != null) add(pkg)
                add(if (lines.isNotEmpty()) "Visible controls:" else "No tagged controls.")
                addAll(lines)
            }.joinToString("\n")
        }
    }
}
