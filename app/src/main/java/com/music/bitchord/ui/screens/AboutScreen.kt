package com.music.bitchord.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.painterResource
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_logo
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.SfIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Tentang Auva: identitas, pembaruan, dan dukungan.
 *
 * Own DNA rather than a copy of any other app's page: the developer card is
 * a deep-black plate that carries only the name, and the support sheet hands
 * out the QRIS card itself (image) instead of a link.
 */
@Composable
fun AboutScreen(
    version: String,
    onCheckUpdate: () -> Unit,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** A short result line ("already latest"), drawn in-app so it can carry Auva's mark. */
    notice: String? = null,
    onNoticeDismiss: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cardShape = RoundedCornerShape(22.dp)
    val cardColor = MaterialTheme.colorScheme.surfaceVariant
    val notifyOnUpdate by AppSettings.updateNotifications.collectAsStateWithLifecycle()
    var showSupport by remember { mutableStateOf(false) }
    val abi = rememberAbiLabel()
    if (notice != null) {
        LaunchedEffect(notice) {
            kotlinx.coroutines.delay(2_600)
            onNoticeDismiss()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        // A round back button, as in the reference: no title competing with
        // the identity card below.
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(44.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    CircleShape,
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBack,
                contentDescription = "Kembali",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }

        Spacer(Modifier.height(18.dp))

        // Update card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            color = cardColor,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onCheckUpdate)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = SfIcons.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Periksa pembaruan",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = version,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AppSettings.setUpdateNotifications(!notifyOnUpdate) }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Beri tahu saat ada pembaruan",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    IosSwitch(
                        checked = notifyOnUpdate,
                        onCheckedChange = AppSettings::setUpdateNotifications,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // The identity plate, rebuilt as a layered surface instead of a
        // flat black rectangle: a warm halo below, the waveform mark above,
        // and the name sitting on the gradient.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.86f)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF15151A), Color(0xFF0A0A0C), Color(0xFF050506)),
                    ),
                ),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF3A2A18).copy(alpha = 0.55f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(20.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Auva Music",
                    color = Color(0xFFF5F4F0),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "· $version",
                    color = Color(0xFFF5F4F0).copy(alpha = 0.5f),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            // The waveform mark, five rounded bars like the notification icon.
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(10, 22, 34, 22, 12).forEach { barHeight ->
                    Box(
                        Modifier
                            .width(5.dp)
                            .height(barHeight.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFF5F4F0).copy(alpha = 0.9f)),
                    )
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 26.dp, end = 24.dp),
            ) {
                Text(
                    text = "Who`s_Ky?",
                    color = Color(0xFFF5F4F0),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    lineHeight = 42.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Auva Music · $abi",
                    color = Color(0xFFF5F4F0).copy(alpha = 0.45f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = { showSupport = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFF5F4F0),
                contentColor = Color(0xFF121212),
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Traktir kopi",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // A popup, not a row below the card: the pill floats over the page
        // (and over the player bar) so the answer to "check for updates" is
        // always visible, whatever the page is scrolled to.
        if (notice != null) {
            androidx.compose.ui.window.Dialog(onDismissRequest = onNoticeDismiss) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            RoundedCornerShape(50),
                        )
                        .clickable(onClick = onNoticeDismiss)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(Res.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = notice.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showSupport) {
        SupportDialog(
            onDismiss = { showSupport = false },
            onSave = { bitmap ->
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { saveSupportCard(context, bitmap) }
                    android.widget.Toast.makeText(
                        context,
                        if (saved) "Kartu QRIS disimpan" else "Gagal menyimpan",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onShare = { bitmap ->
                scope.launch {
                    val uri = withContext(Dispatchers.IO) { cacheSupportCard(context, bitmap) }
                    if (uri != null) {
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                    "Bagikan",
                                ),
                            )
                        }
                    }
                }
            },
        )
    }
}

/**
 * The support sheet: a QRIS card (the code itself is blank until the real one
 * exists), merchant name, and two actions that hand out that same card as an
 * image.
 */
@Composable
private fun SupportDialog(
    onDismiss: () -> Unit,
    onSave: (Bitmap) -> Unit,
    onShare: (Bitmap) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val card = remember { supportCardBitmap() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF2C2C2E))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp))
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Dukung Auva",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Spacer(Modifier.height(18.dp))
            // The QR itself is still being made, so the card stays blank on
            // purpose rather than showing a code that would not scan.
            Box(
                Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Nama merchant",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.6f),
            )
            Text(
                text = "Who`s_Ky?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Pindai dengan e-wallet atau m-banking.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Nominal bebas.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSave(card) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White,
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        Color.White.copy(alpha = 0.55f),
                    ),
                ) {
                    Text("Simpan QRIS")
                }
                Button(
                    onClick = { onShare(card) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF5F4F0),
                        contentColor = Color(0xFF121212),
                    ),
                ) {
                    Text("Bagikan")
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Sukarela, semua fitur tetap gratis.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The shared/saved artefact: the QRIS card as one image, QR placeholder and
 * all, so "Bagikan" and "Simpan QRIS" hand out the card together with the
 * code instead of a bare link.
 */
private fun supportCardBitmap(width: Int = 1080, height: Int = 1440): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(AColor.rgb(18, 18, 20))
    fun paint(color: Int, size: Float, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }
    val cream = AColor.rgb(245, 244, 240)
    val title = paint(cream, 64f, bold = true).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("Dukung Auva", width / 2f, 140f, title)

    val qr = RectF(width * 0.14f, 220f, width * 0.86f, 220f + width * 0.72f)
    canvas.drawRoundRect(qr, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE })
    val qrLabel = paint(AColor.rgb(200, 200, 205), 44f, bold = true).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("QRIS", qr.centerX(), qr.centerY() + 16f, qrLabel)

    val label = paint(AColor.rgb(160, 160, 168), 34f).apply { textAlign = Paint.Align.CENTER }
    val name = paint(cream, 52f, bold = true).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("Nama merchant", width / 2f, qr.bottom + 90f, label)
    canvas.drawText("Who`s_Ky?", width / 2f, qr.bottom + 156f, name)

    val note = paint(AColor.rgb(200, 198, 194), 36f).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("Pindai dengan e-wallet atau m-banking.", width / 2f, qr.bottom + 236f, note)
    canvas.drawText("Nominal bebas.", width / 2f, qr.bottom + 292f, note)

    val footer = paint(AColor.rgb(140, 140, 146), 30f).apply { textAlign = Paint.Align.CENTER }
    // Below the last note, never across it: at 1350 the footer sat between
    // "Pindai…" and "Nominal bebas." and read as strikethrough text.
    canvas.drawText("Sukarela, semua fitur tetap gratis.", width / 2f, height - 70f, footer)
    return bitmap
}

private suspend fun cacheSupportCard(context: Context, bitmap: Bitmap): Uri? =
    withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(folder, "Auva-dukung.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

private suspend fun saveSupportCard(context: Context, bitmap: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val name = "auva-dukung-${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Auva")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

@Composable
private fun rememberAbiLabel(): String {
    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    return remember(abi) {
        when {
            abi.contains("arm64") -> "arm64"
            abi.contains("armeabi") -> "arm32"
            abi.contains("x86_64") -> "x86_64"
            abi.contains("x86") -> "x86"
            abi.isNotBlank() -> abi
            else -> "universal"
        }
    }
}
