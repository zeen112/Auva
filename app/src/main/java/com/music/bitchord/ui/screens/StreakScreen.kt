package com.music.bitchord.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
    val summary by produceState<ReplaySummary?>(null) {
        value = runCatching { ListeningStats.summary(ReplayPeriod.ALL_TIME) }.getOrNull()
    }

    fun share() {
        scope.launch {
            runCatching {
                val bitmap = layer.toImageBitmap().asAndroidBitmap()
                shareStreak(context, bitmap, streak.current)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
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

        Spacer(Modifier.height(22.dp))
        val stats = summary
        if (stats == null) {
            Text("Memuat kebiasaan dengar…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            if (stats.topTracks.isNotEmpty()) {
                Text("Lagu yang sering diputar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                stats.topTracks.take(8).forEachIndexed { index, item ->
                    StreakTrackRow(index + 1, item.track.title, item.track.artist, item.track.thumbnailUrl, item.playCount)
                }
                Spacer(Modifier.height(18.dp))
            }
            if (stats.topPlaylists.isNotEmpty()) {
                Text("Playlist yang sering diputar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                stats.topPlaylists.take(6).forEachIndexed { index, item ->
                    StreakTrackRow(index + 1, item.playlist.name, "${item.playCount}x diputar", null, item.playCount)
                }
                Spacer(Modifier.height(18.dp))
            }
            if (stats.topArtists.isNotEmpty()) {
                Text("Artis yang sering diputar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                stats.topArtists.take(8).forEachIndexed { index, item ->
                    StreakTrackRow(index + 1, item.artist.name, "${item.playCount}x diputar", item.artist.thumbnailUrl, item.playCount)
                }
            }
        }
        Spacer(Modifier.height(36.dp))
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

/** One row of a most-played list. */
private data class ChartItem(
    val title: String,
    val subtitle: String?,
    val art: String?,
    val plays: Int,
)

/**
 * What the listener keeps coming back to: their most played songs, artists and
 * albums. Read from the same stored history as Replay, all-time, so the page
 * says something about them even on a day the streak itself is broken.
 */
@Composable
private fun MostPlayed(summary: ReplaySummary?) {
    Text(
        text = "Sering diputar",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        text = "Dari riwayat mendengarkan di perangkat ini.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    if (summary == null) {
        Text(
            text = "Menghitung riwayat…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val songs = summary.songs.take(3).map {
        ChartItem(it.song.title, it.song.artist, it.song.thumbnailUrl, it.plays)
    }
    val artists = summary.artists.take(3).map {
        ChartItem(it.title, null, it.artworkUrl, it.plays)
    }
    val albums = summary.albums.take(3).map {
        ChartItem(it.title, it.subtitle, it.artworkUrl, it.plays)
    }
    if (songs.isEmpty() && artists.isEmpty() && albums.isEmpty()) {
        Text(
            text = "Belum ada riwayat mendengarkan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    ChartCard("Lagu tersering", songs)
    ChartCard("Artis tersering", artists, circular = true)
    ChartCard("Album tersering", albums)
}

@Composable
private fun ChartCard(title: String, items: List<ChartItem>, circular: Boolean = false) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = item.art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(if (circular) CircleShape else RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surface),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.subtitle?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${item.plays}×",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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


@Composable
private fun StreakTrackRow(rank: Int, title: String, subtitle: String, art: String?, plays: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp),
        )
        if (!art.isNullOrBlank()) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${plays}x", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
