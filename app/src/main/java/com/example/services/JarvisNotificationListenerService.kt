package com.example.services

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.security.SecurityFirewall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class NotificationDigestItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val supportsReply: Boolean,
    val isSuspicious: Boolean,
    val riskReasons: List<String>
)

class JarvisNotificationListenerService : NotificationListenerService() {

    private val replyActions = mutableMapOf<String, Pair<Notification.Action, RemoteInput>>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        refreshNotifications()
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshNotifications()
    }

    fun refreshNotifications() {
        val current = try {
            activeNotifications ?: emptyArray()
        } catch (_: Exception) {
            emptyArray()
        }
        replyActions.clear()
        val pm = packageManager
        val list = current
            .filter { it.packageName != packageName && !it.isOngoing }
            .sortedByDescending { it.postTime }
            .take(25)
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
                val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val scan = SecurityFirewall.scanExternalText("$title $text")
                val maskedText = SecurityFirewall.maskSensitiveText(text)
                val appLabel = try {
                    val info = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    sbn.packageName.substringAfterLast(".")
                }

                var supportsReply = false
                sbn.notification.actions?.forEach { action ->
                    val ri = action.remoteInputs?.firstOrNull { it.allowFreeFormInput }
                    if (ri != null && action.actionIntent != null) {
                        replyActions[sbn.key] = action to ri
                        supportsReply = true
                    }
                }

                NotificationDigestItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appLabel = appLabel,
                    title = SecurityFirewall.maskSensitiveText(title),
                    text = maskedText,
                    timestamp = sbn.postTime,
                    supportsReply = supportsReply,
                    isSuspicious = scan.isSuspicious,
                    riskReasons = scan.reasons
                )
            }
        _notifications.value = list
    }

    fun replyToNotification(notificationKey: String, message: String): Boolean {
        val pair = replyActions[notificationKey] ?: return false
        val (action, remoteInput) = pair
        return try {
            val intent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(remoteInput.resultKey, message)
            }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, bundle)
            action.actionIntent.send(this, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun dismissByKey(notificationKey: String): Boolean {
        return try {
            cancelNotification(notificationKey)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private var instanceRef: WeakReference<JarvisNotificationListenerService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _notifications = MutableStateFlow<List<NotificationDigestItem>>(emptyList())
        val notifications: StateFlow<List<NotificationDigestItem>> = _notifications.asStateFlow()

        fun instance(): JarvisNotificationListenerService? = instanceRef?.get()
    }
}
