package com.music.bitchord.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.CardSurface
import com.music.bitchord.ui.player.PlayerSettings
import org.jetbrains.compose.resources.stringResource

/**
 * The listening streak as a screen can draw it: the live run and the record.
 *
 * The app's own [com.music.bitchord.data.stats.StreakStatus] lives in the
 * app module, which this shared UI cannot see; this is its display shape,
 * mapped by the caller.
 */
@Immutable
data class ListeningStreak(val current: Int, val longest: Int)

/**
 * A flame that grows with the streak, drawn and animated in Compose — no
 * drawable, no new dependency.
 *
 * The flame itself is two teardrops (an outer body and a lighter inner
 * tongue) flickering on an infinite transition: a slow vertical stretch and
 * a small sideways sway, both frozen when animation is reduced. The tiers
 * are the story: 1–6 days a small orange flame, 7+ a larger, hotter one,
 * 30+ gold with a glow and rising embers. Embers are a few dots that rise
 * and fade above the flame on staggered loops, more of them the longer the
 * streak — the fire is visibly bigger because the listener kept it alive.
 */
@Composable
fun StreakFlame(
    streakDays: Int,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val transition = rememberInfiniteTransition(label = "streak-flame")
    val flicker by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "flicker",
    )
    val sway by transition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(940, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sway",
    )
    val tier = streakTier(streakDays)
    val emberCount = when (tier) {
        StreakTier.WARM -> 1
        StreakTier.HOT -> 3
        StreakTier.LEGENDARY -> 5
    }
    // Always five animations, however many embers are drawn: the count of
    // @Composable calls must not change when the streak crosses a tier, or
    // composition slots shift under the ones after them.
    val embers = (0 until MAX_EMBERS).map { index ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1_400 + index * 260, delayMillis = index * 320, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ember-$index",
        )
    }
    val motionScale = if (reduceMotion) 1f else flicker
    val motionRotation = if (reduceMotion) 0f else sway
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleY = motionScale
                rotationZ = motionRotation
                // Stretch from the base, not the centre: a flame grows upward.
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            },
    ) {
        // `size` here is the canvas's own pixel size, not the flame's [size]
        // parameter above — hence the explicit receiver.
        val w = this.size.width
        val h = this.size.height
        if (tier == StreakTier.LEGENDARY) {
            // The gold glow behind the flame, soft and wide.
            drawCircle(
                color = tier.outer.copy(alpha = 0.22f),
                radius = w * 0.72f,
                center = Offset(w * 0.5f, h * 0.58f),
            )
        }
        drawFlame(w, h, 1f, tier.outer)
        drawFlame(w, h, 0.55f, tier.inner)
        if (!reduceMotion) {
            embers.take(emberCount).forEachIndexed { index, progress ->
                val p by progress
                val x = w * (0.32f + 0.14f * index + 0.05f * kotlin.math.sin(p * 6.28f + index))
                val y = h * (0.30f - 0.55f * p)
                drawCircle(
                    color = tier.inner.copy(alpha = 0.85f * (1f - p)),
                    radius = w * 0.055f * (1f - 0.4f * p),
                    center = Offset(x, y),
                )
            }
        }
    }
}

/** A flame teardrop, leaning slightly, with a notch where the tongue curls. */
private fun DrawScope.drawFlame(width: Float, height: Float, scale: Float, color: Color) {
    val w = width * scale
    val h = height * scale
    val ox = (width - w) / 2f
    val oy = height - h
    val path = Path().apply {
        moveTo(ox + w * 0.50f, oy + h * 0.02f)
        cubicTo(ox + w * 0.62f, oy + h * 0.22f, ox + w * 0.86f, oy + h * 0.42f, ox + w * 0.88f, oy + h * 0.62f)
        cubicTo(ox + w * 0.90f, oy + h * 0.86f, ox + w * 0.72f, oy + h * 0.98f, ox + w * 0.50f, oy + h * 0.98f)
        cubicTo(ox + w * 0.28f, oy + h * 0.98f, ox + w * 0.10f, oy + h * 0.86f, ox + w * 0.12f, oy + h * 0.62f)
        cubicTo(ox + w * 0.14f, oy + h * 0.42f, ox + w * 0.38f, oy + h * 0.22f, ox + w * 0.50f, oy + h * 0.02f)
        close()
    }
    drawPath(path, color)
}

private enum class StreakTier(val outer: Color, val inner: Color) {
    /** 1–6 days: a small orange flame, just lit. */
    WARM(Color(0xFFFF7A1A), Color(0xFFFFC93C)),

    /** 7–29 days: larger and hotter, embering. */
    HOT(Color(0xFFFF5E00), Color(0xFFFFB020)),

    /** 30+ days: gold, glowing, the record flame. */
    LEGENDARY(Color(0xFFFFB700), Color(0xFFFFE08A)),
}

private fun streakTier(days: Int): StreakTier = when {
    days >= 30 -> StreakTier.LEGENDARY
    days >= 7 -> StreakTier.HOT
    else -> StreakTier.WARM
}

/** How many ember animations exist; fewer are drawn on the lower tiers. */
private const val MAX_EMBERS = 5

/**
 * The streak beside the Replay button on Home: a flame and the live count,
 * opening the Replay page. Nothing at all while there is no streak to show —
 * a zero-day flame is a lecture, not a reward.
 */
@Composable
fun StreakChip(
    streak: ListeningStreak,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardSurface: CardSurface = { _, color -> Modifier.background(color) },
) {
    if (streak.current <= 0) return
    val flameSize = when {
        streak.current >= 30 -> 26.dp
        streak.current >= 7 -> 22.dp
        else -> 18.dp
    }
    val label = stringResource(Res.string.listening_streak_days, streak.current)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .then(cardSurface(RoundedCornerShape(percent = 50), MaterialTheme.colorScheme.surfaceContainerHigh))
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StreakFlame(streakDays = streak.current, size = flameSize)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
