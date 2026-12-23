package com.marvdasht.batterypro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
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
private fun number(value: Float, digits: Int = 1) = String.format(Locale.US, "%.${digits}f", value)

data class BatteryInfo(
    val level: Int = 0, val status: String = "در حال دریافت اطلاعات",
    val plugged: String = "—", val temperature: Float? = null,
    val voltage: Float? = null, val currentMa: Float? = null,
    val currentSource: String = "در انتظار داده حسگر",
    val powerW: Float? = null, val technology: String = "—",
    val health: String = "—", val remainingMah: Float? = null,
    val maxChargingCurrentMa: Float? = null, val maxChargingVoltage: Float? = null,
    val cycleCount: Int? = null,
    val estimate: String = "پس از دریافت داده محاسبه می‌شود",
    val charging: Boolean = false
)

private data class BatterySample(val level: Int, val current: Float?, val power: Float?)

class MainActivity : ComponentActivity() {
    private var info by mutableStateOf(BatteryInfo())
    private val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private var pollJob: Job? = null
    private var lastChargeCounterUah: Int? = null
    private var lastCounterTimeMs: Long = 0L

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
        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            while (isActive) {
                registerReceiver(null, batteryFilter)?.let { info = readBattery(it) }
                delay(2000)
            }
        }
    }

    override fun onStop() {
        pollJob?.cancel()
        pollJob = null
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun readBattery(intent: Intent): BatteryInfo {
        val manager = getSystemService(BATTERY_SERVICE) as BatteryManager
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = (level * 100f / scale).roundToInt().coerceIn(0, 100)
        val statusCode = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusCode == BatteryManager.BATTERY_STATUS_FULL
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

        // CURRENT_NOW is in microamps. Zero is treated as unsupported, not as a real reading.
        val currentRaw = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val sensorCurrentMa = if (currentRaw != Int.MIN_VALUE && currentRaw != 0) currentRaw / 1000f else null

        // Fallback from the change in charge-counter (microamp-hours), clearly labelled as an estimate.
        val now = SystemClock.elapsedRealtime()
        val counter = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        var derivedCurrentMa: Float? = null
        if (counter != Int.MIN_VALUE && counter >= 0) {
            val previous = lastChargeCounterUah
            val elapsed = now - lastCounterTimeMs
            if (previous != null && elapsed in 500L..30000L) {
                val deltaUah = counter - previous
                if (abs(deltaUah) >= 1) {
                    val candidate = deltaUah * 3600f / elapsed.toFloat()
                    if (candidate.isFinite() && abs(candidate) <= 10000f) derivedCurrentMa = candidate
                }
            }
            lastChargeCounterUah = counter
            lastCounterTimeMs = now
        }
        val averageRaw = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        val averageCurrentMa = if (averageRaw != Int.MIN_VALUE && averageRaw != 0) averageRaw / 1000f else null
        val current = sensorCurrentMa ?: averageCurrentMa ?: derivedCurrentMa
        val currentSource = when {
            sensorCurrentMa != null -> "اندازه‌گیری مستقیم حسگر لحظه‌ای"
            averageCurrentMa != null -> "میانگین جریان گزارش‌شده توسط سیستم"
            derivedCurrentMa != null -> "برآورد از تغییر ظرفیت باتری"
            else -> "حسگر جریان در دسترس نیست"
        }
        val power = if (current != null && voltage != null) abs(current / 1000f * voltage) else null
        val mah = if (counter != Int.MIN_VALUE && counter > 0) counter / 1000f else null

        val maxCurrentRaw = intent.getIntExtra("max_charging_current", -1)
        val maxVoltageRaw = intent.getIntExtra("max_charging_voltage", -1)
        val maxCurrent = if (maxCurrentRaw > 0) maxCurrentRaw / 1000f else null
        val maxVoltage = if (maxVoltageRaw > 0) maxVoltageRaw / 1000000f else null
        val cycles = if (Build.VERSION.SDK_INT >= 34) {
            intent.getIntExtra("android.os.extra.CYCLE_COUNT", -1).takeIf { it >= 0 }
        } else null

        val estimate = when {
            statusCode == BatteryManager.BATTERY_STATUS_FULL -> "شارژ کامل"
            charging -> {
                val millis = manager.computeChargeTimeRemaining()
                val seconds = millis / 1000L
                if (millis > 0) "حدود ${seconds / 3600} ساعت و ${(seconds % 3600) / 60} دقیقه تا تکمیل"
                else "در حال شارژ؛ زمان تخمین در دسترس نیست"
            }
            current != null && current < 0f && mah != null && abs(current) > 1f -> {
                val hours = mah / abs(current / 1000f)
                if (hours.isFinite() && hours < 100) "حدود ${hours.roundToInt()} ساعت تا تخلیه"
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
        return BatteryInfo(
            level = percent, status = status, plugged = plugged, temperature = temp,
            voltage = voltage, currentMa = current, currentSource = currentSource,
            powerW = power, technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "—",
            health = health, remainingMah = mah, maxChargingCurrentMa = maxCurrent,
            maxChargingVoltage = maxVoltage, cycleCount = cycles, estimate = estimate, charging = charging
        )
    }
}

@Composable
private fun BatteryDashboard(info: BatteryInfo, refresh: () -> Unit) {
    var history by remember { mutableStateOf(listOf<BatterySample>()) }
    var chargeTarget by rememberSaveable { mutableIntStateOf(80) }
    var temperatureLimit by rememberSaveable { mutableIntStateOf(42) }
    var alertMessage by remember { mutableStateOf<String?>(null) }
    var alertedCondition by remember { mutableStateOf("") }
    LaunchedEffect(info.level, info.temperature, info.charging, chargeTarget, temperatureLimit) {
        val condition = when {
            info.temperature != null && info.temperature >= temperatureLimit ->
                "دمای باتری به ${number(info.temperature)} درجه رسیده است. شارژ را متوقف کنید و اجازه دهید گوشی خنک شود."
            info.charging && info.level >= chargeTarget ->
                "شارژ باتری به هدف ${chargeTarget}٪ رسید. در صورت تمایل شارژر را جدا کنید."
            else -> ""
        }
        if (condition.isEmpty()) {
            alertedCondition = ""
        } else if (condition != alertedCondition) {
            alertedCondition = condition
            alertMessage = condition
        }
    }
    LaunchedEffect(info.level, info.currentMa, info.powerW, info.temperature) {
        if (info.status != "در حال دریافت اطلاعات") {
            history = (history + BatterySample(info.level, info.currentMa, info.powerW)).takeLast(60)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Cyan, onBackground = White, onSurface = White)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxSize().background(Bg)) {
                if (alertMessage != null) {
                    AlertDialog(
                        onDismissRequest = { alertMessage = null },
                        confirmButton = {
                            TextButton(onClick = { alertMessage = null }) { Text("متوجه شدم") }
                        },
                        title = { Text("هشدار هوشمند باتری", fontWeight = FontWeight.Bold) },
                        text = { Text(alertMessage ?: "") },
                        containerColor = Panel,
                        titleContentColor = White,
                        textContentColor = Muted
                    )
                }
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
                            Box(Modifier.size(44.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) {
                                Text("⚡", fontSize = 22.sp)
                            }
                        }
                    }
                    item { BatteryHero(info) }
                    item {
                        SmartToolsPanel(
                            chargeTarget = chargeTarget,
                            temperatureLimit = temperatureLimit,
                            onChargeTargetChange = { chargeTarget = it },
                            onTemperatureLimitChange = { temperatureLimit = it }
                        )
                    }
                    item { Text("وضعیت لحظه‌ای", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = White) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("دما", info.temperature?.let { "${number(it)} °C" } ?: "ناموجود", "🌡", Modifier.weight(1f))
                                MetricCard("ولتاژ", info.voltage?.let { "${number(it, 2)} V" } ?: "ناموجود", "🔋", Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("جریان لحظه‌ای", info.currentMa?.let { "${number(abs(it), 0)} mA" } ?: "ناموجود", "↯", Modifier.weight(1f))
                                MetricCard("توان لحظه‌ای", info.powerW?.let { "${number(it, 2)} W" } ?: "ناموجود", "⚡", Modifier.weight(1f))
                            }
                            Text("منبع جریان: ${info.currentSource} • نوسازی خودکار هر ۲ ثانیه", color = Muted, fontSize = 10.sp)
                        }
                    }
                    item {
                        InfoPanel("جزئیات باتری") {
                            DetailRow("وضعیت سلامت گزارش‌شده", info.health)
                            DetailRow("فناوری باتری", info.technology)
                            DetailRow("ظرفیت فعلی گزارش‌شده", info.remainingMah?.let { "${number(it, 0)} mAh" } ?: "ناموجود")
                            DetailRow("حداکثر جریان ورودی اعلام‌شده", info.maxChargingCurrentMa?.let { "${number(it, 0)} mA" } ?: "ناموجود")
                            DetailRow("حداکثر ولتاژ شارژ اعلام‌شده", info.maxChargingVoltage?.let { "${number(it, 2)} V" } ?: "ناموجود")
                            DetailRow("چرخه شارژ", info.cycleCount?.let { "$it" } ?: "پشتیبانی‌نشده")
                            DetailRow("نوع اتصال", info.plugged)
                        }
                    }
                    item {
                        InfoPanel("برآورد زمان") {
                            Text(info.estimate, color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("زمان تخمینی است و به اطلاعاتی بستگی دارد که سیستم‌عامل و سخت‌افزار گوشی ارائه می‌کنند.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    item {
                        InfoPanel("نمودار زنده سطح شارژ") {
                            BatteryChart(history.map { it.level })
                            Text("آخرین ${history.size} نمونه در زمان باز بودن برنامه", color = Muted, fontSize = 10.sp)
                        }
                    }
                    item {
                        InfoPanel("نمودار جریان شارژ") {
                            val values = history.mapNotNull { it.current }
                            if (values.size >= 2) {
                                ValueChart(values)
                                Text("جریان بر اساس داده حسگر یا برآورد تغییر ظرفیت", color = Muted, fontSize = 10.sp)
                            } else Text("در انتظار دریافت نمونه‌های معتبر جریان…", color = Muted, fontSize = 11.sp)
                        }
                    }
                    item {
                        InfoPanel("نمودار توان") {
                            val values = history.mapNotNull { it.power }
                            if (values.size >= 2) {
                                ValueChart(values)
                                Text("توان محاسبه‌شده از جریان و ولتاژ", color = Muted, fontSize = 10.sp)
                            } else Text("برای محاسبه توان، جریان و ولتاژ معتبر لازم است.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    item {
                        Button(onClick = refresh, modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                            Text("به‌روزرسانی اطلاعات", fontWeight = FontWeight.Bold)
                        }
                        Text("بدون تبلیغات • بدون نیاز به اینترنت • داده مستقیم از اندروید",
                            color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartToolsPanel(
    chargeTarget: Int,
    temperatureLimit: Int,
    onChargeTargetChange: (Int) -> Unit,
    onTemperatureLimitChange: (Int) -> Unit
) {
    InfoPanel("ابزارهای هوشمند و محافظت") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("یادآور شارژ", color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("$chargeTarget٪", color = Green, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = chargeTarget.toFloat(),
            onValueChange = { onChargeTargetChange((it / 5f).roundToInt() * 5) },
            valueRange = 50f..100f,
            steps = 9,
            colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan)
        )
        Text("وقتی شارژ در حال افزایش به این حد برسد، هشدار نمایش داده می‌شود.", color = Muted, fontSize = 10.sp)
        Divider(color = Color(0xFF26384B))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("حد هشدار دمای باتری", color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("$temperatureLimit °C", color = Orange, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = temperatureLimit.toFloat(),
            onValueChange = { onTemperatureLimitChange(it.roundToInt()) },
            valueRange = 35f..50f,
            steps = 14,
            colors = SliderDefaults.colors(thumbColor = Orange, activeTrackColor = Orange)
        )
        Text("هشدار دمای بالا هنگام باز بودن برنامه؛ آستانه را متناسب با شرایط گوشی تنظیم کنید.", color = Muted, fontSize = 10.sp)
        Text("این ابزارها یادآور هستند؛ برنامه به‌دلیل محدودیت‌های اندروید شارژ سخت‌افزاری را قطع نمی‌کند.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun BatteryHero(info: BatteryInfo) {
    val progress by animateFloatAsState(info.level / 100f, animationSpec = tween(650), label = "battery-level")
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawArc(Color(0xFF26384B), -90f, 360f, false, style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(if (info.level <= 20) Orange else Green, -90f, 360f * progress, false,
                        style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${info.level}%", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = White)
                    Text("سطح شارژ", fontSize = 11.sp, color = Muted)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(if (info.charging) "در حال شارژ" else "وضعیت باتری",
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = White)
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
        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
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

@Composable
private fun ValueChart(values: List<Float>) {
    Canvas(Modifier.fillMaxWidth().height(82.dp)) {
        if (values.size < 2) return@Canvas
        val minValue = values.minOrNull() ?: 0f
        val maxValue = values.maxOrNull() ?: 1f
        val range = (maxValue - minValue).coerceAtLeast(1f)
        val points = values.mapIndexed { index, value ->
            Offset(size.width * index / (values.size - 1),
                size.height - ((value - minValue) / range * (size.height * 0.82f) + size.height * 0.08f))
        }
        for (i in 0..3) {
            val y = size.height * i / 3f
            drawLine(Color(0xFF26384B), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        for (i in 0 until points.lastIndex) drawLine(Green, points[i], points[i + 1], 2.5.dp.toPx(), cap = StrokeCap.Round)
        points.forEach { drawCircle(Green, 2.5.dp.toPx(), it) }
    }
}
