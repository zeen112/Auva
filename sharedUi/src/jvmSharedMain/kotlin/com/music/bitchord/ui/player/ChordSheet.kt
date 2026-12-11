package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.chords.ChordSegment
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource

internal enum class ChordMode { EASY, KEY_C, ORIGINAL }

internal data class ChordSheetState(
    val mode: ChordMode = ChordMode.ORIGINAL,
    val transpose: Int = 0,
    val capo: Int = 0,
    val simplify: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChordSettingsSheet(
    chords: List<ChordSegment>,
    state: ChordSheetState,
    onStateChange: (ChordSheetState) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1E232B),
        contentColor = Color.White,
        dragHandle = null,
    ) {
        ChordSheet(
            chords = chords,
            state = state,
            onStateChange = onStateChange,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun ChordSheet(
    chords: List<ChordSegment>,
    state: ChordSheetState,
    onStateChange: (ChordSheetState) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val originalKey = remember(chords) { ChordLibrary.keyFromChords(chords) ?: ChordTone(0, ChordQuality.MAJOR) }
    val preferFlat = remember(originalKey, state.transpose) { ChordLibrary.preferFlatForKey(originalKey.rootIndex, state.transpose) }
    val originalKeyName = remember(originalKey, preferFlat) { ChordLibrary.noteName(originalKey.rootIndex, preferFlat) }

    val effectiveState = state
    val targetTranspose = when (effectiveState.mode) {
        ChordMode.KEY_C -> ((0 - originalKey.rootIndex) % 12 + 12) % 12
        ChordMode.EASY, ChordMode.ORIGINAL -> effectiveState.transpose
    }
    val targetSimplify = when (effectiveState.mode) {
        ChordMode.EASY -> true
        ChordMode.KEY_C, ChordMode.ORIGINAL -> effectiveState.simplify
    }
    val displayKey = remember(originalKey, targetTranspose, preferFlat) {
        ChordLibrary.noteName((originalKey.rootIndex + targetTranspose) % 12, preferFlat)
    }

    val uniqueNames = remember(chords, targetTranspose, effectiveState.capo, targetSimplify) {
        ChordLibrary.uniqueChords(chords, targetTranspose, effectiveState.capo, targetSimplify)
            .ifEmpty { fallbackChordNames(targetTranspose, targetSimplify) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.chord_sheet_title),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onDismiss)
                    .semantics { role = Role.Button; contentDescription = "Close" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(14.dp))
        ModeTabs(
            mode = effectiveState.mode,
            onMode = { mode ->
                when (mode) {
                    ChordMode.EASY -> onStateChange(effectiveState.copy(mode = mode, simplify = true))
                    ChordMode.KEY_C -> onStateChange(effectiveState.copy(mode = mode, transpose = ((0 - originalKey.rootIndex) % 12 + 12) % 12, simplify = false))
                    ChordMode.ORIGINAL -> onStateChange(effectiveState.copy(mode = mode))
                }
            },
        )

        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(Res.string.chord_base_key, displayKey),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.95f),
        )
        if (effectiveState.mode == ChordMode.KEY_C) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(Res.string.chord_original_song_key, originalKeyName),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.62f),
            )
            Text(
                text = stringResource(Res.string.chord_key_c_note),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.62f),
            )
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(Res.string.chord_used_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            uniqueNames.forEach { name ->
                val shape = remember(name, effectiveState.capo) {
                    ChordLibrary.voicing(name, transposeSemitones = 0, capo = effectiveState.capo, simplify = false)
                }
                ChordCard(name = name, voicing = shape, selected = false)
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            StepperBlock(
                label = stringResource(Res.string.chord_transpose),
                value = signed(targetTranspose),
                onMinus = {
                    val next = ((targetTranspose - 1) + 12) % 12
                    onStateChange(effectiveState.copy(mode = ChordMode.ORIGINAL, transpose = if (next > 6) next - 12 else next))
                },
                onPlus = {
                    val next = ((targetTranspose + 1) + 12) % 12
                    onStateChange(effectiveState.copy(mode = ChordMode.ORIGINAL, transpose = if (next > 6) next - 12 else next))
                },
                modifier = Modifier.weight(1f),
            )
            StepperBlock(
                label = stringResource(Res.string.chord_capo),
                value = effectiveState.capo.toString(),
                onMinus = { onStateChange(effectiveState.copy(capo = (effectiveState.capo - 1).coerceAtLeast(0))) },
                onPlus = { onStateChange(effectiveState.copy(capo = (effectiveState.capo + 1).coerceAtMost(11))) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.chord_simplify),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            SwitchLike(
                checked = targetSimplify,
                onCheckedChange = { checked ->
                    val mode = when {
                        checked && effectiveState.mode != ChordMode.KEY_C -> ChordMode.EASY
                        !checked && effectiveState.mode == ChordMode.EASY -> ChordMode.ORIGINAL
                        else -> effectiveState.mode
                    }
                    onStateChange(effectiveState.copy(mode = mode, simplify = checked))
                },
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModeTabs(mode: ChordMode, onMode: (ChordMode) -> Unit) {
    val tabs = listOf(
        ChordMode.EASY to stringResource(Res.string.chord_mode_easy),
        ChordMode.KEY_C to stringResource(Res.string.chord_mode_key_c),
        ChordMode.ORIGINAL to stringResource(Res.string.chord_mode_original),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { (value, label) ->
            val selected = value == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onMode(value) }
                    .semantics { role = Role.Tab; contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                    color = Color.White.copy(alpha = if (selected) 1f else 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StepperBlock(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f))
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StepButton(icon = Icons.Rounded.Remove, contentDescription = "$label -", onClick = onMinus)
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
                modifier = Modifier.width(44.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            StepButton(icon = Icons.Rounded.Add, contentDescription = "$label +", onClick = onPlus)
        }
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .semantics { role = Role.Button; this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SwitchLike(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val track = if (checked) Color(0xFFFFC96A) else Color.White.copy(alpha = 0.20f)
    val thumbAlign = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 32.dp)
            .clip(CircleShape)
            .background(track)
            .clickable { onCheckedChange(!checked) }
            .semantics { role = Role.Switch; contentDescription = if (checked) "On" else "Off" }
            .padding(3.dp),
        contentAlignment = thumbAlign,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

private fun signed(value: Int): String = when {
    value > 0 -> "+$value"
    else -> value.toString()
}

private fun fallbackChordNames(transpose: Int, simplify: Boolean): List<String> {
    val base = listOf("C", "G", "Am", "F")
    return base.mapNotNull { ChordLibrary.transformedName(it, transpose, simplify) }
}
