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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.TransformOrigin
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
    val busy = s.title != null || s.timer > 0
    val note = s.alert != null && busy
    val split = set.bubble && busy && !s.expanded && !(s.hold && !s.solo) &&
        (note || (s.timer > 0 && s.title != null))
    val opened = s.hold || s.front || s.expanded || (s.alert != null && !busy)
    var last by remember { mutableStateOf(s.alert) }
    if (s.alert != null) last = s.alert

    Box(Modifier.then(if (opened) Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures { IslandController.collapse() } } else Modifier), Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (!set.hideIdle || busy || s.alert != null) Row {
                if (split) Spacer(Modifier.width(42.dp)) // keeps the pill centred on the camera
                Pill()
                if (split) Droplet(set.y) {
                    if (note && !s.front) s.alert?.let { AppIcon(it) } else Art(26)
                }
            }
            AnimatedVisibility(s.hold && s.solo,
                enter = scaleIn(spring(0.7f, 350f), transformOrigin = TransformOrigin(0.9f, 0f)) + fadeIn(),
                exit = scaleOut(transformOrigin = TransformOrigin(0.9f, 0f)) + fadeOut()) {
                Column(Modifier.padding(top = 8.dp).width(set.openWidth.dp).clip(RoundedCornerShape(set.corner.dp))
                    .background(Color.Black).clickable {}.padding(top = 14.dp, start = set.inner.dp, end = set.inner.dp)) {
                    last?.let { NoteCard(it, true) }
                }
            }
        }
    }
}

/** A bubble that pulls away from the pill, joined by a neck that thins until it snaps. */
@Composable
private fun Droplet(y: Float, content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, spring(0.65f, 180f)) }
    val x = (-36 + 42 * p.value).dp
    Box(Modifier.padding(top = y.dp).size(42.dp, 36.dp).drawBehind {
        val neck = 14.dp.toPx() * (1f - p.value).coerceIn(0f, 1f)
        val from = -10.dp.toPx()
        val to = x.toPx() + 18.dp.toPx()
        val mid = (from + to) / 2
        val c = size.height / 2
        if (neck > 1f) drawPath(Path().apply {
            moveTo(from, c - 16.dp.toPx())
            quadraticTo(mid, c - neck, to, c - 16.dp.toPx())
            lineTo(to, c + 16.dp.toPx())
            quadraticTo(mid, c + neck, from, c + 16.dp.toPx())
            close()
        }, Color.Black)
    }) {
        Box(Modifier.offset(x = x).size(36.dp).clip(CircleShape).background(Color.Black).clickable {
            val s = IslandController.state.value
            if (s.alert != null && !s.front) IslandController.hold(solo = true) else IslandController.toggle()
        }, Alignment.Center) { Box(Modifier.alpha(p.value.coerceIn(0f, 1f))) { content() } }
    }
}

