package com.marvdasht.batterypro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val Bg = Color(0xFF080F1B)
private val Panel = Color(0xFF111D2D)
private val Panel2 = Color(0xFF17263A)
private val Cyan = Color(0xFF42D9E8)
private val Green = Color(0xFF52E0A0)
private val Muted = Color(0xFF91A4BA)
private val White = Color(0xFFF2F7FC)
private val Orange = Color(0xFFFFB45C)

data class BatteryInfo(
    val level: Int = 0, val status: String = "در حال دریافت اطلاعات",
    val plugged: String = "—", val temperature: Float? = null,
    val voltage: Float? = null, val currentMa: Int? = null,
    val powerW: Float? = null, val technology: String = "—",
    val health: String = "—", val remainingMah: Float? = null,
    val estimate: String = "پس از دریافت داده محاسبه می‌شود",
    val charging: Boolean = false
)

class MainActivity : ComponentActivity() {
    private var info by mutableStateOf(BatteryInfo())
    private val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let { info = readBattery(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerReceiver(null, batteryFilter)?.let { info = readBattery(it) }
        setContent { BatteryDashboard(info) {
            registerReceiver(null, batteryFilter)?.let { info = readBattery(it) }
        } }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(receiver, batteryFilter, Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun readBattery(intent: Intent): BatteryInfo {
        val manager = getSystemService(BATTERY_SERVICE) as BatteryManager
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = (level * 100f / scale).roundToInt().coerceIn(0, 100)
        val statusCode = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING || statusCode == BatteryManager.BATTERY_STATUS_FULL
        val status = when (statusCode) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "در حال شارژ"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "در حال مصرف"
            BatteryManager.BATTERY_STATUS_FULL -> "شارژ کامل"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "متصل، بدون شارژ"
            else -> "نامشخص"
        }
        val pluggedCode = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugged = when (pluggedCode) {
            BatteryManager.BATTERY_PLUGGED_AC -> "آداپتور برق"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "بی‌سیم"
            else -> if (charging) "متصل" else "بدون اتصال"
        }
        val tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val voltageRaw = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, Int.MIN_VALUE)
        val temp = if (tempRaw != Int.MIN_VALUE && tempRaw > 0) tempRaw / 10f else null
        val voltage = if (voltageRaw > 0) voltageRaw / 1000f else null
        val currentRaw = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val current = if (currentRaw != Int.MIN_VALUE && currentRaw != 0) currentRaw / 1000 else null
        val power = if (current != null && voltage != null) abs(current / 1000f * voltage) else null
        val counter = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val mah = if (counter > 0) counter / 1000f else null
        val estimate = when {
            statusCode == BatteryManager.BATTERY_STATUS_FULL -> "شارژ کامل"
            charging -> {
                val seconds = manager.computeChargeTimeRemaining()
                if (seconds > 0) "حدود " + (seconds / 3600) + " ساعت و " + ((seconds % 3600) / 60) + " دقیقه تا تکمیل"
                else "در حال شارژ؛ زمان تخمین در دسترس نیست"
            }
            current != null && current < 0 && mah != null -> {
                val hours = mah / abs(current / 1000f)
                if (hours.isFinite() && hours < 100) "حدود " + hours.roundToInt() + " ساعت تا تخلیه"
                else "تخمین زمان در دسترس نیست"
            }
            else -> "تخمین زمان در دسترس نیست"
        }
        val healthCode = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
        val health = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "سالم"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "بیش‌ازحد گرم"
            BatteryManager.BATTERY_HEALTH_DEAD -> "خراب"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "ولتاژ بیش‌ازحد"
            BatteryManager.BATTERY_HEALTH_COLD -> "بیش‌ازحد سرد"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "خطای نامشخص"
            else -> "گزارش نشده"
        }
        return BatteryInfo(percent, status, plugged, temp, voltage, current, power,
            intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "—", health, mah, estimate, charging)
    }
}

