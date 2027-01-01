package com.novaisland.events

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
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
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing ||
            n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val hidden = !IslandController.settings.value.previews || n.visibility == Notification.VISIBILITY_SECRET
        val text = if (hidden) "" else n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val actions = if (hidden) emptyList() else n.actions?.toList().orEmpty()
        val reply = actions.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val icon = runCatching { drawableToBitmap(packageManager.getApplicationIcon(sbn.packageName)) }.getOrNull()
        IslandController.show(Alert(
            if (hidden) "New notification" else title,
            text,
            n.contentIntent,
            reply,
            actions,
            sbn.packageName,
            icon,
            n.color.takeIf { it != 0 }
        ))
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth.coerceAtLeast(1).coerceAtMost(192)
        val height = drawable.intrinsicHeight.coerceAtLeast(1).coerceAtMost(192)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }

    companion object { var media: MediaSessionMonitor? = null }
}
