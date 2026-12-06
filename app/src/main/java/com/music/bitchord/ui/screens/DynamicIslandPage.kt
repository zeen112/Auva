package com.music.bitchord.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DynamicIslandPosition
import com.music.bitchord.data.settings.DynamicIslandPreset
import com.music.bitchord.island.IslandAccessibilityService
import com.music.bitchord.island.IslandWidget
import com.music.bitchord.island.IslandWidgets
import com.music.bitchord.island.MomentMarkers
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import kotlin.math.roundToInt

@Composable
fun DynamicIslandPage(onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Dynamic Island",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                    }
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    LiveIslandWidget()
                    IslandSettingsWidget()
                    IdleWidgetsWidget()
                    MomentMarkersWidget()
                    PermissionWidget()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun LiveIslandWidget() {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song
    val duration = player.durationMs
    val position = player.position.positionMs
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    WidgetCard(title = "Live") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = song?.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = song?.title ?: "Belum ada lagu",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = song?.artist ?: "Putar lagu untuk melihat island",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Text(
            text = "${formatTime(position)} / ${formatTime(duration)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { controller?.seekToPreviousMediaItem() }, enabled = player.hasPrevious) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Sebelumnya")
            }
            IconButton(onClick = { if (player.isPlaying) controller?.pause() else controller?.play() }) {
                Icon(
                    if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (player.isPlaying) "Jeda" else "Putar",
                )
            }
            IconButton(onClick = { controller?.seekToNextMediaItem() }, enabled = player.hasNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Berikutnya")
            }
        }
        Slider(
            value = progress,
            onValueChange = { controller?.seekTo((it * duration).toLong()) },
        )
    }
}

@Composable
private fun IslandSettingsWidget() {
    val preset by AppSettings.dynamicIslandPreset.collectAsState()
    val position by AppSettings.dynamicIslandPosition.collectAsState()
    val size by AppSettings.dynamicIslandSize.collectAsState()
    val radius by AppSettings.dynamicIslandCornerRadius.collectAsState()
    val opacity by AppSettings.dynamicIslandOpacity.collectAsState()
    val accent by AppSettings.dynamicIslandAccent.collectAsState()

    WidgetCard(title = "Tampilan island") {
        Text("Preset", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DynamicIslandPreset.entries.forEach { option ->
                ChoiceChip(
                    label = option.name.lowercase().replaceFirstChar { it.uppercase() },
                    selected = option == preset,
                    onClick = { AppSettings.setDynamicIslandPreset(option) },
                )
            }
        }
        Text("Posisi", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DynamicIslandPosition.entries.forEach { option ->
                ChoiceChip(
                    label = when (option) {
                        DynamicIslandPosition.TOP_LEFT -> "Kiri"
                        DynamicIslandPosition.TOP_CENTER -> "Tengah"
                        DynamicIslandPosition.TOP_RIGHT -> "Kanan"
                    },
                    selected = option == position,
                    onClick = { AppSettings.setDynamicIslandPosition(option) },
                )
            }
        }
        SliderRow("Ukuran", "${(size * 100).roundToInt()}%", size, 0.8f..1.3f) {
            AppSettings.setDynamicIslandSize(it)
        }
        SliderRow("Radius", "$radius dp", radius.toFloat(), 0f..32f) {
            AppSettings.setDynamicIslandCornerRadius(it.roundToInt())
        }
        SliderRow("Opasitas", "${(opacity * 100).roundToInt()}%", opacity, 0.5f..1f) {
            AppSettings.setDynamicIslandOpacity(it)
        }
        Text("Warna aksen", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            (listOf(0) + listOf(
                0xFFF5F4F0.toInt(),
                0xFFFFB020.toInt(),
                0xFF00E5A0.toInt(),
                0xFF6CB8FF.toInt(),
                0xFFB388FF.toInt(),
                0xFFFF7A90.toInt(),
            )).forEach { argb ->
                Box(
                    Modifier
                        .size(26.dp)
                        .background(
                            if (argb == 0) MaterialTheme.colorScheme.primary else Color(argb),
                            CircleShape,
                        )
                        .clickable { AppSettings.setDynamicIslandAccent(argb) }
                        .then(
                            if (argb == accent) {
                                Modifier.background(Color.White.copy(alpha = 0.25f), CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun IdleWidgetsWidget() {
    val active by IslandWidgets.active.collectAsState()
    val timerRunning by IslandWidgets.timerRunning.collectAsState()
    val stopwatchRunning by IslandWidgets.stopwatchRunning.collectAsState()
    WidgetCard(title = "Widget saat tidak ada lagu") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandWidget.entries.forEach { widget ->
                ChoiceChip(
                    label = widget.name.lowercase().replaceFirstChar { it.uppercase() },
                    selected = widget == active,
                    onClick = { IslandWidgets.select(widget) },
                )
            }
        }
        Text(
            text = when (active) {
                IslandWidget.MUSIC -> "Menampilkan nama aplikasi."
                IslandWidget.TIMER -> "Timer: ${formatTime(IslandWidgets.timerRemainingMs())}"
                IslandWidget.STOPWATCH -> "Stopwatch: ${formatTime(IslandWidgets.stopwatchMs())}"
                IslandWidget.BATTERY -> "Menampilkan baterai perangkat."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (active) {
            IslandWidget.TIMER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(if (timerRunning) "Jeda" else "Mulai", timerRunning) {
                    if (timerRunning) IslandWidgets.pauseTimer() else IslandWidgets.resumeTimer()
                }
                ChoiceChip("+1 menit", false) { IslandWidgets.addTimerMinute() }
                ChoiceChip("Reset", false) { IslandWidgets.resetTimer() }
            }
            IslandWidget.STOPWATCH -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(if (stopwatchRunning) "Jeda" else "Mulai", stopwatchRunning) {
                    if (stopwatchRunning) IslandWidgets.pauseStopwatch() else IslandWidgets.startStopwatch()
                }
                ChoiceChip("Reset", false) { IslandWidgets.resetStopwatch() }
            }
            else -> Unit
        }
    }
}

@Composable
private fun MomentMarkersWidget() {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song
    val context = LocalContext.current
    val songId = song?.let { it.videoId.ifBlank { it.title } }
    var markers by remember(songId) {
        mutableStateOf(songId?.let { MomentMarkers.list(context, it) } ?: emptyList())
    }

    WidgetCard(title = "Penanda momen") {
        Text(
            text = song?.let { "Lagu: ${it.title}" } ?: "Putar lagu dulu untuk menyimpan penanda.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (songId != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("Tandai posisi ini", false) {
                    MomentMarkers.add(context, songId, player.position.positionMs)
                    markers = MomentMarkers.list(context, songId)
                }
            }
        }
        markers.forEach { marker ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        controller?.seekTo(marker)
                    }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatTime(marker), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Text(
                    "Hapus",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable {
                            if (songId != null) {
                                MomentMarkers.remove(context, songId, marker)
                                markers = MomentMarkers.list(context, songId)
                            }
                        }
                        .padding(4.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionWidget() {
    val context = LocalContext.current
    WidgetCard(title = "Izin") {
        Text(
            text = if (IslandAccessibilityService.isEnabled(context)) {
                "Aksesibilitas aktif: island bisa tampil di atas panel notifikasi."
            } else {
                "Aktifkan aksesibilitas agar island tidak tertimpa panel notifikasi dan tampil di atas semua aplikasi."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("Izin aksesibilitas", false) {
                IslandAccessibilityService.openAccessibilitySettings(context)
            }
            ChoiceChip("Izin overlay", false) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        content()
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(90.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(valueText, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000).toInt()
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
