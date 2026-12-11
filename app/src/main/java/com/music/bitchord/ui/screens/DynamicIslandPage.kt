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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
    val preset by AppSettings.dynamicIslandPreset.collectAsState()
    val accentArgb by AppSettings.dynamicIslandAccent.collectAsState()
    val accent = if (accentArgb != 0) Color(accentArgb) else MaterialTheme.colorScheme.primary
    val lyricsShown by AppSettings.islandLyricsShown.collectAsState()
    val controlsEnabled = controller != null

    WidgetCard(title = "Pratinjau (real-time)") {
        Text("Di layar", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        // Mini pill
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF121212))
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
                            .background(accent, RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Kartu diperluas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        // Expanded card preview (real-time)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF121212))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = song?.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        text = song?.title ?: "Judul lagu",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF5F4F0),
                    )
                    Text(
                        text = song?.artist ?: "Artis",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFF5F4F0).copy(alpha = 0.72f),
                    )
                }
            }
            Text(
                text = when {
                    !lyricsShown -> "Lirik disembunyikan"
                    song != null -> "♪ Lirik sedang menyanyi (pratinjau)"
                    else -> "Tidak ada lirik"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFF5F4F0).copy(alpha = 0.85f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = formatTime(position),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF5F4F0).copy(alpha = 0.62f),
                    modifier = Modifier.width(40.dp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent),
                    )
                }
                Text(
                    text = "-" + formatTime((duration - position).coerceAtLeast(0L)),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF5F4F0).copy(alpha = 0.62f),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { controller?.seekToPreviousMediaItem() },
                    enabled = controlsEnabled,
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Sebelumnya",
                        tint = Color(0xFFF5F4F0).copy(alpha = if (controlsEnabled) 1f else 0.38f),
                    )
                }
                IconButton(
                    onClick = { if (player.isPlaying) controller?.pause() else controller?.play() },
                    enabled = controlsEnabled,
                ) {
                    Icon(
                        if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Putar/Jeda",
                        tint = Color(0xFFF5F4F0).copy(alpha = if (controlsEnabled) 1f else 0.38f),
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(
                    onClick = { controller?.seekToNextMediaItem() },
                    enabled = controlsEnabled,
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Berikutnya",
                        tint = Color(0xFFF5F4F0).copy(alpha = if (controlsEnabled) 1f else 0.38f),
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (lyricsShown) Color.White.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.10f),
                        )
                        .clickable { AppSettings.setIslandLyricsShown(!lyricsShown) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        "Lirik",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF5F4F0).copy(alpha = if (lyricsShown) 1f else 0.7f),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Pratinjau memakai data lagu yang sedang diputar (real-time).",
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
    val textColor by AppSettings.dynamicIslandTextColor.collectAsState()
    val edgeThickness by AppSettings.dynamicIslandEdgeThickness.collectAsState()
    val edgeColor by AppSettings.dynamicIslandEdgeColor.collectAsState()
    val glowEnabled by AppSettings.dynamicIslandGlowEnabled.collectAsState()
    val glowIntensity by AppSettings.dynamicIslandGlowIntensity.collectAsState()
    val glowColor by AppSettings.dynamicIslandGlowColor.collectAsState()
    val artShape by AppSettings.dynamicIslandArtShape.collectAsState()
    val offsetX by AppSettings.dynamicIslandOffsetX.collectAsState()
    val offsetY by AppSettings.dynamicIslandOffsetY.collectAsState()
    val shapeMode by AppSettings.islandShapeMode.collectAsState()
    var presetMenuExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsSection(title = "TAMPILAN") {
            SettingsRowLabel("Gaya")
            Box(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { presetMenuExpanded = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = presetLabel(preset),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = presetMenuExpanded,
                    onDismissRequest = { presetMenuExpanded = false },
                ) {
                    DynamicIslandPreset.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = presetLabel(option),
                                    fontWeight = if (option == preset) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                AppSettings.setDynamicIslandPreset(option)
                                presetMenuExpanded = false
                            },
                        )
                    }
                }
            }
            SliderRow("Kelengkungan sudut", "$radius dp", radius.toFloat(), 0f..32f) {
                AppSettings.setDynamicIslandCornerRadius(it.roundToInt())
            }
            SliderRow("Opasitas", "${(opacity * 100).roundToInt()}%", opacity, 0.5f..1f) {
                AppSettings.setDynamicIslandOpacity(it)
            }
            ColorRow("Warna teks", textColor) { c -> AppSettings.setDynamicIslandTextColor(c) }
            ColorRow("Warna aksen", accent) { c -> AppSettings.setDynamicIslandAccent(c) }
            SliderRow("Tebal garis tepi", "$edgeThickness dp", edgeThickness.toFloat(), 0f..6f) {
                AppSettings.setDynamicIslandEdgeThickness(it.roundToInt())
            }
            ColorRow("Warna garis tepi", edgeColor) { c -> AppSettings.setDynamicIslandEdgeColor(c) }
            ToggleRow("Pendar", glowEnabled) { AppSettings.setDynamicIslandGlowEnabled(it) }
            if (glowEnabled) {
                SliderRow("Intensitas pendar", "${(glowIntensity * 100).roundToInt()}%", glowIntensity, 0f..1f) {
                    AppSettings.setDynamicIslandGlowIntensity(it)
                }
                ColorRow("Warna pendar", glowColor) { c -> AppSettings.setDynamicIslandGlowColor(c) }
            }
            SettingsRowLabel("Bentuk sampul")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("Persegi", artShape == 0) { AppSettings.setDynamicIslandArtShape(0) }
                ChoiceChip("Lingkaran", artShape == 1) { AppSettings.setDynamicIslandArtShape(1) }
            }
        }

        SettingsSection(title = "KEPADATAN TINGKAH") {
            SettingsRowLabel("Model")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.music.bitchord.data.settings.IslandShapeMode.entries.forEach { option ->
                    ChoiceChip(option.label, shapeMode == option) {
                        AppSettings.setIslandShapeMode(option)
                    }
                }
            }
            SliderRow("Lebar (skala)", "${(size * 100).roundToInt()}%", size, 0.8f..1.3f) {
                AppSettings.setDynamicIslandSize(it)
            }
            SliderRow("Posisi X", "$offsetX dp", offsetX.toFloat(), -160f..160f) {
                AppSettings.setDynamicIslandOffsetX(it.roundToInt())
            }
            SliderRow("Posisi Y", "$offsetY dp", offsetY.toFloat(), -80f..120f) {
                AppSettings.setDynamicIslandOffsetY(it.roundToInt())
            }
            SettingsRowLabel("Posisi")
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
        }

        SettingsSection(title = "POSISI DAN UKURAN") {
            Text(
                "Atur via Posisi + geser X/Y di atas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { AppSettings.resetIslandSettings() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Atur ulang ke bawaan", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun presetLabel(p: DynamicIslandPreset): String = when (p) {
    DynamicIslandPreset.KLASIK -> "Klasik"
    DynamicIslandPreset.KACA -> "Kaca"
    DynamicIslandPreset.WARNA_SAMPUL -> "Warna sampul"
    DynamicIslandPreset.TERANG -> "Terang"
    DynamicIslandPreset.KACA_CAIR -> "Kaca cair"
    DynamicIslandPreset.WARNA_SENDIRI -> "Warna sendiri"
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
private fun ChoiceChipFull(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        content()
    }
}

@Composable
private fun SettingsRowLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        com.music.bitchord.ui.components.IosSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ColorRow(label: String, argb: Int, onPick: (Int) -> Unit) {
    val options = listOf(
        0 to "Auto",
        0xFFF5F4F0.toInt() to "Putih",
        0xFF111111.toInt() to "Hitam",
        0xFFFFB020.toInt() to "Kuning",
        0xFF00E5A0.toInt() to "Hijau",
        0xFF6CB8FF.toInt() to "Biru",
        0xFFB388FF.toInt() to "Ungu",
        0xFFFF7A90.toInt() to "Merah muda",
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.take(4).forEach { (v, _) ->
                ColorDot(selected = argb == v, color = if (v == 0) MaterialTheme.colorScheme.primary else Color(v)) {
                    onPick(v)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.drop(4).forEach { (v, _) ->
                ColorDot(selected = argb == v, color = if (v == 0) MaterialTheme.colorScheme.primary else Color(v)) {
                    onPick(v)
                }
            }
        }
    }
}

@Composable
private fun ColorDot(selected: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick)
            .then(if (selected) Modifier.background(Color.White.copy(alpha = 0.25f), CircleShape) else Modifier),
    )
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