@Composable
private fun Bars(playing: Boolean, color: Color? = null) {
    val paint = color ?: accent()
    val s by IslandController.state.collectAsState()
    val set by IslandController.settings.collectAsState()
    val animate = playing && s.screenOn && !(s.saver && set.lowFx)
    Row(Modifier.height(18.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        if (animate) {
            val t = rememberInfiniteTransition(label = "eq")
            listOf(420, 300, 520, 360).forEach { ms ->
                val h = t.animateFloat(0.22f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "bar")
                Box(Modifier.width(3.dp).height(18.dp).graphicsLayer { scaleY = h.value }.clip(CircleShape).background(paint))
            }
        } else repeat(4) { Box(Modifier.width(3.dp).height(4.dp).clip(CircleShape).background(paint)) }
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
    val alert = s.alert.takeIf { !s.solo && (s.front || s.hold || (s.title == null && s.timer == 0)) }
    val active = alert != null || s.title != null || s.timer > 0
    val open = alert != null || (s.expanded && (s.title != null || s.timer > 0))
    val width = animateDpAsState(
        if (open) set.openWidth.dp else if (active) (set.width + 90).dp else set.width.dp,
        spring(1f - set.bounce, 320f * set.speed), label = "width")
    val radius by animateDpAsState(if (open) set.corner.dp else listOf(20, 12, 7)[set.shape].dp, spring(0.9f, 320f * set.speed), label = "radius")
    val dark = !s.lightLeft && !s.lightRight
    val time = "%d:%02d".format(s.timer / 60, s.timer % 60)
    val context = LocalContext.current
    val tint by animateColorAsState(if (s.artColor == 0) Color(0xFF333338) else Color(s.artColor), tween(500), label = "tint")
    var last by remember { mutableStateOf(alert) }
    if (alert != null) last = alert

    Column(Modifier.padding(top = set.y.dp).layout { measurable, c ->
            // Read in the layout phase, so the island is not recomposed on every frame.
            val w = width.value.roundToPx()
            val placed = measurable.measure(c.copy(minWidth = w, maxWidth = w))
            layout(placed.width, placed.height) { placed.place(0, 0) }
        }.clip(RoundedCornerShape(radius))
        .background(Color.Black)
        .border(0.7.dp, if (!dark || !active) Color.Transparent
            else if (alert != null) Color(if (alert.color != 0) alert.color or 0xFF000000.toInt() else 0xFF8E8E93.toInt()).copy(alpha = 0.6f)
            else tint.copy(alpha = 0.6f), RoundedCornerShape(radius))
        .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Transparent,
            1f to if (open && alert == null && s.timer == 0) tint else Color.Transparent))
        .combinedClickable(onLongClick = { IslandController.toggle() }) {
            val media = IslandNotificationListener.media?.open()
            if (alert != null) { launchIntent(alert.open); IslandController.release() }
            else if (s.timer > 0) context.startActivity(Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else launchIntent(media)
        }) {
        Row(Modifier.fillMaxWidth().height(set.height.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (active && !(open && alert == null && s.title != null)) {
                if (alert != null) AppIcon(alert)
                else if (s.timer > 0) Glyph(Icons.Rounded.Timer, Color(0xFFFFA726))
                else Art(22)
                Spacer(Modifier.weight(1f))
                if (s.timer > 0) Line(time, Color(0xFFFFA726)) else if (s.title != null) Bars(s.playing, tint)
            }
        }
        AnimatedVisibility(open,
            enter = expandVertically(spring(1f - set.bounce, 320f * set.speed)) + fadeIn(tween(260, 60)),
            exit = shrinkVertically(spring(0.95f, 380f * set.speed)) + fadeOut(tween(140))) {
            Column(Modifier.fillMaxWidth().padding(horizontal = set.inner.dp)) {
                val note = last
                if (alert != null || (note != null && !s.expanded && !s.solo)) note?.let { NoteCard(it, s.hold) }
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
    LaunchedEffect(s.playing, s.screenOn, s.at) {
        do { now = SystemClock.elapsedRealtime(); delay(500) } while (s.playing && s.screenOn)
    }
    val pos = (s.pos + if (s.playing) (now - s.at).coerceAtLeast(0) else 0).coerceIn(0, s.dur.coerceAtLeast(0))
    fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 10.dp)) {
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
        Column(Modifier.fillMaxWidth().clickable { launchIntent(alert.open); IslandController.release() }) {
            Line(alert.title); Line(alert.text, Color.Gray)
        }
        Row {
            alert.actions.forEach { a ->
                TextButton({ runCatching { a.actionIntent.send() }; IslandController.release() }) {
                    Line(a.title.toString(), accent())
                }
            }
            if (alert.open != null) TextButton({ launchIntent(alert.open); IslandController.release() }) { Line("Open", accent()) }
        }
        val action = alert.reply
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
private fun AppIcon(alert: Alert) {
    val icon = alert.icon
    if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(22.dp).clip(CircleShape))
    else Glyph(Icons.Rounded.NotificationsActive, accent())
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
