package com.music.bitchord.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.data.stats.StreakStatus
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_logo
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.StreakFlame
import com.music.bitchord.ui.components.StreakTier
import com.music.bitchord.ui.components.streakTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import java.io.File
import java.io.FileOutputStream

/**
 * The listening streak: the card from the statistics page, the flame tiers
 * behind the info button, and the shareable card under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreakScreen(
    streak: StreakStatus,
    contentPadding: PaddingValues,
    onOpenReplay: () -> Unit = {},
    onPlaySong: (Song) -> Unit = {},
    onPlayAll: (List<Song>) -> Unit = {},
    onOpenArtist: (String?, String) -> Unit = { _, _ -> },
    onOpenAlbum: (String?, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onOpenPlaylist: (String?, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val tier = streakTier(streak.current)
    val next = StreakTier.entries.firstOrNull { it.minDays > streak.current }
    val progress = if (next == null) 1f else (streak.current.toFloat() / next.minDays).coerceIn(0f, 1f)
    var showTiers by remember { mutableStateOf(false) }
    val showOnHome by AppSettings.showStreakOnHome.collectAsStateWithLifecycle()
    // The most played songs, artists and albums, from the same history the
    // Replay reads. Loaded once per visit; the screen is a summary, not a chart.
    var period by remember { mutableStateOf(ReplayPeriod.ALL_TIME) }
    val summary by produceState<ReplaySummary?>(null, period) {
        value = runCatching { ListeningStats.summary(period) }.getOrNull()
    }

    fun share() {
        scope.launch {
            val shared = runCatching {
                val bitmap = layer.toImageBitmap().asAndroidBitmap()
                shareStreak(context, bitmap, streak.current)
                true
            }.getOrDefault(false)
            if (!shared) {
                runCatching {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Streak mendengarkan Auva: ${streak.current} hari berturut-turut!",
                                )
                            },
                            "Bagikan streak",
                        ),
                    )
                }
            }
        }
    }

    Box(modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        Card(
            onClick = onOpenReplay,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Recap kamu ${java.time.LocalDate.now().year}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Lagu dan artis teratas kamu",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StreakFlame(streakDays = streak.current, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = tier.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = streak.current.toString(),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "hari berturut-turut",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                        }
                    }
                    Column {
                        IconButton(onClick = ::share) {
                            Icon(Icons.Rounded.IosShare, contentDescription = "Bagikan")
                        }
                        IconButton(onClick = { showTiers = true }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Jenis api streak")
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (next == null) {
                        "Level tertinggi sudah terbuka"
                    } else {
                        "${next.label} · ${next.minDays - streak.current} hari lagi"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(tier.outer),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StreakStat("Terpanjang", streak.longest, Modifier.weight(1f))
                    StreakStat("Total hari", streak.totalDays, Modifier.weight(1f))
                    StreakStat("Saat ini", streak.current, Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Streak di Beranda",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    IosSwitch(
                        checked = showOnHome,
                        onCheckedChange = AppSettings::setShowStreakOnHome,
                    )
                }
            }
        }

        val stats = summary
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StreakPeriodChip("1 minggu", period == ReplayPeriod.THIS_WEEK) { period = ReplayPeriod.THIS_WEEK }
            StreakPeriodChip("1 bulan", period == ReplayPeriod.THIS_MONTH) { period = ReplayPeriod.THIS_MONTH }
            StreakPeriodChip("Tahun ini", period == ReplayPeriod.THIS_YEAR) { period = ReplayPeriod.THIS_YEAR }
            StreakPeriodChip("Semua", period == ReplayPeriod.ALL_TIME) { period = ReplayPeriod.ALL_TIME }
        }
        Spacer(Modifier.height(20.dp))
        if (stats == null) {
            Text("Memuat kebiasaan dengar…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            if (stats.playlists.isNotEmpty()) {
                StreakSectionHeader("${stats.distinctPlaylists} playlist")
                stats.playlists.take(9).withIndex().toList().chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { ranked ->
                            val item = ranked.value
                            StreakGridItem(
                                rank = ranked.index + 1,
                                title = item.title,
                                caption = "${item.plays} kali • ${formatListened(item.ms)}",
                                art = item.artworkUrl,
                                wide = false,
                                showPlayBadge = false,
                                modifier = Modifier.weight(1f),
                            ) { onOpenPlaylist(item.browseId, item.title) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
            if (stats.songs.isNotEmpty()) {
                StreakSectionHeader(
                    title = "${stats.distinctSongs} lagu",
                    actionLabel = "Putar semua",
                    onAction = { onPlayAll(stats.songs.map { it.song }) },
                )
                stats.songs.take(9).withIndex().toList().chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { ranked ->
                            val item = ranked.value
                            StreakGridItem(
                                rank = ranked.index + 1,
                                title = item.song.title,
                                caption = "${item.plays} kali • ${formatListened(item.ms)}",
                                art = item.song.thumbnailUrl,
                                wide = false,
                                showPlayBadge = ranked.index == 0,
                                modifier = Modifier.weight(1f),
                            ) { onPlaySong(item.song) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
            if (stats.artists.isNotEmpty()) {
                StreakSectionHeader("${stats.distinctArtists} artis")
                stats.artists.take(9).withIndex().toList().chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { ranked ->
                            val item = ranked.value
                            StreakGridItem(
                                rank = ranked.index + 1,
                                title = item.title,
                                caption = "${item.plays} kali • ${formatListened(item.ms)}",
                                art = item.artworkUrl,
                                wide = true,
                                showPlayBadge = false,
                                modifier = Modifier.weight(1f),
                            ) { onOpenArtist(item.browseId, item.title) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
            if (stats.albums.isNotEmpty()) {
                StreakSectionHeader("${stats.distinctAlbums} album")
                stats.albums.take(9).withIndex().toList().chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { ranked ->
                            val item = ranked.value
                            StreakGridItem(
                                rank = ranked.index + 1,
                                title = item.title,
                                caption = "${item.plays} kali • ${formatListened(item.ms)}",
                                art = item.artworkUrl,
                                wide = false,
                                showPlayBadge = false,
                                modifier = Modifier.weight(1f),
                            ) { onOpenAlbum(item.browseId, item.title, item.subtitle, item.artworkUrl) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
            if (stats.songs.isEmpty() && stats.artists.isEmpty() && stats.albums.isEmpty() && stats.playlists.isEmpty()) {
                Text(
                    "Belum ada riwayat mendengarkan di periode ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(36.dp))
    }

    // The share card, composed off-screen at a fixed size so the share
    // button captures a real picture instead of an empty layer.
    Box(
        Modifier
            .offset { IntOffset(100000, 0) }
            .size(360.dp, 640.dp)
            .drawWithContent {
                with(layer) { record { this@drawWithContent.drawContent() } }
                drawLayer(layer)
            },
    ) {
        StreakShareCard(streak, tier, next)
    }
    }

    if (showTiers) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTiers = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = "Gaya api",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Makin lama streak kamu, makin panas apinya.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                StreakTier.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { option ->
                            StreakTierCard(
                                option = option,
                                currentDays = streak.current,
                                currentTier = tier,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StreakStat(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StreakTierCard(
    option: StreakTier,
    currentDays: Int,
    currentTier: StreakTier,
    modifier: Modifier = Modifier,
) {
    val unlocked = currentDays >= option.minDays
    val isCurrent = option == currentTier
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isCurrent) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(20.dp))
                } else {
                    Modifier
                },
            )
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StreakFlame(streakDays = option.minDays, size = 62.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = option.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "${option.minDays} hari",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                isCurrent -> {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Kamu di sini",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                unlocked -> {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Terbuka",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                else -> {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${option.minDays - currentDays} hari lagi",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}


/** The shareable card: dark glow, one flame, one number, the tiers, Auva. */
@Composable
private fun StreakShareCard(streak: StreakStatus, tier: StreakTier, next: StreakTier?) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF3A1C08),
                        Color(0xFF170C06),
                        Color(0xFF0A0705),
                    ),
                    center = androidx.compose.ui.geometry.Offset(0.5f, 0.38f),
                    radius = 900f,
                ),
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "STREAK MENDENGARKAN",
                color = Color(0xFFB8B0A8),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, Color(0xFFFFB347), RoundedCornerShape(50))
                    .background(Color(0xFF5A2E08).copy(alpha = 0.55f))
                    .padding(horizontal = 18.dp, vertical = 7.dp),
            ) {
                Text(
                    text = tier.label,
                    color = Color(0xFFFFC766),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            StreakFlame(streakDays = streak.current, size = 150.dp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = streak.current.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 104.sp,
                    fontWeight = FontWeight.ExtraBold,
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFFFF6DB), Color(0xFFFFB347)),
                    ),
                ),
            )
            Text(
                text = "hari berturut-turut",
                color = Color(0xFFD8CFC4),
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShareStat("TERPANJANG", streak.longest, Modifier.weight(1f))
                ShareStat("HARI MENDENGARKAN", streak.current, Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StreakTier.entries.forEach { option ->
                    val isCurrentTier = option == tier
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .then(
                                if (isCurrentTier) {
                                    Modifier.border(1.5.dp, Color.White, CircleShape)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        StreakFlame(
                            streakDays = if (streak.current >= option.minDays) option.minDays else 0,
                            size = if (isCurrentTier) 20.dp else 17.dp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (next == null) {
                    "Level tertinggi sudah terbuka"
                } else {
                    "${next.label} · ${next.minDays - streak.current} hari lagi"
                },
                color = Color(0xFFD8CFC4),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Auva",
                    color = Color(0xFFF5F4F0),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ShareStat(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = Color(0xFFB8B0A8),
            fontSize = 10.sp,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value.toString(),
            color = Color(0xFFF5F4F0),
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun StreakPeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.background
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun StreakSectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
    Spacer(Modifier.height(10.dp))
}

/** One ranked cell of a most-played grid: art, "1. Title", plays • duration. */
@Composable
private fun StreakGridItem(
    rank: Int,
    title: String,
    caption: String,
    art: String?,
    wide: Boolean,
    showPlayBadge: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick)) {
        Box {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (wide) 16f / 9f else 1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (showPlayBadge) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "$rank. $title",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "37 mnt" / "1j 18 mnt" — how a chart row wears its total listening time. */
private fun formatListened(ms: Long): String {
    val totalMinutes = ms / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}j $minutes mnt" else "$minutes mnt"
}

private suspend fun shareStreak(context: Context, bitmap: Bitmap, days: Int) =
    withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(folder, "Auva-streak-$days.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        withContext(Dispatchers.Main) {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Bagikan streak",
                ),
            )
        }
    }