@Composable
private fun BatteryDashboard(info: BatteryInfo, refresh: () -> Unit) {
    var history by remember { mutableStateOf(listOf<Int>()) }
    LaunchedEffect(info.level, info.status) {
        if (info.status != "در حال دریافت اطلاعات") history = (history + info.level).takeLast(40)
    }
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Cyan, onBackground = White, onSurface = White)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxSize().background(Bg)) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text("باتری‌یار", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = White)
                                Text("مرکز هوشمند پایش باتری", fontSize = 12.sp, color = Muted)
                            }
                            Box(Modifier.size(44.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) { Text("⚡", fontSize = 22.sp) }
                        }
                    }
                    item { BatteryHero(info) }
                    item { Text("وضعیت لحظه‌ای", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = White) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("دما", info.temperature?.let { "%.1f °C".format(it) } ?: "ناموجود", "🌡", Modifier.weight(1f))
                                MetricCard("ولتاژ", info.voltage?.let { "%.2f V".format(it) } ?: "ناموجود", "🔋", Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("جریان", info.currentMa?.let { "$it mA" } ?: "ناموجود", "↯", Modifier.weight(1f))
                                MetricCard("توان", info.powerW?.let { "%.2f W".format(it) } ?: "ناموجود", "⚡", Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        InfoPanel("جزئیات باتری") {
                            DetailRow("سلامت گزارش‌شده", info.health)
                            DetailRow("فناوری", info.technology)
                            DetailRow("ظرفیت باقی‌مانده", info.remainingMah?.let { "%.0f mAh".format(it) } ?: "ناموجود")
                            DetailRow("منبع اتصال", info.plugged)
                        }
                    }
                    item {
                        InfoPanel("برآورد زمان") {
                            Text(info.estimate, color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("این تخمین به داده‌هایی بستگی دارد که سخت‌افزار گوشی ارائه می‌کند.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    item {
                        InfoPanel("روند سطح شارژ") {
                            if (history.size >= 2) {
                                BatteryChart(history)
                                Text("نمونه‌های ثبت‌شده از زمان باز بودن برنامه", color = Muted, fontSize = 10.sp)
                            } else {
                                Text("برای نمایش روند، برنامه را باز نگه دارید تا نمونه‌های واقعی جمع‌آوری شوند.", color = Muted, fontSize = 12.sp)
                                Spacer(Modifier.height(8.dp))
                                BatteryChart(listOf(info.level, info.level))
                            }
                        }
                    }
                    item {
                        Button(onClick = refresh, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                            Text("به‌روزرسانی اطلاعات", fontWeight = FontWeight.Bold)
                        }
                        Text("بدون تبلیغات • بدون نیاز به اینترنت • اطلاعات مستقیم از اندروید", color = Muted, fontSize = 10.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryHero(info: BatteryInfo) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawArc(Color(0xFF26384B), -90f, 360f, false, style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(if (info.level <= 20) Orange else Green, -90f, 360f * info.level / 100f, false, style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${info.level}%", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = White)
                    Text("سطح شارژ", fontSize = 11.sp, color = Muted)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(if (info.charging) "در حال شارژ" else "وضعیت باتری", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = White)
                Spacer(Modifier.height(7.dp))
                Text(info.status, color = if (info.charging) Green else Cyan, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(if (info.charging) Green else Muted, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(info.plugged, color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, symbol: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(19.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(symbol, fontSize = 17.sp)
                Spacer(Modifier.width(7.dp))
                Text(title, color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(value, color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InfoPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = White)
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BatteryChart(values: List<Int>) {
    Canvas(Modifier.fillMaxWidth().height(94.dp)) {
        val safe = values.ifEmpty { listOf(0, 0) }
        val points = safe.mapIndexed { index, value ->
            Offset(if (safe.size == 1) size.width else size.width * index / (safe.size - 1),
                size.height - value.coerceIn(0, 100) / 100f * size.height)
        }
        for (i in 0..4) {
            val y = size.height * i / 4f
            drawLine(Color(0xFF26384B), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        for (i in 0 until points.lastIndex) drawLine(Cyan, points[i], points[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
        points.forEach { drawCircle(Cyan, 3.dp.toPx(), it) }
    }
}
