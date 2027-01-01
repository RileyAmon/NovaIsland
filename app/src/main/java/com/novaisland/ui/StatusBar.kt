package com.novaisland.ui

import android.text.format.DateFormat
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
    var time by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) { time = DateFormat.getTimeFormat(context).format(Date()); delay(1000) }
    }
    val big = s.hold || (s.expanded && s.title != null) || (s.alert != null && s.title == null && s.timer == 0)
    val fade by animateFloatAsState(if (big) 0f else 1f, spring(1f, 220f), label = "fade")
    val blur = motionBlur(big) + ((1f - fade) * 10).dp
    val soft = Modifier.alpha(fade).scale(0.9f + 0.1f * fade).blur(blur, BlurredEdgeTreatment.Unbounded)
    val size = set.icon.dp
    val adapt = set.clear && !s.locked
    val left = if (adapt && s.lightLeft) Color.Black else Color.White
    val ink = if (adapt && s.lightRight) Color.Black else Color.White

    Row(Modifier.fillMaxWidth().height(40.dp).background(if (set.clear && !s.locked) Color.Transparent else Color.Black).padding(horizontal = set.pad.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!s.locked) Text(time, Modifier.offset(set.ix.dp, set.iy.dp).then(soft), color = left,
            fontSize = set.icon.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Row(Modifier.offset((-set.ix).dp, set.iy.dp).then(soft), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                val dual = s.sim2 >= 0
                Row(Modifier.height(size * if (dual) 0.55f else 0.75f), Arrangement.spacedBy(1.5.dp), Alignment.Bottom) {
                    for (i in 1..4) Box(Modifier.width(size * 0.2f).fillMaxHeight(0.25f * i)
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
            val level = if (s.charging) Color(0xFF34C759) else if (s.battery <= 20) Color(0xFFFF453A) else ink
            when (set.battery) {
                0 -> Box(Modifier.width(size * 1.75f).height(size * 0.85f)
                    .border(1.dp, Color.Gray, RoundedCornerShape(50)).padding(2.dp)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(s.battery / 100f)
                        .clip(RoundedCornerShape(50)).background(level))
                }
                1 -> Box(Modifier.clip(RoundedCornerShape(50)).background(level).padding(horizontal = 4.dp)) {
                    Text("${s.battery}", color = if (level == Color.Black) Color.White else Color.Black, fontSize = (set.icon * 0.75f).sp, fontWeight = FontWeight.Bold)
                }
                2 -> Text("${s.battery}%", color = level, fontSize = set.icon.sp)
                else -> Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator({ s.battery / 100f }, Modifier.size(size * 1.35f), color = level,
                        strokeWidth = 2.5.dp, trackColor = ink.copy(alpha = 0.3f))
                    if (s.charging) Icon(Icons.Rounded.Bolt, null, Modifier.size(size * 0.9f), tint = ink)
                }
            }
            if (s.charging && set.battery != 3) Icon(Icons.Rounded.Bolt, null, Modifier.size(size), tint = level)
        }
    }
}
