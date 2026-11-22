package com.example.deskfan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val REPO_URL = "https://github.com/loona2776/Fan"

private const val START_SPEED = 2

private val Presets = listOf("Бриз" to 25, "Ветер" to 50, "Шторм" to 75)

@Composable
private fun GithubFooter() {
    val c = AppTheme.colors
    val uriHandler = LocalUriHandler.current
    Text(
        text = "</> " + REPO_URL.removePrefix("https://"),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(0.45f)
            .clickable { runCatching { uriHandler.openUri(REPO_URL) } }
            .padding(vertical = 12.dp),
        textAlign = TextAlign.Center,
        fontSize = 13.sp,
        color = c.ink
    )
}

@Composable
private fun ScreenColumn(
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = AppTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Brush.verticalGradient(listOf(c.bg, c.bg2))) }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 16.dp, bottom = 4.dp),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = verticalArrangement,
        content = content
    )
}

private fun signalText(rssi: Int): String = when {
    rssi >= -60 -> "Сигнал: отличный"
    rssi >= -75 -> "Сигнал: хороший"
    else -> "Сигнал: слабый"
}

@Composable
fun ScanScreen(
    devices: List<FoundDevice>,
    scanning: Boolean,
    connectingAddress: String?,
    message: String?,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onRescan: () -> Unit,
    onCancel: () -> Unit,
    onDeviceClick: (String) -> Unit
) {
    val c = AppTheme.colors
    DisposableEffect(Unit) {
        onStartScan()
        onDispose { onStopScan() }
    }
    val connecting = connectingAddress != null

    ScreenColumn(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Вентилятор", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = c.ink)
        Text("Найдите устройство рядом и подключитесь", fontSize = 16.sp, color = c.muted)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (scanning || connecting) {
                CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
            }
            Text(
                text = when {
                    connecting -> "Подключение…"
                    scanning -> "Идёт поиск…"
                    else -> "Поиск остановлен"
                },
                fontSize = 14.sp, color = c.accent, fontWeight = FontWeight.SemiBold
            )
        }
        if (message != null) {
            Text(message, fontSize = 14.sp, color = c.warn, fontWeight = FontWeight.SemiBold)
        }

        if (devices.isEmpty()) {
            Text(
                when {
                    connecting -> "Подключаемся…"
                    scanning -> "Устройств пока не видно. Убедитесь, что ESP32 включена и рядом."
                    else -> "Ничего не найдено. Нажмите «Сканировать снова»."
                },
                fontSize = 15.sp, color = c.muted, modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(devices, key = { it.address }) { device ->
                    val active = device.address == connectingAddress
                    Surface(
                        onClick = { onDeviceClick(device.address) },
                        enabled = !connecting,
                        shape = RoundedCornerShape(16.dp),
                        color = c.card,
                        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) c.accent else c.line),
                        modifier = Modifier.fillMaxWidth().height(72.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
                                Text(signalText(device.rssi), fontSize = 14.sp, color = c.muted)
                            }
                            Text(
                                if (active) "…" else "Открыть",
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.accent
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = if (connecting) onCancel else onRescan,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.sel, contentColor = c.onSel)
        ) {
            Text(
                if (connecting) "Отмена" else "Сканировать снова",
                fontSize = 17.sp, fontWeight = FontWeight.Bold
            )
        }
        GithubFooter()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlScreen(
    deviceName: String,
    speed: Int,
    onSpeedChange: (Int) -> Unit,
    light: Boolean,
    onLightChange: (Boolean) -> Unit,
    lightColor: Int,
    onLightColorChange: (Int) -> Unit,
    connecting: Boolean,
    onCancel: () -> Unit,
    onDisconnect: () -> Unit
) {
    val c = AppTheme.colors
    val contentAlpha by animateFloatAsState(if (connecting) 0.45f else 1f, tween(300), label = "contentAlpha")
    val on = speed > 0
    val showMill = LocalConfiguration.current.screenHeightDp >= 740
    var showColor by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    ScreenColumn {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(deviceName, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val statusColor = if (connecting) c.muted else c.ok
                    Box(Modifier.size(10.dp).background(statusColor, CircleShape))
                    Text(
                        if (connecting) "Подключение…" else "Подключено",
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = statusColor
                    )
                }
            }
            OutlinedButton(
                onClick = if (connecting) onCancel else onDisconnect,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, c.line),
                modifier = Modifier.height(44.dp)
            ) { Text(if (connecting) "Отмена" else "Отключиться", fontSize = 14.sp, color = c.muted) }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().alpha(contentAlpha).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            CircularSpeedDial(
                value = speed,
                onValueChange = onSpeedChange,
                enabled = !connecting,
                trackColor = { c.track },
                tickColor = { c.tick },
                progressColor = { c.accent },
                modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$speed%", fontSize = 60.sp, fontWeight = FontWeight.Bold, color = c.ink)
                    Text(
                        if (on) "Работает" else "Выкл",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (on) c.accent else c.muted
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Presets.forEach { (label, value) ->
                    PresetPill(
                        label = label,
                        value = value,
                        selected = speed == value,
                        enabled = !connecting,
                        onClick = { onSpeedChange(value) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Top
            ) {
                val onF by animateFloatAsState(if (on) 1f else 0f, tween(200), label = "power")
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        onClick = { onSpeedChange(if (on) 0 else START_SPEED) },
                        enabled = !connecting,
                        shape = CircleShape,
                        color = lerp(c.card, c.sel, onF),
                        border = BorderStroke(1.dp, lerp(c.line, c.sel, onF)),
                        modifier = Modifier
                            .size(76.dp)
                            .semantics { contentDescription = if (on) "Выключить" else "Включить" }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            PowerIcon(lerp(c.accent, c.onSel, onF), Modifier.size(30.dp))
                        }
                    }
                    Text(if (on) "Выкл." else "Вкл.", fontSize = 14.sp, color = c.muted)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = c.lampBg,
                        border = BorderStroke(1.dp, c.lampBorder),
                        modifier = Modifier
                            .size(76.dp)
                            .windowGlow { c.glow }
                            .semantics {
                                contentDescription = (if (light) "Подсветка включена" else "Подсветка выключена") +
                                    ". Удерживайте, чтобы выбрать цвет"
                            }
                            .clip(RoundedCornerShape(26.dp))
                            .combinedClickable(
                                enabled = !connecting,
                                onClick = { onLightChange(!light) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showColor = true
                                }
                            )
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            WindowIcon(c.glass, c.windowStroke, Modifier.size(width = 36.dp, height = 50.dp))
                        }
                    }
                    Text("Подсветка", fontSize = 14.sp, color = c.muted)
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (showMill) {
            MillSilhouette(c, Modifier.align(Alignment.CenterHorizontally).size(120.dp))
        }
        GithubFooter()

        if (showColor) {
            LightColorSheet(
                initial = lightColor,
                onColorChange = { rgb ->
                    onLightColorChange(rgb)
                    if (!light) onLightChange(true)
                },
                onDismiss = { showColor = false }
            )
        }
    }
}

private fun Modifier.windowGlow(strength: () -> Float): Modifier = drawBehind {
    val value = strength()
    if (value > 0.01f) {
        val radius = size.minDimension * 0.95f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Amber.copy(alpha = 0.5f * value), Color.Transparent),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}

@Composable
private fun PresetPill(
    label: String,
    value: Int,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = AppTheme.colors
    val f by animateFloatAsState(if (selected) 1f else 0f, tween(200), label = "preset")

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(29.dp),
        color = lerp(c.card, c.sel, f),
        border = BorderStroke(1.dp, lerp(c.line, c.sel, f)),
        modifier = modifier.height(58.dp)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = lerp(c.muted, c.onSel.copy(alpha = 0.85f), f)
            )
            Text("$value%", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = lerp(c.ink, c.onSel, f))
        }
    }
}

@Composable
private fun PowerIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
        val r = s * 0.36f
        val cy = center.y + s * 0.04f
        drawArc(
            color = color,
            startAngle = -50f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(center.x - r, cy - r),
            size = Size(2 * r, 2 * r),
            style = stroke
        )
        drawLine(
            color = color,
            start = Offset(center.x, cy - r * 1.15f),
            end = Offset(center.x, cy - r * 0.1f),
            strokeWidth = s * 0.09f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun BtOffScreen(onEnable: () -> Unit, onOpenSettings: () -> Unit) {
    val c = AppTheme.colors
    ScreenColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Spacer(Modifier.weight(1f))
        MillSilhouette(c, Modifier.size(150.dp))
        Text("Bluetooth выключен", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.ink, textAlign = TextAlign.Center)
        Text(
            "Включите Bluetooth и разрешите приложению поиск устройств рядом, чтобы управлять вентилятором.",
            fontSize = 16.sp, color = c.muted, textAlign = TextAlign.Center, lineHeight = 24.sp
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onEnable,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.sel, contentColor = c.onSel)
        ) { Text("Включить Bluetooth", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        OutlinedButton(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.dp, c.line)
        ) { Text("Открыть настройки разрешений", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink) }
        GithubFooter()
    }
}
