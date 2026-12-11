package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun AmbientClockPanel(
    modifier: Modifier = Modifier,
    accent: Color = Color.White,
    style: com.music.bitchord.data.settings.AmbientClockStyle = com.music.bitchord.data.settings.AmbientClockStyle.DIGITAL,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            val delayMs = (1000L - (now % 1000L)).coerceAtLeast(250L)
            delay(delayMs)
        }
    }

    val date = remember(now) { Date(now) }
    val timeText = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(date) }
    val secondsText = remember(now) { SimpleDateFormat("ss", Locale.getDefault()).format(date) }
    val dayText = remember(now) { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(date) }

    val cal = remember(now) {
        java.util.Calendar.getInstance().apply { timeInMillis = now }
    }
    val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
    val minute = cal.get(java.util.Calendar.MINUTE)
    val second = cal.get(java.util.Calendar.SECOND)

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (style == com.music.bitchord.data.settings.AmbientClockStyle.ANALOG) {
            AnalogClock(
                hour = hour,
                minute = minute,
                second = second,
                color = accent,
                modifier = Modifier.size(190.dp),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "$timeText:$secondsText",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp,
                ),
                color = accent.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                text = timeText,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontWeight = FontWeight.Light,
                    fontSize = 72.sp,
                    letterSpacing = 2.sp,
                ),
                color = accent.copy(alpha = 0.96f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = secondsText,
                style = MaterialTheme.typography.titleLarge,
                color = accent.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = dayText,
            style = MaterialTheme.typography.bodyLarge,
            color = accent.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AnalogClock(
    hour: Int,
    minute: Int,
    second: Int,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = color.copy(alpha = 0.10f),
            radius = radius,
            center = center,
        )
        drawCircle(
            color = color.copy(alpha = 0.28f),
            radius = radius - strokeWidth.toPx() / 2f,
            center = center,
            style = Stroke(width = strokeWidth.toPx()),
        )

        for (i in 0 until 60) {
            val angle = (i * 6f - 90f) * (PI / 180f).toFloat()
            val isHour = i % 5 == 0
            val outer = radius - 8.dp.toPx()
            val inner = radius - if (isHour) 20.dp.toPx() else 14.dp.toPx()
            drawLine(
                color = color.copy(alpha = if (isHour) 0.85f else 0.28f),
                start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner),
                end = Offset(center.x + cos(angle) * outer, center.y + sin(angle) * outer),
                strokeWidth = if (isHour) 2.5.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        val minuteAngle = ((minute + second / 60f) * 6f - 90f) * (PI / 180f).toFloat()
        val hourAngle = (((hour % 12) + minute / 60f) * 30f - 90f) * (PI / 180f).toFloat()
        val secondAngle = (second * 6f - 90f) * (PI / 180f).toFloat()

        drawLine(
            color = color.copy(alpha = 0.9f),
            start = center,
            end = Offset(center.x + cos(hourAngle) * radius * 0.52f, center.y + sin(hourAngle) * radius * 0.52f),
            strokeWidth = 5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = 0.92f),
            start = center,
            end = Offset(center.x + cos(minuteAngle) * radius * 0.72f, center.y + sin(minuteAngle) * radius * 0.72f),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = 0.75f),
            start = Offset(center.x - cos(secondAngle) * radius * 0.12f, center.y - sin(secondAngle) * radius * 0.12f),
            end = Offset(center.x + cos(secondAngle) * radius * 0.78f, center.y + sin(secondAngle) * radius * 0.78f),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(color = color.copy(alpha = 0.95f), radius = 4.dp.toPx(), center = center)
    }
}
