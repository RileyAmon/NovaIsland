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
        // Prefer an actively audible session over stale paused sessions from other apps.
        val candidate = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_BUFFERING }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
        if (candidate?.sessionToken != active?.sessionToken) {
            active?.unregisterCallback(callback)
            active = candidate
            active?.registerCallback(callback)
        }
        publish(active)
    }

    fun release() {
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
        IslandController.setMedia(title, artist, playing, art)
        val p = controller.playbackState
        IslandController.state.value = IslandController.state.value.copy(
            pos = p?.position?.coerceAtLeast(0) ?: 0, at = p?.lastPositionUpdateTime ?: 0,
            dur = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0)
    }
}
