package com.novaisland.events

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import com.novaisland.model.IslandController

/**
 * Reads active media sessions through the notification-listener access already
 * granted to the user. No audio is captured; only session metadata and controls
 * exposed by the media app are used.
 */
class MediaSessionMonitor(
    private val context: Context,
    private val listenerComponent: ComponentName
) {
    private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private var active: MediaController? = null
    private val watched = mutableMapOf<android.media.session.MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var artKey = ""
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publish(active)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish(active)
        }

        override fun onSessionDestroyed() {
            active?.unregisterCallback(this)
            active = null
            IslandController.clearMedia()
        }
    }

    fun refresh() {
        val sessions = runCatching { manager.getActiveSessions(listenerComponent) }.getOrNull().orEmpty()
        // Watch every session, so one that starts playing later still wakes the island.
        sessions.filter { it.sessionToken !in watched }.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (state?.state == PlaybackState.STATE_PLAYING && c.sessionToken != active?.sessionToken) refresh()
                }
            }
            c.registerCallback(cb)
            watched[c.sessionToken] = c to cb
        }
        val candidate = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { controller ->
            val s = controller.playbackState?.state
            s == PlaybackState.STATE_PLAYING ||
                s == PlaybackState.STATE_BUFFERING ||
                s == PlaybackState.STATE_PAUSED
        }
        if (candidate?.sessionToken != active?.sessionToken) {
            active?.unregisterCallback(callback)
            active = candidate
            active?.registerCallback(callback)
        }
        publish(active)
    }

    fun release() {
        watched.values.forEach { (c, cb) -> c.unregisterCallback(cb) }
        watched.clear()
        artKey = ""
        active?.unregisterCallback(callback)
        active = null
        IslandController.clearMedia()
    }

    fun playPause() {
        val controller = active ?: return
        val state = controller.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
        else controller.transportControls.play()
    }

    fun open() = active?.sessionActivity
    fun seek(ms: Long) { active?.transportControls?.seekTo(ms) }
    fun next() { active?.transportControls?.skipToNext() }
    fun previous() { active?.transportControls?.skipToPrevious() }

    private fun publish(controller: MediaController?) {
        if (controller == null) {
            IslandController.clearMedia()
            return
        }
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Media"
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: "Unknown artist"
        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val key = "$title|$artist|${art != null}"
        val cached = IslandController.state.value.art
        IslandController.setMedia(title, artist, playing, if (key == artKey) cached else null)
        if (key != artKey && art != null) {
            artKey = key
            // Shrink the cover and pick its colour once per song, off the main thread.
            worker.execute {
                runCatching {
                    val soft = art.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    val small = android.graphics.Bitmap.createScaledBitmap(soft, 192, 192, true)
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(
                        android.graphics.Bitmap.createScaledBitmap(small, 1, 1, true).getPixel(0, 0), hsv)
                    hsv[1] = (hsv[1] * 1.2f).coerceAtMost(1f)
                    hsv[2] = hsv[2].coerceIn(0.45f, 0.75f)
                    val color = android.graphics.Color.HSVToColor(hsv)
                    context.mainExecutor.execute {
                        if (artKey == key) IslandController.state.value =
                            IslandController.state.value.copy(art = small, artColor = color)
                    }
                }.onFailure { artKey = "" }
            }
        }
        val p = controller.playbackState
        IslandController.state.value = IslandController.state.value.copy(
            pos = p?.position?.coerceAtLeast(0) ?: 0, at = p?.lastPositionUpdateTime ?: 0,
            dur = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0)
    }
}
