package com.novaisland.ui

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.novaisland.model.IslandController
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun motionBlur(key: Any): Dp {
    val blur = remember { Animatable(0f) }
    LaunchedEffect(key) { blur.animateTo(IslandController.settings.value.blur, tween(90)); blur.animateTo(0f, tween(300)) }
    return blur.value.dp
}

@Composable
fun StatusBar() {
    val s by IslandController.state.collectAsState()
    val set by IslandController.settings.collectAsState()
    val context = LocalContext.current
    val time = remember(s.minute, s.screenOn) { DateFormat.getTimeFormat(context).format(Date()) }

    // Each group gets out of the way only when the capsule reaches into its space.
    val busy = (set.music && s.title != null) || (set.timers && s.timer > 0)
    val open = s.hold || s.front || (s.expanded && busy) || (s.alert != null && !busy)
    val capsule = if (open) set.openWidth else if (busy) set.width + 90 else set.width
    val bubble = if (set.bubble && busy && !open &&
        (s.alert != null || (s.timer > 0 && s.title != null))) 42f else 0f
    val free = (LocalConfiguration.current.screenWidthDp - capsule) / 2
    val clockFits = free + set.x >= set.pad + set.icon * 2.8f
    val rightFree = free - bubble - set.x
    val allFits = rightFree >= set.pad + set.icon * 5.8f
    val batteryFits = rightFree >= set.pad + set.icon * 2.2f

    @Composable
    fun soft(show: Boolean, direction: Int): Modifier {
        val a = animateFloatAsState(if (show) 1f else 0f, spring(1f, 260f), label = "fade")
        val strength = if (s.saver && set.lowFx) 0f else set.blur
        return Modifier.graphicsLayer {
            val v = a.value.coerceIn(0f, 1f)
            alpha = v
            translationX = direction * (1f - v) * 14.dp.toPx()
            val r = (1f - v) * strength * density
            renderEffect = if (Build.VERSION.SDK_INT >= 31 && r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
        }.padding(3.dp)
    }
    val size = set.icon.dp
    val adapt = set.clear && !s.locked
    val left = if (adapt && s.lightLeft) Color.Black else Color.White
    val ink = if (adapt && s.lightRight) Color.Black else Color.White

    Row(Modifier.fillMaxWidth().height(40.dp).background(if (set.clear && !s.locked) Color.Transparent else Color.Black).padding(horizontal = set.pad.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!s.locked) Text(time, Modifier.offset(set.ix.dp, set.iy.dp).then(soft(clockFits, -1)), color = left,
            fontSize = set.icon.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Row(Modifier.offset((-set.ix).dp, set.iy.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Row(soft(allFits, 1), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                val dual = s.sim2 >= 0
                Row(Modifier.height(size * if (dual) 0.55f else 0.75f), Arrangement.spacedBy(1.5.dp), Alignment.Bottom) {
                    for (i in 1..4) Box(Modifier.width(size * 0.23f).fillMaxHeight(0.25f * i)
                        .clip(RoundedCornerShape(50)).background(if (i <= s.signal) ink else ink.copy(alpha = 0.3f)))
                }
                if (dual) Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                    for (i in 1..4) Box(Modifier.size(size * 0.2f).clip(RoundedCornerShape(50))
                        .background(if (i <= s.sim2) ink else ink.copy(alpha = 0.3f)))
                }
            }
            if (s.wifi) Icon(Icons.Rounded.Wifi, null, Modifier.size(size * 1.15f), tint = ink)
            else if (s.net.isNotEmpty()) Text(s.net, color = ink,
                fontSize = (set.icon * 0.8f).sp, fontWeight = FontWeight.Bold)
            }
            Row(soft(batteryFits, 1), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            val level = if (s.saver) Color(0xFFFFCC00) else if (s.charging) Color(0xFF34C759) else if (s.battery <= 20) Color(0xFFFF453A) else ink
            val small = (set.icon * 0.72f).sp
            when (set.battery) {
                0, 1 -> Box(Modifier.width(size * 2.1f).height(size).clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.3f)), Alignment.CenterStart) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(s.battery / 100f).background(level))
                    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                        val on = if (level == Color.Black) Color.White else Color.Black
                        Text("${s.battery}", color = on, fontSize = small, lineHeight = small, fontWeight = FontWeight.Bold)
                        if (set.battery == 1 && s.charging) Icon(Icons.Rounded.Bolt, null, Modifier.size(size * 0.7f), tint = on)
                    }
                }
                2 -> Text("${s.battery}%", color = level, fontSize = set.icon.sp)
                else -> Box(Modifier.size(size * 1.6f), Alignment.Center) {
                    CircularProgressIndicator({ s.battery / 100f }, Modifier.fillMaxSize(), color = level,
                        strokeWidth = 2.dp, trackColor = ink.copy(alpha = 0.3f))
                    Text("${s.battery}", color = ink, fontSize = (set.icon * 0.55f).sp,
                        lineHeight = (set.icon * 0.55f).sp, fontWeight = FontWeight.Bold)
                }
            }
            }
        }
    }
}
