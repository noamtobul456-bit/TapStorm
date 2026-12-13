package com.tapstorm.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private val Accent = Color(0xFFFF5A36)
private val Bg = Color(0xFF0B0B0F)
private val Surface1 = Color(0xFF16161D)
private val Muted = Color(0xFF8B8B98)
private val Good = Color(0xFF3DDC84)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, onPrimary = Color.White,
                    background = Bg, surface = Surface1, onSurface = Color.White,
                    surfaceVariant = Color(0xFF24242E), onSurfaceVariant = Muted,
                    secondaryContainer = Color(0x33FF5A36), onSecondaryContainer = Color.White
                )
            ) { Screen() }
        }
    }
}

private fun fmt(v: Double): String =
    String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

private fun toT(v: Double) = (log10(v / 0.01) / 4.0).coerceIn(0.0, 1.0)
private fun fromT(t: Double) = (0.01 * 10.0.pow(4.0 * t))

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface1).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title.uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
        content()
    }
}

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val connected by ClickerService.connected.collectAsState()
    val showing by ClickerService.showing.collectAsState()
    val running by ClickerService.running.collectAsState()
    val count by ClickerService.count.collectAsState()

    var interval by remember { mutableDoubleStateOf(prefs.interval) }
    var text by remember { mutableStateOf(fmt(prefs.interval)) }
    var jitter by remember { mutableIntStateOf(prefs.jitter) }
    var maxText by remember { mutableStateOf(if (prefs.maxClicks == 0L) "" else prefs.maxClicks.toString()) }
    var delayText by remember { mutableStateOf(if (prefs.startDelay == 0.0) "" else fmt(prefs.startDelay)) }

    val parsed = text.replace(',', '.').toDoubleOrNull()
    val valid = parsed != null && parsed in 0.01..100.0
    fun setInterval(v: Double) {
        val r = (v * 1000).roundToInt() / 1000.0
        interval = r.coerceIn(0.01, 100.0); prefs.interval = interval; text = fmt(interval)
    }

    Column(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("TapStorm", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("Auto clicker for any game", color = Muted, fontSize = 14.sp)
        }

        // Interval card
        Section("Click interval") {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmt(interval), fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Accent)
                Spacer(Modifier.width(8.dp))
                Text("sec", color = Muted, fontSize = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
                Spacer(Modifier.weight(1f))
                val cps = 1.0 / interval
                Text(
                    "≈ ${if (cps >= 10) cps.roundToInt().toString() else String.format(Locale.US, "%.1f", cps)} taps/s",
                    color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp)
                )
            }
            Slider(
                value = toT(interval).toFloat(),
                onValueChange = { setInterval(fromT(it.toDouble())) }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0.01s (fastest)", color = Muted, fontSize = 11.sp)
                Text("100s (slowest)", color = Muted, fontSize = 11.sp)
            }
            OutlinedTextField(
                value = text,
                onValueChange = { s ->
                    text = s
                    val d = s.replace(',', '.').toDoubleOrNull()
                    if (d != null && d in 0.01..100.0) { interval = d; prefs.interval = d }
                },
                label = { Text("Exact seconds") },
                isError = !valid,
                supportingText = { Text(if (valid) "Any value from 0.01 to 100" else "Enter a value between 0.01 and 100") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.01, 0.02, 0.05, 0.1, 0.25, 0.5, 1.0, 2.0, 5.0, 10.0, 60.0).forEach { p ->
                    FilterChip(
                        selected = interval == p,
                        onClick = { setInterval(p) },
                        label = { Text(fmt(p) + "s") }
                    )
                }
            }
        }

        Section("Behavior") {
            Text("Random variation: ±$jitter%", fontSize = 15.sp)
            Slider(
                value = jitter.toFloat(), valueRange = 0f..50f, steps = 49,
                onValueChange = { jitter = it.roundToInt(); prefs.jitter = jitter }
            )
            Text("Makes timing less robotic. 0% = perfectly steady.", color = Muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { s ->
                        val f = s.filter { it.isDigit() }.take(9)
                        maxText = f; prefs.maxClicks = f.toLongOrNull() ?: 0L
                    },
                    label = { Text("Stop after taps") },
                    placeholder = { Text("∞") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = delayText,
                    onValueChange = { s ->
                        delayText = s
                        prefs.startDelay = s.replace(',', '.').toDoubleOrNull() ?: 0.0
                    },
                    label = { Text("Start delay (s)") },
                    placeholder = { Text("0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, modifier = Modifier.weight(1f)
                )
            }
        }

        Section("Setup") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (connected) Good else Accent))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (connected) "Accessibility service is on" else "Accessibility service is off", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (connected) "Ready. Launch the floating controls below."
                        else "Settings → Accessibility → Installed apps → TapStorm → turn on.",
                        color = Muted, fontSize = 12.sp
                    )
                }
            }
            if (!connected) {
                Button(
                    onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)
                ) { Text("Open Accessibility settings", fontWeight = FontWeight.SemiBold) }
                Text(
                    "Android 13+ greyed out? Long-press the TapStorm app icon → App info → ⋮ menu → Allow restricted settings, then try again.",
                    color = Muted, fontSize = 12.sp
                )
            } else {
                Button(
                    onClick = {
                        val s = ClickerService.instance
                        if (showing) s?.hideOverlay() else s?.showOverlay()
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = if (showing) ButtonDefaults.buttonColors(containerColor = Color(0xFF24242E))
                    else ButtonDefaults.buttonColors()
                ) {
                    Text(if (showing) "Hide floating controls" else "Launch floating controls", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                if (showing) Text(
                    "Drag the crosshair onto the spot you want tapped, switch to your game, then press ▶ on the floating bar. " +
                        if (running) "Running · $count taps" else "Taps so far: $count",
                    color = Muted, fontSize = 12.sp
                )
            }
        }

        Text(
            "Very fast intervals (under ~0.03s) depend on how quickly your phone can process taps; the app paces as close to your setting as the device allows.",
            color = Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 16.dp)
        )
    }
}
