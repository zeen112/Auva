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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.music.bitchord.island.DynamicIsland
import com.music.bitchord.island.IslandAccessibilityService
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
                    IslandPreview()
                    IslandSettingsWidget()
                    PermissionWidget()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun IslandPreview() {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song
    val duration = player.durationMs
    val position = player.position.positionMs
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    WidgetCard(title = "Pratinjau") {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = song?.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Text(
                text = song?.title ?: "Auva",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF5F4F0),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                listOf(8f, 14f, 10f, 16f).forEach { bar ->
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(bar.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (song != null) {
                "${song.artist} · ${formatTime(position)} / ${formatTime(duration)}"
            } else {
                "Belum ada lagu diputar."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
            text = "Hanya pratinjau. Kontrol pemutaran ada di pemutar utama.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val offsetX by AppSettings.dynamicIslandOffsetX.collectAsState()
    val offsetY by AppSettings.dynamicIslandOffsetY.collectAsState()

    WidgetCard(title = "Tampilan island") {
        Text("Preset", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DynamicIslandPreset.entries.forEach { option ->
                ChoiceChip(
                    label = when (option) {
                        DynamicIslandPreset.COMPACT -> "Standar"
                        DynamicIslandPreset.LIQUID_GLASS -> "Liquid"
                        DynamicIslandPreset.FROSTED_GLASS -> "Frosted"
                    },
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
        Text("Model", style = MaterialTheme.typography.labelMedium)
        val shapeMode by AppSettings.islandShapeMode.collectAsState()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.music.bitchord.data.settings.IslandShapeMode.entries.forEach { option ->
                ChoiceChip(option.label, shapeMode == option) {
                    AppSettings.setIslandShapeMode(option)
                }
            }
        }
        Text("Posisi manual (joystick)", style = MaterialTheme.typography.labelMedium)
        SliderRow("Geser X", "$offsetX dp", offsetX.toFloat(), -120f..120f) {
            AppSettings.setDynamicIslandOffsetX(it.roundToInt())
        }
        SliderRow("Geser Y", "$offsetY dp", offsetY.toFloat(), -80f..160f) {
            AppSettings.setDynamicIslandOffsetY(it.roundToInt())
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
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surface)
                .clickable { AppSettings.resetIslandSettings() }
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Text(
                "Atur ulang ke bawaan",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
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
        val host by AppSettings.islandHost.collectAsState()
        val usingAccessibility = host == com.music.bitchord.data.settings.IslandHost.ACCESSIBILITY
        // One control instead of two chips: the title states what is in use,
        // the switch moves between them (left overlay, right accessibility).
        Text(
            text = "Tampilan Dynamic Island memakai: " +
                if (usingAccessibility) "aksesibilitas" else "overlay",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Overlay",
                style = MaterialTheme.typography.bodySmall,
                color = if (usingAccessibility) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            com.music.bitchord.ui.components.IosSwitch(
                checked = usingAccessibility,
                onCheckedChange = { useAccessibility ->
                    AppSettings.setIslandHost(
                        if (useAccessibility) {
                            com.music.bitchord.data.settings.IslandHost.ACCESSIBILITY
                        } else {
                            com.music.bitchord.data.settings.IslandHost.OVERLAY
                        },
                    )
                    DynamicIsland.sync(context)
                    // Chosen but not granted: take the user straight there
                    // instead of leaving a switch that silently does nothing.
                    if (useAccessibility && !IslandAccessibilityService.isEnabled(context)) {
                        IslandAccessibilityService.openAccessibilitySettings(context)
                    }
                },
            )
            Text(
                "Aksesibilitas",
                style = MaterialTheme.typography.bodySmall,
                color = if (usingAccessibility) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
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
