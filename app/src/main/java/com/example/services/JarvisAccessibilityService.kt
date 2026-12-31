package com.example.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.security.SecurityFirewall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class UiNodeSnapshot(
    val nodeId: String,
    val className: String,
    val text: String,
    val contentDesc: String,
    val resourceId: String,
    val bounds: String,
    val centerX: Int,
    val centerY: Int,
    val clickable: Boolean,
    val editable: Boolean,
    val checked: Boolean,
    val scrollable: Boolean,
    val isPassword: Boolean
)

data class ScreenSnapshot(
    val packageName: String = "",
    val className: String = "",
    val capturedAt: Long = 0L,
    val nodes: List<UiNodeSnapshot> = emptyList()
)

class JarvisAccessibilityService : AccessibilityService() {

    private var lastNodes = mutableMapOf<String, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) {
            _activePackage.value = pkg
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            captureScreenSnapshot()
        }
    }

    override fun onInterrupt() {
        // Required override; no-op.
    }

    override fun onDestroy() {
        lastNodes.clear()
        _isConnected.value = false
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    private fun getActiveRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        try {
            rootInActiveWindow?.let { roots.add(it) }
            val windowList = windows
            if (windowList != null) {
                for (w in windowList) {
                    val r = w.root
                    if (r != null && roots.none { it == r }) {
                        roots.add(r)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return roots
    }

    fun captureScreenSnapshot(maxNodes: Int = 110): ScreenSnapshot {
        lastNodes.clear()
        val roots = getActiveRoots()
        if (roots.isEmpty()) {
            return ScreenSnapshot(
                packageName = _activePackage.value,
                capturedAt = System.currentTimeMillis()
            )
        }
        val primaryRoot = roots.first()
        val pkg = primaryRoot.packageName?.toString() ?: _activePackage.value
        val cls = primaryRoot.className?.toString().orEmpty()
        val results = mutableListOf<UiNodeSnapshot>()
        val rect = Rect()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || results.size >= maxNodes || depth > 18) return
            if (!node.isVisibleToUser) return
            val isPassword = node.isPassword
            val rawText = if (isPassword) "[MASKED_PASSWORD]" else node.text?.toString().orEmpty()
            val rawDesc = if (isPassword) "" else node.contentDescription?.toString().orEmpty()
            val rawHint = if (isPassword || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) "" else node.hintText?.toString().orEmpty()
            val displayText = rawText.ifBlank { rawHint }
            val resId = node.viewIdResourceName?.substringAfterLast("/") ?: ""
            val interesting = node.isClickable || node.isLongClickable || node.isEditable ||
                node.isScrollable || node.isCheckable || displayText.isNotBlank() || rawDesc.isNotBlank()

            if (interesting) {
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty && rect.width() > 2 && rect.height() > 2) {
                    val id = "n${results.size}"
                    lastNodes[id] = node
                    results.add(
                        UiNodeSnapshot(
                            nodeId = id,
                            className = node.className?.toString()?.substringAfterLast(".") ?: "",
                            text = if (isPassword) "[MASKED_PASSWORD]" else SecurityFirewall.maskSensitiveText(displayText).take(140),
                            contentDesc = SecurityFirewall.maskSensitiveText(rawDesc).take(100),
                            resourceId = resId,
                            bounds = "[${rect.left},${rect.top},${rect.right},${rect.bottom}]",
                            centerX = rect.centerX(),
                            centerY = rect.centerY(),
                            clickable = node.isClickable || node.isCheckable || node.isLongClickable,
                            editable = node.isEditable,
                            checked = node.isChecked,
                            scrollable = node.isScrollable,
                            isPassword = isPassword
                        )
                    )
                }
            }
            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1)
                if (results.size >= maxNodes) break
            }
        }

        for (root in roots) {
            traverse(root, 0)
            if (results.size >= maxNodes) break
        }

        val snapshot = ScreenSnapshot(
            packageName = pkg,
            className = cls,
            capturedAt = System.currentTimeMillis(),
            nodes = results
        )
        _latestSnapshot.value = snapshot
        return snapshot
    }

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return false
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 6) {
            if ((current.isClickable || current.isCheckable) &&
                current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ) {
                return true
            }
            current = current.parent
            hops++
        }
        // Direct touch gesture fallback — works even on custom/unlabeled Flutter, React Native, or WebView buttons
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val dm = resources.displayMetrics
            val safeX = rect.centerX().toFloat().coerceIn(2f, (dm.widthPixels - 2).coerceAtLeast(2).toFloat())
            val safeY = rect.centerY().toFloat().coerceIn(2f, (dm.heightPixels - 2).coerceAtLeast(2).toFloat())
            return tapNodeOrCoords(null, safeX, safeY)
        }
        return false
    }

    fun clickByText(query: String): String? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        captureScreenSnapshot(maxNodes = 120)

        // Exact match first (text / contentDesc / resourceId)
        val exact = lastNodes.values.firstOrNull { n ->
            !n.isPassword && (
                n.text?.toString()?.equals(clean, ignoreCase = true) == true ||
                    n.contentDescription?.toString()?.equals(clean, ignoreCase = true) == true
                )
        }
        if (exact != null && clickNodeOrAncestor(exact)) {
            return "Clicked exact match '${exact.text ?: exact.contentDescription}'."
        }

        // Substring match fallback
        val partial = lastNodes.values.firstOrNull { n ->
            !n.isPassword && (
                n.text?.toString()?.contains(clean, ignoreCase = true) == true ||
                    n.contentDescription?.toString()?.contains(clean, ignoreCase = true) == true ||
                    n.viewIdResourceName?.contains(clean, ignoreCase = true) == true
                )
        }
        if (partial != null && clickNodeOrAncestor(partial)) {
            return "Clicked match '${partial.text ?: partial.contentDescription ?: partial.viewIdResourceName}'."
        }
        return null
    }

    fun scrollContainer(direction: String): Boolean {
        captureScreenSnapshot(maxNodes = 120)
        val dir = direction.uppercase()
        val scrollables = lastNodes.values.filter { it.isScrollable }
        val action = when (dir) {
            "UP", "BACK", "LEFT", "PREV" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        for (node in scrollables) {
            if (node.performAction(action)) return true
        }

        // Fallback smooth swipe gesture in mid-screen safe zone
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val topY = dm.heightPixels * 0.28f
        val botY = dm.heightPixels * 0.78f
        return when (dir) {
            "UP", "BACK" -> swipeGesture(cx, topY, cx, botY, 420L)
            "LEFT" -> swipeGesture(dm.widthPixels * 0.2f, dm.heightPixels * 0.5f, dm.widthPixels * 0.85f, dm.heightPixels * 0.5f, 380L)
            "RIGHT" -> swipeGesture(dm.widthPixels * 0.85f, dm.heightPixels * 0.5f, dm.widthPixels * 0.2f, dm.heightPixels * 0.5f, 380L)
            else -> swipeGesture(cx, botY, cx, topY, 420L)
        }
    }

    fun searchInActiveApp(query: String): String? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        captureScreenSnapshot(maxNodes = 120)

        var editNode = lastNodes.values.firstOrNull { n ->
            !n.isPassword && n.isEditable && (
                n.text?.toString()?.contains("search", true) == true ||
                    n.contentDescription?.toString()?.contains("search", true) == true ||
                    n.viewIdResourceName?.contains("search", true) == true
                )
        }

        if (editNode == null) {
            // Try tapping a Search icon/button first
            val searchTrigger = lastNodes.values.firstOrNull { n ->
                !n.isPassword && (
                    n.contentDescription?.toString()?.contains("search", true) == true ||
                        n.contentDescription?.toString()?.contains("খুঁজুন", true) == true ||
                        n.text?.toString()?.contains("search", true) == true ||
                        n.viewIdResourceName?.contains("search", true) == true
                    )
            }
            if (searchTrigger != null) {
                clickNodeOrAncestor(searchTrigger)
                try { Thread.sleep(450L) } catch (_: Exception) {}
                captureScreenSnapshot(maxNodes = 120)
                editNode = lastNodes.values.firstOrNull { !it.isPassword && it.isEditable }
            }
        }

        val target = editNode ?: rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return null
        if (target.isPassword) return null

        val typedOk = insertTextWithUnicodeFallback(target, clean)
        if (!typedOk) return null

        // Submit via IME Enter action (API 30+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return "Searched for '$clean' in active app."
    }

    fun tapNodeOrCoords(nodeId: String?, x: Float?, y: Float?): Boolean {
        if (!nodeId.isNullOrBlank()) {
            val target = lastNodes[nodeId]
            if (target != null) {
                if (target.isPassword) return false
                if (clickNodeOrAncestor(target)) return true
            }
        }
        if (x != null && y != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0, 80)
            return dispatchGesture(
                GestureDescription.Builder().addStroke(stroke).build(),
                null,
                null
            )
        }
        return false
    }

    fun swipeGesture(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 450L): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(100L, 1200L))
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null
        )
    }

    /** Inserts text safely, falling back to Clipboard Paste if Unicode/Bengali conjuncts don't register. */
    private fun insertTextWithUnicodeFallback(target: AccessibilityNodeInfo, text: String): Boolean {
        if (target.isPassword) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val directOk = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (directOk) {
            target.refresh()
            val afterText = target.text?.toString().orEmpty()
            if (afterText.contains(text.take(4))) return true
        }
        // Fallback: Clipboard paste (fixes dropped Bengali conjuncts / custom inputs)
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("J.A.R.V.I.S.", text))
            target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (_: Exception) {
            directOk
        }
    }

    fun typeTextIntoNode(nodeId: String?, text: String): Boolean {
        val target = when {
            !nodeId.isNullOrBlank() -> lastNodes[nodeId]
            else -> rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } ?: return false
        return insertTextWithUnicodeFallback(target, text)
    }

    fun performSystemKey(key: String): Boolean {
        return when (key.uppercase()) {
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "RECENTS" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "NOTIFICATIONS" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "QUICK_SETTINGS" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "LOCK_SCREEN" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                } else false
            }
            else -> false
        }
    }

    companion object {
        private var instanceRef: WeakReference<JarvisAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        private val _latestSnapshot = MutableStateFlow(ScreenSnapshot())
        val latestSnapshot: StateFlow<ScreenSnapshot> = _latestSnapshot.asStateFlow()

        fun instance(): JarvisAccessibilityService? = instanceRef?.get()

        @Suppress("DEPRECATION")
        fun wakeScreen(context: Context): Boolean {
            return try {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
                if (!pm.isInteractive) {
                    val wl = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "jarvis:screen_wake"
                    )
                    wl.acquire(4_000L)
                }
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
