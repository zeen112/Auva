package com.music.bitchord.ui.screens

import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.memory.MemoryCard
import com.music.bitchord.data.memory.MemoryCardStore
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.icons.SfIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.absoluteValue

@Composable
fun MemoryCardsScreen(
    currentSong: Song?,
    draftSong: Song?,
    onPlaySong: (Song) -> Unit,
    onCardsChanged: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf<List<MemoryCard>>(emptyList()) }
    var note by rememberSaveable { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var saving by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    fun reload() {
        scope.launch {
            cards = withContext(Dispatchers.IO) { MemoryCardStore.loadAll(context) }
        }
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(draftSong) {
        note = ""
        photoUri = null
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri -> photoUri = uri }

    val targetSong = draftSong ?: currentSong
    val dueToday = cards.filter { it.isAnniversaryToday() }
    val filteredCards = remember(cards, query) {
        val q = query.trim()
        if (q.isEmpty()) cards
        else cards.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.note.contains(q, ignoreCase = true)
        }
    }
    val restCards = remember(filteredCards, dueToday, query) {
        if (query.isNotBlank()) filteredCards
        else filteredCards.filter { card -> dueToday.none { it.id == card.id } }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            MemoryHeader(
                total = cards.size,
                dueCount = dueToday.size,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                leadingIcon = {
                    Icon(
                        imageVector = SfIcons.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        FilledTonalIconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                        ) {
                            Icon(
                                imageVector = SfIcons.Close,
                                contentDescription = "Hapus pencarian",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                },
                placeholder = { Text("Cari judul, artis, atau catatan") },
            )
        }

        if (dueToday.isNotEmpty() && query.isBlank()) {
            item {
                SectionTitle(
                    title = stringResource(R.string.memory_due_today),
                    subtitle = "Momen yang kembali tepat hari ini",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(dueToday, key = { "due_${it.id}" }) { card ->
                        FeaturedMemoryCard(
                            card = card,
                            onPlay = {
                                onPlaySong(
                                    Song(
                                        videoId = card.videoId,
                                        title = card.title,
                                        artist = card.artist,
                                        thumbnailUrl = card.thumbnailUrl,
                                    ),
                                )
                            },
                            onDelete = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { MemoryCardStore.delete(context, card.id) }
                                    reload()
                                    onCardsChanged()
                                    Toast.makeText(context, R.string.memory_deleted, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.width(292.dp),
                        )
                    }
                }
            }
        }

        item {
            CreateMemoryCard(
                targetSong = targetSong,
                note = note,
                onNoteChange = { note = it },
                photoUri = photoUri,
                onPickPhoto = { photoPicker.launch("image/*") },
                onRemovePhoto = { photoUri = null },
                saving = saving,
                enabled = targetSong != null && !saving && (note.isNotBlank() || photoUri != null),
                onSave = {
                    val song = targetSong ?: return@CreateMemoryCard
                    saving = true
                    scope.launch {
                        val id = UUID.randomUUID().toString()
                        val photoName = photoUri?.let { uri ->
                            withContext(Dispatchers.IO) { MemoryCardStore.savePhoto(context, id, uri) }
                        }
                        val card = MemoryCard(
                            id = id,
                            videoId = song.videoId,
                            title = song.title,
                            artist = song.artist,
                            thumbnailUrl = song.thumbnailUrl,
                            note = note.trim(),
                            photoFileName = photoName,
                            createdAtMs = System.currentTimeMillis(),
                        )
                        withContext(Dispatchers.IO) { MemoryCardStore.save(context, card) }
                        cards = withContext(Dispatchers.IO) { MemoryCardStore.loadAll(context) }
                        note = ""
                        photoUri = null
                        saving = false
                        onCardsChanged()
                        Toast.makeText(context, R.string.memory_saved, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        if (filteredCards.isEmpty()) {
            item {
                EmptyMemoryState(
                    hasQuery = query.isNotBlank(),
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp, bottom = 12.dp),
                )
            }
        } else {
            item {
                SectionTitle(
                    title = if (query.isBlank()) stringResource(R.string.memory_all_cards) else "Hasil pencarian",
                    subtitle = if (query.isBlank()) "Semua momen yang kamu simpan" else "${filteredCards.size} kartu ditemukan",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            val rows = restCards.chunked(2)
            items(rows.size, key = { "row_${rows[it].firstOrNull()?.id ?: it}" }) { rowIndex ->
                val row = rows[rowIndex]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEachIndexed { index, card ->
                        MemoryGridCard(
                            card = card,
                            accent = memoryAccent(index = rowIndex * 2 + index, seed = card.id),
                            onPlay = {
                                onPlaySong(
                                    Song(
                                        videoId = card.videoId,
                                        title = card.title,
                                        artist = card.artist,
                                        thumbnailUrl = card.thumbnailUrl,
                                    ),
                                )
                            },
                            onDelete = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { MemoryCardStore.delete(context, card.id) }
                                    reload()
                                    onCardsChanged()
                                    Toast.makeText(context, R.string.memory_deleted, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun MemoryHeader(
    total: Int,
    dueCount: Int,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f),
                            MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ),
                )
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = SfIcons.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.memory_cards),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.memory_cards_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatPill(
                        label = "Total kartu",
                        value = total.toString(),
                        tint = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    StatPill(
                        label = "Kenangan hari ini",
                        value = dueCount.toString(),
                        tint = if (dueCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (dueCount > 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    tint: Color,
    contentColor: Color,
) {
    Surface(
        color = tint,
        contentColor = contentColor,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionTitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CreateMemoryCard(
    targetSong: Song?,
    note: String,
    onNoteChange: (String) -> Unit,
    photoUri: Uri?,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    saving: Boolean,
    enabled: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SfIcons.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.memory_card_create),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Simpan momen kecil yang ingin kamu ingat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            TargetSongBadge(song = targetSong)

            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                label = { Text(text = stringResource(R.string.memory_note_hint)) },
                minLines = 3,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AnimatedVisibility(
                    visible = photoUri != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f),
                ) {
                    Box {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Foto kenangan yang dipilih",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(RoundedCornerShape(18.dp)),
                        )
                        FilledTonalIconButton(
                            onClick = onRemovePhoto,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(48.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(
                                imageVector = SfIcons.Close,
                                contentDescription = "Hapus foto",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onPickPhoto,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        imageVector = SfIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (photoUri == null) R.string.memory_add_photo else R.string.memory_change_photo,
                        ),
                    )
                }
            }

            Button(
                onClick = onSave,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = if (saving) "Menyimpan..." else stringResource(R.string.memory_save),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun TargetSongBadge(song: Song?) {
    val bg = if (song != null) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    val fg = if (song != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (song?.thumbnailUrl != null) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SfIcons.Play,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (song != null) song.title else stringResource(R.string.memory_no_song),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (song != null) song.artist else "Pilih lagu dari menu lagu untuk membuat kartu.",
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FeaturedMemoryCard(
    card: MemoryCard,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val photoFile = remember(card.photoFileName) {
        MemoryCardStore.photoFile(context, card.photoFileName)
    }
    val accent = memoryAccent(index = 0, seed = card.id)
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 5f),
        ) {
            AsyncImage(
                model = photoFile ?: card.thumbnailUrl,
                contentDescription = "Foto kartu kenangan ${card.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.28f),
                            0.35f to Color.Transparent,
                            0.58f to Color.Black.copy(alpha = 0.25f),
                            1f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                accent.copy(alpha = 0.35f),
                                Color.Transparent,
                                accent.copy(alpha = 0.18f),
                            ),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                MemoryChip(
                    text = "Setahun lalu",
                    icon = SfIcons.History,
                    tint = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassIconButton(
                        icon = SfIcons.Play,
                        contentDescription = stringResource(R.string.memory_play),
                        onClick = onPlay,
                    )
                    GlassIconButton(
                        icon = SfIcons.Trash,
                        contentDescription = stringResource(R.string.memory_delete),
                        onClick = onDelete,
                        tint = Color(0xFFFFDAD6).copy(alpha = 0.22f),
                        contentColor = Color(0xFFFFEDEA),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemoryChip(
                    text = card.artist,
                    icon = SfIcons.MusicNote,
                    tint = Color.Black.copy(alpha = 0.28f),
                    contentColor = Color.White.copy(alpha = 0.95f),
                )
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 30.sp,
                )
                if (card.note.isNotBlank()) {
                    Text(
                        text = card.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.84f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = relativeDateLabel(card.createdAtMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun MemoryGridCard(
    card: MemoryCard,
    accent: Color,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val photoFile = remember(card.photoFileName) {
        MemoryCardStore.photoFile(context, card.photoFileName)
    }
    val isAnniversary = card.isAnniversaryToday()
    val imageRatio = if ((card.id.hashCode().absoluteValue % 2) == 0) 0.92f else 1.18f

    Card(
        modifier = modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(imageRatio)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
            ) {
                AsyncImage(
                    model = photoFile ?: card.thumbnailUrl,
                    contentDescription = "Foto kartu kenangan ${card.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.18f),
                                0.45f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.72f),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .align(Alignment.TopCenter)
                        .background(accent.copy(alpha = 0.95f)),
                )
                if (isAnniversary) {
                    MemoryChip(
                        text = "Hari ini",
                        icon = SfIcons.Pin,
                        tint = accent.copy(alpha = 0.88f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassIconButton(
                        icon = SfIcons.Play,
                        contentDescription = stringResource(R.string.memory_play),
                        onClick = onPlay,
                        size = 48.dp,
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                ) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = card.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (card.note.isNotBlank()) {
                    Text(
                        text = card.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = relativeDateLabel(card.createdAtMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FilledTonalIconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = SfIcons.Trash,
                            contentDescription = stringResource(R.string.memory_delete),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryChip(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = tint,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    tint: Color = Color.Black.copy(alpha = 0.34f),
    contentColor: Color = Color.White,
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = tint,
            contentColor = contentColor,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun EmptyMemoryState(
    hasQuery: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SfIcons.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = if (hasQuery) "Tidak ada yang cocok" else stringResource(R.string.memory_empty),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (hasQuery) "Coba kata kunci lain dari judul, artis, atau catatan." else "Pilih lagu, tambahkan foto, lalu tulis catatan singkat. Kartu akan muncul lagi saat hari kenangannya tiba.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

private fun memoryAccent(index: Int, seed: String): Color {
    val palette = listOf(
        Color(0xFF7C9DFF),
        Color(0xFFFF8FA3),
        Color(0xFF7ED0A6),
        Color(0xFFFFC36A),
        Color(0xFFB89CFF),
        Color(0xFF6CCFE0),
    )
    val base = (seed.hashCode().absoluteValue + index) % palette.size
    return palette[base]
}

private fun relativeDateLabel(createdAtMs: Long): String {
    if (createdAtMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = now - createdAtMs
    return when {
        diff < 60_000L -> "Baru saja"
        diff < 24L * 60L * 60L * 1000L -> "Hari ini"
        diff < 7L * 24L * 60L * 60L * 1000L -> {
            DateUtils.getRelativeTimeSpanString(
                createdAtMs,
                now,
                DateUtils.DAY_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            ).toString()
        }
        else -> android.text.format.DateFormat.format("dd MMM yyyy", createdAtMs).toString()
    }
}
