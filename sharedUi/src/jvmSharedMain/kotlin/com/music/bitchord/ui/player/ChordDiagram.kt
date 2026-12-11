package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

@Composable
internal fun ChordCard(
    name: String,
    voicing: GuitarVoicing,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (selected) Color(0xFFFFD28A) else Color.White.copy(alpha = 0.9f)
    Column(
        modifier = modifier
            .width(78.dp)
            .semantics { contentDescription = name }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.size(width = 72.dp, height = 76.dp)) {
            ChordDiagram(
                voicing = voicing,
                color = Color.White.copy(alpha = 0.92f),
                dotColor = Color.White.copy(alpha = 0.95f),
                mutedColor = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center).size(width = 62.dp, height = 76.dp),
            )
            if (voicing.baseFret > 1) {
                Text(
                    text = "${voicing.baseFret}fr",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 0.dp, top = 10.dp),
                )
            }
        }
    }
}

@Composable
internal fun ChordDiagram(
    voicing: GuitarVoicing,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    dotColor: Color = Color.White,
    mutedColor: Color = Color.White.copy(alpha = 0.7f),
    strokeWidth: Dp = 1.4.dp,
) {
    val fretsToShow = 5
    val base = voicing.baseFret.coerceAtLeast(1)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val topPad = h * 0.16f
        val bottomPad = h * 0.06f
        val leftPad = w * 0.10f
        val rightPad = w * 0.08f
        val gridW = w - leftPad - rightPad
        val gridH = h - topPad - bottomPad
        val stringGap = gridW / 5f
        val fretGap = gridH / fretsToShow
        val stroke = strokeWidth.toPx()
        val nutStroke = if (base == 1) stroke * 2.4f else stroke

        // nut/top line
        drawLine(
            color = color,
            start = Offset(leftPad, topPad),
            end = Offset(leftPad + gridW, topPad),
            strokeWidth = nutStroke,
            cap = StrokeCap.Round,
        )
        // grid lines
        for (i in 0..5) {
            val x = leftPad + stringGap * i
            drawLine(color = color.copy(alpha = 0.9f), start = Offset(x, topPad), end = Offset(x, topPad + gridH), strokeWidth = stroke)
        }
        for (i in 1..fretsToShow) {
            val y = topPad + fretGap * i
            drawLine(color = color.copy(alpha = 0.75f), start = Offset(leftPad, y), end = Offset(leftPad + gridW, y), strokeWidth = stroke)
        }

        // markers X/O and dots
        val dotRadius = min(stringGap, fretGap) * 0.28f
        voicing.frets.forEachIndexed { stringIndex, fret ->
            val x = leftPad + stringGap * stringIndex
            when {
                fret < 0 -> {
                    val y = topPad - fretGap * 0.45f
                    val d = dotRadius * 0.75f
                    drawLine(mutedColor, Offset(x - d, y - d), Offset(x + d, y + d), strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(mutedColor, Offset(x - d, y + d), Offset(x + d, y - d), strokeWidth = stroke, cap = StrokeCap.Round)
                }
                fret == 0 -> {
                    val y = topPad - fretGap * 0.45f
                    drawCircle(color = mutedColor, radius = dotRadius * 0.75f, center = Offset(x, y), style = Stroke(width = stroke))
                }
                else -> {
                    val rel = fret - base + 1
                    if (rel in 1..fretsToShow) {
                        val y = topPad + fretGap * (rel - 0.5f)
                        drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                    }
                }
            }
        }

        // base fret label when windowed
        if (base > 1) {
            // drawn via text outside canvas would be ideal; keep simple marker as small line and number drawn by caller not possible here.
        }
    }
    if (voicing.baseFret > 1) {
        Box(modifier = Modifier.size(0.dp)) {}
    }
}
