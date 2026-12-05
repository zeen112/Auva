package com.music.bitchord.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.ambience.AmbienceSound
import com.music.bitchord.data.ambience.FocusSession
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import java.util.Locale

/**
 * Mode Suasana: the track already playing, an ambient loop under it,
 * and a focus timer that ends both together.
 *
 * The session itself lives in [FocusSession] — this screen only picks
 * the sound, the volume and the duration, and shows the countdown.
 * Picking a sound or moving the volume mid-session applies live; the
 * duration is fixed once a session starts, because it arms the sleep
 * timer that stops the music.
 */
@Composable
fun SuasanaScreen(
    currentSong: Song?,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val sessionActive by FocusSession.active.collectAsStateWithLifecycle()
    val sessionSound by FocusSession.sound.collectAsStateWithLifecycle()
    val sessionVolume by FocusSession.volume.collectAsStateWithLifecycle()
    val sessionMinutes by FocusSession.durationMinutes.collectAsStateWithLifecycle()
    val remainingMs by FocusSession.remainingMs.collectAsStateWithLifecycle()
    val lastSound by AppSettings.suasanaAmbience.collectAsStateWithLifecycle()
    val lastVolume by AppSettings.suasanaVolume.collectAsStateWithLifecycle()
    val lastMinutes by AppSettings.suasanaMinutes.collectAsStateWithLifecycle()

    // The pending picks while idle; the live session values while running.
    var pickedSound by remember { mutableStateOf(lastSound) }
    var pickedVolume by remember { mutableStateOf(lastVolume) }
    var pickedMinutes by remember { mutableStateOf(lastMinutes) }
    val shownSound = if (sessionActive) sessionSound else pickedSound
    val shownVolume = if (sessionActive) sessionVolume else pickedVolume
    val shownMinutes = if (sessionActive) sessionMinutes else pickedMinutes

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.NightsStay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = stringResource(R.string.suasana),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.suasana_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // The music the session pairs with. Suasana never picks a track
        // itself — it layers ambience under whatever is already playing.
        if (currentSong != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = currentSong.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = currentSong.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                        Text(
                            text = currentSong.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = onPlayPause) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.suasana_no_song),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = stringResource(R.string.suasana_ambient_sound),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        AMBIENCE_UI.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { ui ->
                    val selected = shownSound == ui.sound
                    Card(
                        onClick = {
                            if (sessionActive) FocusSession.setSound(ui.sound)
                            else pickedSound = ui.sound
                        },
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        ),
                        border = if (selected) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = ui.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(ui.name),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(ui.description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.suasana_volume),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(shownVolume * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = shownVolume,
            onValueChange = {
                if (sessionActive) FocusSession.setVolume(it) else pickedVolume = it
            },
            valueRange = 0f..1f,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.suasana_duration),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (FocusSession.PRESETS.map { it as Int? } + null).forEach { minutes ->
                FilterChip(
                    selected = shownMinutes == minutes,
                    enabled = !sessionActive,
                    onClick = { pickedMinutes = minutes },
                    label = {
                        Text(
                            text = if (minutes == null) {
                                stringResource(R.string.suasana_no_timer)
                            } else {
                                stringResource(R.string.suasana_minutes, minutes)
                            },
                        )
                    },
                )
            }
        }

        if (sessionActive) {
            // The countdown, or the open-ended state when no timer was set.
            Text(
                text = remainingMs?.let { formatRemaining(it) }
                    ?: stringResource(R.string.suasana_no_timer),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Text(
                text = stringResource(R.string.suasana_active_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            OutlinedButton(
                onClick = { FocusSession.stop() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.suasana_stop))
            }
        } else {
            Button(
                onClick = { FocusSession.start(pickedSound, pickedVolume, pickedMinutes) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.suasana_start))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private data class AmbienceUi(
    val sound: AmbienceSound,
    val icon: ImageVector,
    @StringRes val name: Int,
    @StringRes val description: Int,
)

private val AMBIENCE_UI = listOf(
    AmbienceUi(
        AmbienceSound.RAIN,
        Icons.Rounded.WaterDrop,
        R.string.suasana_sound_rain,
        R.string.suasana_sound_rain_desc,
    ),
    AmbienceUi(
        AmbienceSound.WAVES,
        Icons.Rounded.Waves,
        R.string.suasana_sound_waves,
        R.string.suasana_sound_waves_desc,
    ),
    AmbienceUi(
        AmbienceSound.FOREST,
        Icons.Rounded.Park,
        R.string.suasana_sound_forest,
        R.string.suasana_sound_forest_desc,
    ),
    AmbienceUi(
        AmbienceSound.FIRE,
        Icons.Rounded.Whatshot,
        R.string.suasana_sound_fire,
        R.string.suasana_sound_fire_desc,
    ),
)

private fun formatRemaining(ms: Long): String {
    val totalSeconds = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}
