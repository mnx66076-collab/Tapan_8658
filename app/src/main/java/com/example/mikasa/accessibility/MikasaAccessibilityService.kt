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

    fun performSafeRecents(): Boolean = runCatching {
        performGlobalAction(GLOBAL_ACTION_RECENTS)
    }.getOrDefault(false)

    fun performSafeNotifications(): Boolean = runCatching {
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    }.getOrDefault(false)

    fun performSwipeGesture(direction: String): Boolean {
        return try {
            val dm = resources.displayMetrics
            val w = dm.widthPixels.toFloat().coerceAtLeast(320f)
            val h = dm.heightPixels.toFloat().coerceAtLeast(480f)
            val (sx, sy, ex, ey) = when (direction.lowercase()) {
                "down" -> listOf(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.25f) // scroll content down
                "up" -> listOf(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.76f)   // scroll content up
                "left" -> listOf(w * 0.82f, h * 0.5f, w * 0.18f, h * 0.5f)
                "right" -> listOf(w * 0.18f, h * 0.5f, w * 0.82f, h * 0.5f)
                else -> return false
            }
            val path = android.graphics.Path().apply {
                moveTo(sx, sy)
                lineTo(ex, ey)
            }
            val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 280L)
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(stroke)
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Swipe gesture failed for $direction", e)
            false
        }
    }

    fun performScroll(direction: String): Boolean {
        val dir = direction.lowercase()
        val action = when (dir) {
            "down", "right" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "up", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> return false
        }
        val scrolledNode = runCatching {
            val root = rootInActiveWindow ?: return@runCatching false
            val ok = tryScrollRecursive(root, action, 0)
            recycleSafe(root)
            ok
        }.getOrDefault(false)
        return if (scrolledNode) true else performSwipeGesture(dir)
    }

    private fun tryScrollRecursive(node: AccessibilityNodeInfo?, action: Int, depth: Int): Boolean {
        if (node == null || depth > MAX_DEPTH) return false
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val ok = tryScrollRecursive(child, action, depth + 1)
            recycleSafe(child)
            if (ok) return true
        }
        return false
    }

    fun performTapByText(targetQuery: String): Boolean {
        val query = targetQuery.trim().lowercase()
        if (query.isEmpty()) return false
        return try {
            val root = rootInActiveWindow ?: return false
            val matched = findMatchingNode(root, query, exactOnly = true, depth = 0)
                ?: findMatchingNode(root, query, exactOnly = false, depth = 0)
            val tapped = if (matched != null) {
                var clickable: AccessibilityNodeInfo? = matched
                var hops = 0
                while (clickable != null && !clickable.isClickable && hops < 4) {
                    clickable = clickable.parent
                    hops++
                }
                val clicked = if (clickable != null && clickable.isClickable) {
                    clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    false
                }
                if (!clicked) {
                    val rect = android.graphics.Rect()
                    matched.getBoundsInScreen(rect)
                    if (!rect.isEmpty) {
                        performTapAt(rect.exactCenterX(), rect.exactCenterY())
                    } else {
                        false
                    }
                } else {
                    true
                }
            } else {
                false
            }
            recycleSafe(root)
            tapped
        } catch (e: Exception) {
            Log.w(TAG, "Tap by text failed for '$targetQuery'", e)
            false
        }
    }

    private fun findMatchingNode(
        node: AccessibilityNodeInfo?,
        query: String,
        exactOnly: Boolean,
        depth: Int,
    ): AccessibilityNodeInfo? {
        if (node == null || depth > MAX_DEPTH) return null
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val matches = if (exactOnly) {
            text == query || desc == query
        } else {
            (text.isNotEmpty() && text.contains(query)) || (desc.isNotEmpty() && desc.contains(query))
        }
        if (matches) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findMatchingNode(child, query, exactOnly, depth + 1)
            if (found != null) return found
            recycleSafe(child)
        }
        return null
    }

    fun performTapAt(x: Float, y: Float): Boolean {
        return try {
            val path = android.graphics.Path().apply { moveTo(x, y) }
            val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 60L)
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(stroke)
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Tap gesture failed at ($x,$y)", e)
            false
        }
    }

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
        private const val MAX_DEPTH = 12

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

        fun performRecents(): Boolean = instance?.performSafeRecents() ?: false

        fun performNotifications(): Boolean = instance?.performSafeNotifications() ?: false

        fun performScroll(direction: String): Boolean = instance?.performScroll(direction) ?: false

        fun performSwipe(direction: String): Boolean = instance?.performSwipeGesture(direction) ?: false

        fun performTapByText(target: String): Boolean = instance?.performTapByText(target) ?: false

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
