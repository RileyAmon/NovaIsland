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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.novaisland.model.IslandController
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun motionBlur(key: Any): Dp {
    val blur = remember { Animatable(0f) }
    LaunchedEffect(key) {
        blur.snapTo(0f)
        blur.animateTo(IslandController.settings.value.blur.coerceIn(0f, 14f), tween(75, easing=FastOutSlowInEasing))
        blur.animateTo(0f, tween(210, easing=FastOutSlowInEasing))
    }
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

    val islandOccupiesSpace = s.hold || s.expanded || s.alert != null
    val targetVisibility = if (islandOccupiesSpace) 0f else 1f
    val fade by animateFloatAsState(targetVisibility, spring(dampingRatio=0.88f, stiffness=420f), label="statusIconFade")
    val blur = motionBlur(islandOccupiesSpace) + ((1f-fade)*8f).dp
    val soft = Modifier.graphicsLayer { alpha=fade; scaleX=0.97f+0.03f*fade; scaleY=0.97f+0.03f*fade }
        .blur(blur, BlurredEdgeTreatment.Unbounded)
    val size = set.icon.dp
    val adapt = set.clear && !s.locked
    val left = if (adapt && s.lightLeft) Color.Black else Color.White
    val ink = if (adapt && s.lightRight) Color.Black else Color.White
    val batteryColor = when {
        s.batterySaver -> Color(0xFFFFCC33)
        s.charging -> Color(0xFF34C759)
        s.battery <= 20 -> Color(0xFFFF453A)
        else -> ink
    }

    Row(Modifier.fillMaxWidth().height(40.dp)
        .background(if (set.clear && !s.locked) Color.Transparent else Color.Black)
        .padding(horizontal=set.pad.dp), verticalAlignment=Alignment.CenterVertically) {
        if (!s.locked) Text(time, Modifier.offset(set.ix.dp,set.iy.dp).then(soft),
            color=left, fontSize=set.icon.sp, fontWeight=FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Row(Modifier.offset((-set.ix).dp,set.iy.dp).then(soft),
            horizontalArrangement=Arrangement.spacedBy(5.dp), verticalAlignment=Alignment.CenterVertically) {
            Column(verticalArrangement=Arrangement.spacedBy(1.5.dp)) {
                val dual=s.sim2>=0
                Row(Modifier.height(size*if(dual) 0.55f else 0.75f),
                    horizontalArrangement=Arrangement.spacedBy(1.5.dp), verticalAlignment=Alignment.Bottom) {
                    for(i in 1..4) Box(Modifier.width(size*0.2f).fillMaxHeight(0.25f*i)
                        .clip(RoundedCornerShape(50)).background(if(i<=s.signal) ink else ink.copy(alpha=0.28f)))
                }
                if(dual) Row(horizontalArrangement=Arrangement.spacedBy(1.5.dp)) {
                    for(i in 1..4) Box(Modifier.size(size*0.2f).clip(RoundedCornerShape(50))
                        .background(if(i<=s.sim2) ink else ink.copy(alpha=0.28f)))
                }
            }
            if(s.wifi) Icon(Icons.Rounded.Wifi,null,Modifier.size(size*1.15f),tint=ink)
            else if(s.net.isNotEmpty()) Text(s.net,color=ink,fontSize=(set.icon*0.8f).sp,fontWeight=FontWeight.Bold)

            when(set.battery) {
                // iOS: battery fill only; charging is communicated by green.
                0 -> Box(Modifier.width(size*1.75f).height(size*0.85f)
                    .border(1.dp,ink.copy(alpha=0.8f),RoundedCornerShape(50)).padding(2.dp)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(s.battery/100f)
                        .clip(RoundedCornerShape(50)).background(batteryColor))
                }
                // iOS %: percentage overlays a progress fill; bolt sits inside the capsule.
                1 -> Box(Modifier.width(size*2.35f).height(size*1.05f)
                    .clip(RoundedCornerShape(50)).background(ink.copy(alpha=0.16f)),
                    contentAlignment=Alignment.Center) {
                    Box(Modifier.fillMaxWidth(s.battery/100f).fillMaxHeight()
                        .align(Alignment.CenterStart).clip(RoundedCornerShape(50))
                        .background(batteryColor.copy(alpha=0.9f)))
                    Row(verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.Center) {
                        Text("${s.battery}%",color=if(s.batterySaver || s.charging || s.battery<=20) Color.Black else ink,
                            fontSize=(set.icon*0.72f).sp,fontWeight=FontWeight.ExtraBold)
                        if(s.charging) Icon(Icons.Rounded.Bolt,null,Modifier.size(size*0.68f),tint=Color.Black)
                    }
                }
                // Text-only: no bolt; charging percentage becomes green.
                2 -> Text("${s.battery}%",color=if(s.batterySaver) batteryColor else if(s.charging) Color(0xFF34C759) else batteryColor,
                    fontSize=set.icon.sp,fontWeight=FontWeight.SemiBold)
                // Ring: numeric percentage is always centred inside the ring.
                else -> Box(contentAlignment=Alignment.Center) {
                    CircularProgressIndicator(progress={s.battery/100f},modifier=Modifier.size(size*1.55f),
                        color=batteryColor,strokeWidth=2.5.dp,trackColor=ink.copy(alpha=0.25f))
                    Text("${s.battery}",color=batteryColor,fontSize=(set.icon*0.52f).sp,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}
