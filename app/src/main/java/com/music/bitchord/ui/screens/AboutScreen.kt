package com.music.bitchord.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_logo
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.SfIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource

/**
 * Tentang Auva: identitas app, pembaruan, pengembang, dan tautan sosial.
 *
 * Pemanggil mengirim [version] dan [onCheckUpdate]; pemeriksaan/pemasangan
 * tetap ditangani alur yang sudah ada di MainActivity/AppUpdateChecker.
 */
@Composable
fun AboutScreen(
    version: String,
    onCheckUpdate: () -> Unit,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(22.dp)
    val cardColor = MaterialTheme.colorScheme.surfaceVariant
    val abi = rememberAbiLabel()
    val notifyOnUpdate by AppSettings.updateNotifications.collectAsStateWithLifecycle()

    fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { context.startActivity(intent) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Tentang",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Kartu identitas app
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            color = cardColor,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = "Logo Auva",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auva Music",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$version · $abi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Kartu update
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

        Spacer(Modifier.height(20.dp))

        // Hero pengembang
        DeveloperHeroCard(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        )

        Spacer(Modifier.height(24.dp))

        // Media sosial
        Text(
            text = "Media sosial",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            color = cardColor,
        ) {
            Column {
                SocialRow(
                    name = "Telegram",
                    handle = "@ryuzinetshh",
                    onClick = { openUrl("https://t.me/ryuzinetshh") },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                )
                SocialRow(
                    name = "TikTok",
                    handle = "@dappxml29",
                    onClick = { openUrl("https://www.tiktok.com/@dappxml29") },
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Traktir kopi
        Button(
            onClick = { openUrl("https://t.me/ryuzinetshh") },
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

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SocialRow(
    name: String,
    handle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = handle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Kartu hero pengembang: latar gelap artistik dengan halo cahaya, nama besar,
 * dan avatar bulat. Semua visual dibuat procedural (tanpa aset gambar baru).
 */
@Composable
private fun DeveloperHeroCard(modifier: Modifier = Modifier) {
    val logo = painterResource(Res.drawable.ic_logo)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF0A0A0A)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Gradasi dasar gelap.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A1714),
                        Color(0xFF0B0B0B),
                        Color(0xFF050505),
                    ),
                ),
            )

            // Cahaya hangat lembut di area wajah/avatar (kanan atas).
            val haloCenter = Offset(x = w * 0.68f, y = h * 0.36f)
            val haloRadius = w * 0.42f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF5E6C8).copy(alpha = 0.22f),
                        Color(0xFFD8C49A).copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = haloCenter,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = haloCenter,
            )

            // Berkas cahaya dari atas, seperti panggung di referensi.
            val beamBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFF5E6C8).copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = h * 0.75f,
            )
            listOf(0.30f, 0.50f, 0.70f).forEach { fx ->
                val topX = w * fx
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(topX - w * 0.045f, 0f)
                    lineTo(topX + w * 0.045f, 0f)
                    lineTo(topX + w * 0.16f, h * 0.78f)
                    lineTo(topX - w * 0.16f, h * 0.78f)
                    close()
                }
                drawPath(path, beamBrush)
            }

            // Siluet figur lembut di tengah cahaya.
            val figureBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFE8E2D8).copy(alpha = 0.85f),
                    Color(0xFF8E887E).copy(alpha = 0.55f),
                    Color.Transparent,
                ),
                startY = h * 0.30f,
                endY = h * 0.92f,
            )
            drawCircle(
                brush = figureBrush,
                radius = w * 0.115f,
                center = Offset(x = w * 0.5f, y = h * 0.44f),
            )
            drawOval(
                brush = figureBrush,
                topLeft = Offset(x = w * 0.27f, y = h * 0.58f),
                size = androidx.compose.ui.geometry.Size(w * 0.46f, h * 0.42f),
            )

            // Cincin halo tipis miring di belakang kepala.
            withTransform({ rotate(degrees = -10f, pivot = haloCenter) }) {
                drawOval(
                    color = Color(0xFFF5E6C8).copy(alpha = 0.20f),
                    topLeft = Offset(x = haloCenter.x - w * 0.30f, y = haloCenter.y - w * 0.085f),
                    size = androidx.compose.ui.geometry.Size(w * 0.60f, w * 0.17f),
                    style = Stroke(width = 2.dp.toPx()),
                )
                drawOval(
                    color = Color(0xFFF5E6C8).copy(alpha = 0.10f),
                    topLeft = Offset(x = haloCenter.x - w * 0.34f, y = haloCenter.y - w * 0.10f),
                    size = androidx.compose.ui.geometry.Size(w * 0.68f, w * 0.20f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // Sorotan cahaya kecil.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF2D9).copy(alpha = 0.35f),
                        Color.Transparent,
                    ),
                    center = Offset(x = w * 0.60f, y = h * 0.26f),
                    radius = w * 0.16f,
                ),
                radius = w * 0.16f,
                center = Offset(x = w * 0.60f, y = h * 0.26f),
            )

            // Vignette bawah agar teks terbaca.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xCC000000),
                    ),
                    startY = h * 0.45f,
                    endY = h,
                ),
            )

            // Aksen garis dekoratif halus.
            drawLine(
                color = Color(0xFFF5F4F0).copy(alpha = 0.06f),
                start = Offset(x = w * 0.08f, y = h * 0.18f),
                end = Offset(x = w * 0.30f, y = h * 0.18f),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Teks nama pengembang kiri bawah.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 22.dp, bottom = 24.dp, end = 100.dp),
        ) {
            Text(
                text = "DAPZ.DEV",
                color = Color(0xFFF5F4F0),
                fontSize = 34.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                lineHeight = 36.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pengembang",
                color = Color(0xFFF5F4F0).copy(alpha = 0.72f),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
        }

        // Avatar bulat kanan bawah.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 22.dp)
                .size(72.dp)
                .clip(CircleShape)
                .border(1.5.dp, Color(0xFFF5F4F0).copy(alpha = 0.85f), CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF3A3632), Color(0xFF1A1918)),
                    ),
                )
                .padding(3.dp)
                .clip(CircleShape)
                .background(Color(0xFF121212)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = logo,
                contentDescription = "Avatar pengembang",
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape),
            )
        }
    }
}

@Composable
private fun rememberAbiLabel(): String {
    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    return when {
        abi.contains("arm64") -> "arm64"
        abi.contains("armeabi") -> "arm32"
        abi.contains("x86_64") -> "x86_64"
        abi.contains("x86") -> "x86"
        abi.isNotBlank() -> abi
        else -> "universal"
    }
}
