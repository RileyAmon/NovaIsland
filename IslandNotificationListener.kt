package com.novaisland.events

import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.novaisland.model.Alert
import com.novaisland.model.IslandController

class IslandNotificationListener : NotificationListenerService() {
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { media?.refresh() }

    override fun onListenerConnected() {
        IslandController.load(this)
        val me = ComponentName(this, javaClass)
        media = MediaSessionMonitor(this, me).also { it.refresh() }
        getSystemService(MediaSessionManager::class.java).addOnActiveSessionsChangedListener(sessions, me)
    }

    override fun onListenerDisconnected() {
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessions)
        media?.release()
        media = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (IslandController.state.value.title == null) media?.refresh()
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing ||
            n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val hidden = !IslandController.settings.value.previews || n.visibility == Notification.VISIBILITY_SECRET
        val text = if (hidden) "" else n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        IslandController.show(Alert(if (hidden) "New notification" else title, text, n.contentIntent,
            if (hidden) null else n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true },
            appIcon(sbn.packageName), n.color,
            if (hidden) emptyList() else n.actions?.filter { it.remoteInputs == null }?.take(3).orEmpty()))
    }

    private fun appIcon(pkg: String) = runCatching {
        val d = packageManager.getApplicationIcon(pkg)
        android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).also {
            d.setBounds(0, 0, 96, 96)
            d.draw(android.graphics.Canvas(it))
        }
    }.getOrNull()

    companion object { var media: MediaSessionMonitor? = null }
}
