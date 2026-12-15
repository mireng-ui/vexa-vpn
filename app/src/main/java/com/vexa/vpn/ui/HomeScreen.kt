package com.vexa.vpn.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexa.vpn.ConnState
import com.vexa.vpn.MainViewModel
import com.vexa.vpn.Proto
import com.vexa.vpn.Server
import com.vexa.vpn.Traffic
import com.vexa.vpn.formatBytes
import com.vexa.vpn.formatDuration
import com.vexa.vpn.formatSpeed

@Composable
fun HomeScreen(vm: MainViewModel) {
    val servers by vm.servers.collectAsState()
    val selected by vm.selectedId.collectAsState()
    val state by vm.state.collectAsState()
    val elapsed by vm.elapsedSec.collectAsState()
    val traffic by vm.traffic.collectAsState()
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    val selectedServer = servers.firstOrNull { it.id == selected }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg1, Bg2)))) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state) }

            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(20.dp))
                    ConnectButton(state) {
                        if (state == ConnState.Disconnected && selected == null) {
                            Toast.makeText(ctx, "Сначала добавьте сервер", Toast.LENGTH_SHORT).show()
                        } else {
                            vm.toggle()
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            item { StatusBlock(state, elapsed, selectedServer) }

            item {
                AnimatedVisibility(
                    visible = state == ConnState.Connected,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) { TrafficCard(traffic) }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ActionButton("Из буфера", Icons.Default.ContentPaste, Modifier.weight(1f)) {
                        val n = vm.import(clipboard.getText()?.text.orEmpty())
                        val msg = if (n > 0) "Добавлено: $n" else "В буфере нет ключей"
                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    }
                    ActionButton("Пинг", Icons.Default.Speed, Modifier.weight(1f)) { vm.pingAll() }
                }
            }

            item {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Серверы", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    if (servers.isNotEmpty()) {
                        Text("${servers.size}", color = Color.White.copy(alpha = .5f), fontSize = 14.sp)
                    }
                }
            }

            if (servers.isEmpty()) {
                item { EmptyState() }
            } else {
                items(servers, key = { it.id }) { s ->
                    ServerCard(s, s.id == selected) { vm.select(s.id) }
                }
            }
        }
    }
}

@Composable
private fun Header(state: ConnState) {
    val color by animateColorAsState(
        when (state) {
            ConnState.Connected -> Green1
            ConnState.Connecting -> Amber1
            ConnState.Disconnected -> Color.White.copy(alpha = .5f)
        },
        label = "chipColor",
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "VEXA",
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 6.sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .15f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(
                when (state) {
                    ConnState.Connected -> "Онлайн"
                    ConnState.Connecting -> "Соединение"
                    ConnState.Disconnected -> "Офлайн"
                },
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun ConnectButton(state: ConnState, onClick: () -> Unit) {
    val target = when (state) {
        ConnState.Connected -> Green1 to Green2
        ConnState.Connecting -> Amber1 to Amber2
        ConnState.Disconnected -> Purple to Blue
    }
    val c1 by animateColorAsState(target.first, tween(500), label = "c1")
    val c2 by animateColorAsState(target.second, tween(500), label = "c2")

    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        if (state != ConnState.Disconnected) {
            PulseRing(0, c1)
            PulseRing(800, c1)
            PulseRing(1600, c1)
        }
        Box(
            Modifier.size(170.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(c1.copy(alpha = .35f), Color.Transparent)))
        )
        Box(
            Modifier.size(150.dp)
                .shadow(24.dp, CircleShape, ambientColor = c1, spotColor = c1)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(c1, c2)))
                .border(2.dp, Color.White.copy(alpha = .25f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.PowerSettingsNew, null, tint = Color.White, modifier = Modifier.size(56.dp))
        }
    }
}

@Composable
private fun PulseRing(offsetMs: Int, color: Color) {
    val t = rememberInfiniteTransition(label = "ring")
    val p by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(
            tween(2400, easing = LinearEasing),
            RepeatMode.Restart,
            initialStartOffset = StartOffset(offsetMs),
        ),
        label = "p",
    )
    Box(
        Modifier.size(150.dp).scale(1f + .55f * p).alpha((1f - p) * .6f)
            .border(2.dp, color, CircleShape)
    )
}

@Composable
private fun StatusBlock(state: ConnState, elapsed: Long, server: Server?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (state == ConnState.Connected) {
            Text(
                formatDuration(elapsed),
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.Monospace,
            )
        } else {
            Text(
                if (state == ConnState.Connecting) "Подключение…" else "Нажмите, чтобы подключиться",
                color = Color.White.copy(alpha = .85f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                state == ConnState.Connected -> "Защищено" + (server?.let { " · ${it.name}" } ?: "")
                server != null -> "${server.proto.label} · ${server.name}"
                else -> "Сервер не выбран"
            },
            color = Color.White.copy(alpha = .55f),
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun TrafficCard(t: Traffic) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Color.White.copy(alpha = .07f))
            .border(1.dp, Color.White.copy(alpha = .12f), shape)
            .padding(vertical = 16.dp),
    ) {
        TrafficStat(Modifier.weight(1f), Icons.Default.ArrowDownward, Green1, "Загрузка", t.downBytes, t.downSpeed)
        Box(Modifier.width(1.dp).height(56.dp).background(Color.White.copy(alpha = .12f)).align(Alignment.CenterVertically))
        TrafficStat(Modifier.weight(1f), Icons.Default.ArrowUpward, Blue, "Отдача", t.upBytes, t.upSpeed)
    }
}

@Composable
private fun TrafficStat(
    modifier: Modifier,
    icon: ImageVector,
    tint: Color,
    label: String,
    total: Long,
    speed: Long,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = Color.White.copy(alpha = .6f), fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(formatBytes(total), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(formatSpeed(speed), color = tint, fontSize = 12.sp)
    }
}

@Composable
private fun ActionButton(text: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = Color.White.copy(alpha = .1f),
            contentColor = Color.White,
        ),
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Серверов пока нет", color = Color.White.copy(alpha = .8f), fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Скопируйте ключ (vless://, hy2://, trojan://, vmess://, ss://) и нажмите «Из буфера»",
            color = Color.White.copy(alpha = .5f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private fun protoColor(p: Proto): Color = when (p) {
    Proto.VLESS -> Purple
    Proto.HYSTERIA2 -> Pink
    Proto.TROJAN -> Red
    Proto.VMESS -> Blue
    Proto.SHADOWSOCKS -> Teal
}

private fun pingColor(ms: Int): Color = when {
    ms < 150 -> Green1
    ms < 300 -> Amber1
    else -> Red
}

@Composable
fun ServerCard(s: Server, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val pc = protoColor(s.proto)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Color.White.copy(alpha = if (selected) .14f else .06f))
            .border(1.dp, if (selected) Purple else Color.White.copy(alpha = .12f), shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.proto.label,
                    color = pc,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(pc.copy(alpha = .15f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("${s.host}:${s.port}", color = Color.White.copy(alpha = .5f), fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            s.pingMs?.let { "$it мс" } ?: "—",
            color = s.pingMs?.let { pingColor(it) } ?: Color.White.copy(alpha = .5f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.CheckCircle, null, tint = Purple, modifier = Modifier.size(20.dp))
        }
    }
}
