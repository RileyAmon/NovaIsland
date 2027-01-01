package com.novaisland.ui

import android.text.format.DateFormat
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.RemoteInput
import android.os.Build
import android.os.SystemClock
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import com.novaisland.model.IslandState
import com.novaisland.MainActivity
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import com.novaisland.model.Alert
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaisland.events.IslandNotificationListener
import com.novaisland.model.IslandController
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun Island() {
    val raw by IslandController.state.collectAsState()
    val set by IslandController.settings.collectAsState()
    val s = raw.copy(title = raw.title.takeIf { set.music }, timer = if (set.timers) raw.timer else 0)
    // A second activity splits off into its own bubble.
    val busy = s.title != null || s.timer > 0
    val note = s.alert != null && s.bubbleVisible && busy && !s.hold
    val split = set.bubble && !s.expanded && !s.hold && (note || (s.timer > 0 && s.title != null))
    Row {
        if (split) Spacer(Modifier.width(42.dp)) // keeps the pill centred on the camera
        Pill()
        AnimatedVisibility(split, enter = scaleIn(spring(0.55f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.padding(start = 6.dp, top = set.y.dp).size(36.dp).clip(CircleShape)
                .background(Color.Black).clickable {
                    if (note) IslandController.hold() else IslandController.toggle()
                }, contentAlignment = Alignment.Center) {
                if (note) Glyph(Icons.Rounded.NotificationsActive, accent()) else Art(26)
            }
        }
    }
}

@Composable
private fun Bars(playing: Boolean, color: Color? = null) {
    val paint = color ?: accent()
    val t = rememberInfiniteTransition(label = "eq")
    Row(Modifier.height(18.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        listOf(420, 300, 520, 360).forEach { ms ->
            val h by t.animateFloat(4f, 18f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(3.dp).height(if (playing) h.dp else 4.dp)
                .clip(CircleShape).background(paint))
        }
    }
}

private fun launchIntent(intent: PendingIntent?) {
    if (intent == null) return
    val options = ActivityOptions.makeBasic()
    if (Build.VERSION.SDK_INT >= 34) options.setPendingIntentBackgroundActivityStartMode(
        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
    runCatching { intent.send(null, 0, null, null, null, null, options.toBundle()) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Pill() {
    val raw by IslandController.state.collectAsState()
    val set by IslandController.settings.collectAsState()
    val s = raw.copy(title = raw.title.takeIf { set.music }, timer = if (set.timers) raw.timer else 0)
    val alert = s.alert.takeIf { s.hold || (s.title == null && s.timer == 0) || !s.bubbleVisible }
    val active = alert != null || s.title != null || s.timer > 0
    val open = alert != null || (s.expanded && (s.title != null || s.timer > 0))
    val width by animateDpAsState(
        if (open) set.expandedWidth.dp else if (active) (set.width + 90).dp else set.width.dp,
        spring(1f - set.bounce, 320f * set.speed), label = "width")
    val radius by animateDpAsState(if (open) set.cornerRadius.dp else listOf(20, 12, 7)[set.shape].dp, spring(0.9f, 320f * set.speed), label = "radius")
    if (set.hideIdle && !active) return
    val blur = motionBlur(open)
    val time = "%d:%02d".format(s.timer / 60, s.timer % 60)
    val context = LocalContext.current
    val tint by animateColorAsState(
        targetValue = remember(s.art, s.alert?.accentColor) {
            val appColor = s.alert?.accentColor
            if (appColor != null) Color(appColor) else {
                val pixel = s.art?.let {
                    runCatching { Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0) }.getOrNull()
                }
                if (pixel == null) Color(0xFF333338) else {
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    Color.hsv(hsv[0], (hsv[1] * 1.2f).coerceAtMost(1f), hsv[2].coerceIn(0.45f, 0.75f))
                }
            }
        },
        animationSpec = tween(420),
        label = "tint"
    )
    var last by remember { mutableStateOf(alert) }
    if (alert != null) last = alert

    Column(Modifier.padding(top = set.y.dp).width(width).clip(RoundedCornerShape(radius))
        .background(Color.Black)
        .border(0.55.dp, Color.White.copy(alpha = if (open) 0.14f else 0.08f), RoundedCornerShape(radius))
        .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Transparent,
            1f to if (open && alert == null && s.timer == 0) tint else Color.Transparent))
        .combinedClickable(onLongClick = { IslandController.toggle() }) {
            val media = IslandNotificationListener.media?.open()
            if (alert != null) { launchIntent(alert.open); IslandController.release() }
            else if (s.timer > 0) context.startActivity(Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else launchIntent(media)
        }) {
        Row(Modifier.fillMaxWidth().height(set.capsuleHeight.dp).blur(blur, BlurredEdgeTreatment.Unbounded).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (active && !open) {
                if (alert != null) Glyph(Icons.Rounded.NotificationsActive, accent())
                else if (s.timer > 0) Glyph(Icons.Rounded.Timer, Color(0xFFFFA726))
                else Art(22)
                Spacer(Modifier.weight(1f))
                if (s.timer > 0) Line(time, Color(0xFFFFA726)) else if (s.title != null) Bars(s.playing)
            }
        }
        AnimatedVisibility(open,
            enter = expandVertically(spring(1f - set.bounce, 320f * set.speed)) + fadeIn(tween(260, 60)),
            exit = shrinkVertically(spring(0.95f, 380f * set.speed)) + fadeOut(tween(140))) {
            Column(Modifier.fillMaxWidth().blur(blur, BlurredEdgeTreatment.Unbounded)) {
                val note = last
                if (alert != null || (s.title == null && note != null)) note?.let { NoteCard(it, s.hold) }
                else if (s.title == null) TextButton({ IslandController.timer(0); IslandController.collapse() },
                    Modifier.align(Alignment.CenterHorizontally)) { Text("Stop timer") }
                else Player(s, tint)
            }
        }
    }
}

@Composable
private fun Player(s: IslandState, tint: Color) {
    val media = IslandNotificationListener.media
    val context = LocalContext.current
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { now = SystemClock.elapsedRealtime(); delay(500) } }
    val pos = (s.pos + if (s.playing) (now - s.at).coerceAtLeast(0) else 0).coerceIn(0, s.dur.coerceAtLeast(0))
    fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    Column(Modifier.padding(horizontal = IslandController.settings.collectAsState().value.innerPad.dp).padding(bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(64)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(s.title ?: "", color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = Color.Gray, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Bars(s.playing, tint)
        }
        if (s.dur > 0) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Line(clock(pos), Color.LightGray)
            Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(20.dp).pointerInput(s.dur) {
                detectTapGestures { media?.seek(s.dur * it.x.toLong() / size.width) }
            }, contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                Box(Modifier.fillMaxWidth(pos.toFloat() / s.dur).height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
            }
            Line("-" + clock(s.dur - pos), Color.LightGray)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Spacer(Modifier.size(40.dp))
            Control(Icons.Rounded.FastRewind, 42) { media?.previous() }
            Control(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 52) { media?.playPause() }
            Control(Icons.Rounded.FastForward, 42) { media?.next() }
            Control(Icons.Rounded.SpeakerGroup, 26) {
                runCatching { context.startActivity(Intent("android.settings.panel.action.VOLUME")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}

@Composable
private fun Control(icon: androidx.compose.ui.graphics.vector.ImageVector, size: Int, click: () -> Unit) {
    IconButton(click, Modifier.size((size + 12).dp)) { Icon(icon, null, Modifier.size(size.dp), tint = Color.White) }
}

@Composable
private fun NoteCard(alert: Alert, replying: Boolean) {
    val context = LocalContext.current
    var text by remember(alert) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().clickable { launchIntent(alert.open); IslandController.release() },
            verticalAlignment = Alignment.CenterVertically) {
            alert.appIcon?.let { Image(it.asImageBitmap(), null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))) }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Line(alert.title)
                if (alert.text.isNotBlank()) Line(alert.text, Color.Gray)
            }
        }
        if (alert.open != null) TextButton(onClick = {
            launchIntent(alert.open)
            IslandController.release()
        }) { Text("Open") }
        val action = alert.reply
        val extraActions = alert.actions.filter { it !== action && !it.title.isNullOrBlank() }
        if (extraActions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            extraActions.take(3).forEach { item ->
                TextButton(onClick = {
                    runCatching { item.actionIntent.send(context, 0, null) }
                    IslandController.release()
                }) { Text(item.title.toString(), maxLines = 1) }
            }
        }
        if (action != null && !replying) TextButton({ IslandController.hold() }) { Text("Reply") }
        if (action != null && replying) Row(verticalAlignment = Alignment.CenterVertically) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { delay(200); focus.requestFocus() }
            BasicTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus)
                .clip(CircleShape).background(Color(0xFF222226)).padding(12.dp),
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp), cursorBrush = SolidColor(Color.White))
            IconButton({
                val inputs = action.remoteInputs
                if (text.isNotBlank() && inputs != null) {
                    val results = Bundle()
                    inputs.forEach { results.putCharSequence(it.resultKey, text) }
                    val fill = Intent()
                    RemoteInput.addResultsToIntent(inputs, fill, results)
                    if (runCatching { action.actionIntent.send(context, 0, fill) }.isSuccess) IslandController.release()
                }
            }) { Glyph(Icons.Rounded.Send, accent()) }
        }
        if (replying) TextButton({ IslandController.release() }) { Text("Close") }
    }
}
@Composable
private fun Art(size: Int) {
    val art = IslandController.state.collectAsState().value.art
    if (art != null) Image(art.asImageBitmap(), null, Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)))
    else Glyph(Icons.Rounded.MusicNote)
}

@Composable
private fun Glyph(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color = Color.White) =
    Icon(icon, null, Modifier.size(20.dp), tint = tint)

@Composable
private fun Line(text: String, color: Color = Color.White) =
    Text(text, color = color, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun accent() = listOf(Color(0xFF64B5FF), Color(0xFF4ADE80), Color(0xFFC084FC), Color(0xFFFF7AA2))[IslandController.settings.collectAsState().value.accent]
