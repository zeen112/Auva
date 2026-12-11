package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.playback.SoundStyle
import com.music.bitchord.playback.SoundStyleState
import com.music.bitchord.ui.icons.SfIcons

@Composable
internal fun SoundStyleSheet(
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val selected by SoundStyleState.style.collectAsStateWithLifecycle()
    val colors = iosMenuColors()

    Column(Modifier.fillMaxWidth()) {
        // Header uses the same menu-page feel as sleep timer picker.
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = stringResource(R.string.sound_style),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        letterSpacing = (-0.3).sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = colors.label,
                )
            }
            Text(
                text = stringResource(R.string.sound_style_ok),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .then(
                        Modifier.clickableNoRippleCompat(onClick = onDone)
                    ),
                fontWeight = FontWeight.SemiBold,
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = colors.separator)

        SoundStyle.entries.forEach { style ->
            IosMenuRow(
                label = stringResource(style.titleRes()),
                icon = if (style == selected) SfIcons.Check else null,
                onClick = { SoundStyleState.style.value = style },
                description = stringResource(style.subtitleRes()),
                iconTint = MaterialTheme.colorScheme.primary,
            )
            if (style != SoundStyle.entries.last()) {
                IosMenuSeparator(colors)
            }
        }
    }
}

@Composable
internal fun SoundStyleBitPerfectWarning(
    onBack: () -> Unit,
    onDisable: () -> Unit,
) {
    val colors = iosMenuColors()
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.sound_style_bit_perfect_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.label,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp),
        )
        Text(
            text = stringResource(R.string.sound_style_bit_perfect_message),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryLabel,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp),
        )
        IosMenuSeparator(colors)
        IosMenuRow(
            label = stringResource(R.string.sound_style_bit_perfect_disable),
            icon = SfIcons.Warning,
            onClick = onDisable,
            iconTint = MaterialTheme.colorScheme.primary,
        )
        IosMenuSeparator(colors)
        IosMenuRow(
            label = stringResource(R.string.sound_style_bit_perfect_back),
            icon = SfIcons.Close,
            onClick = onBack,
        )
    }
}

private fun SoundStyle.titleRes(): Int = when (this) {
    SoundStyle.NORMAL -> R.string.sound_style_normal
    SoundStyle.SPED_UP -> R.string.sound_style_sped_up
    SoundStyle.SLOWED_REVERB -> R.string.sound_style_slowed_reverb
    SoundStyle.NIGHTCORE -> R.string.sound_style_nightcore
    SoundStyle.LOFI -> R.string.sound_style_lofi
    SoundStyle.EIGHT_D -> R.string.sound_style_8d
    SoundStyle.CONCERT -> R.string.sound_style_concert
}

private fun SoundStyle.subtitleRes(): Int = when (this) {
    SoundStyle.NORMAL -> R.string.sound_style_normal_sub
    SoundStyle.SPED_UP -> R.string.sound_style_sped_up_sub
    SoundStyle.SLOWED_REVERB -> R.string.sound_style_slowed_reverb_sub
    SoundStyle.NIGHTCORE -> R.string.sound_style_nightcore_sub
    SoundStyle.LOFI -> R.string.sound_style_lofi_sub
    SoundStyle.EIGHT_D -> R.string.sound_style_8d_sub
    SoundStyle.CONCERT -> R.string.sound_style_concert_sub
}

@Composable
private fun Modifier.clickableNoRippleCompat(onClick: () -> Unit): Modifier {
    val interaction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    return this.clickable(
        interactionSource = interaction,
        indication = null,
        onClick = onClick,
    )
}
