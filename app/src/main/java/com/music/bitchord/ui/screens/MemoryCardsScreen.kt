package com.music.bitchord.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoAlbum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.memory.MemoryCard
import com.music.bitchord.data.memory.MemoryCardStore
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.text.format.DateFormat as AndroidDateFormat
import java.util.Date
import java.util.UUID

/**
 * Kartu Kenangan: a photo and a short note pinned to a song, stored
 * locally, resurfacing on the anniversary of the day the card was made.
 *
 * A card is made for [draftSong] when the screen was opened from a
 * song's menu, or for [currentSong] otherwise. The "A year ago today"
 * section at the top is the point of the feature: a card made a year
 * ago, to the day, is a memory worth replaying.
 */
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
    var note by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            cards = withContext(Dispatchers.IO) { MemoryCardStore.loadAll(context) }
        }
    }

    LaunchedEffect(Unit) { reload() }
    // A fresh draft means a fresh card: don't carry the last note and
    // photo over to a different song.
    LaunchedEffect(draftSong) {
        note = ""
        photoUri = null
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri -> photoUri = uri }

    val targetSong = draftSong ?: currentSong
    val dueToday = cards.filter { it.isAnniversaryToday() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoAlbum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.memory_cards),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.memory_cards_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (dueToday.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.memory_due_today),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            items(dueToday, key = { it.id }) { card ->
                MemoryCardRow(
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
                        }
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.memory_card_create),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (targetSong != null) {
                        Text(
                            text = "${targetSong.title} — ${targetSong.artist}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.memory_no_song),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(text = stringResource(R.string.memory_note_hint)) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (photoUri != null) {
                            AsyncImage(
                                model = photoUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        OutlinedButton(onClick = { photoPicker.launch("image/*") }) {
                            Text(
                                text = stringResource(
                                    if (photoUri == null) R.string.memory_add_photo
                                    else R.string.memory_change_photo,
                                ),
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val song = targetSong ?: return@Button
                            saving = true
                            scope.launch {
                                val id = UUID.randomUUID().toString()
                                val photoName = photoUri?.let { uri ->
                                    withContext(Dispatchers.IO) {
                                        MemoryCardStore.savePhoto(context, id, uri)
                                    }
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
                                cards = withContext(Dispatchers.IO) {
                                    MemoryCardStore.loadAll(context)
                                }
                                note = ""
                                photoUri = null
                                saving = false
                                onCardsChanged()
                                Toast.makeText(
                                    context,
                                    R.string.memory_saved,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        enabled = targetSong != null && !saving &&
                            (note.isNotBlank() || photoUri != null),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.memory_save))
                    }
                }
            }
        }

        if (cards.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.memory_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.memory_all_cards),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            items(cards, key = { it.id }) { card ->
                MemoryCardRow(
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
                            Toast.makeText(
                                context,
                                R.string.memory_deleted,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun MemoryCardRow(
    card: MemoryCard,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val photoFile = remember(card.photoFileName) {
        MemoryCardStore.photoFile(context, card.photoFileName)
    }
    // A keepsake, not a list row. The picture is the card: a taller frame,
    // a scrim on both edges so the floating controls and the words stay
    // legible on any photo, and the title set large at the bottom.
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f),
            ) {
                AsyncImage(
                    model = photoFile ?: card.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // Legibility at both ends: the chips sit on the top edge and
                // the title on the bottom, so both need their own scrim.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.38f),
                                0.28f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.82f),
                            ),
                        ),
                )
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconButton(onClick = onPlay, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.memory_play),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.memory_delete),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = card.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (card.note.isNotBlank()) {
                Text(
                    text = card.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                )
            }
            Text(
                text = stringResource(
                    R.string.memory_created_on,
                    AndroidDateFormat.getDateFormat(context).format(Date(card.createdAtMs)),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = 18.dp,
                    end = 18.dp,
                    bottom = 16.dp,
                    top = if (card.note.isBlank()) 12.dp else 0.dp,
                ),
            )
        }
    }
}
