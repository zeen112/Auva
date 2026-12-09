package com.music.bitchord.ui.poster

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The eight frames the poster can be cut to, with the export size each one means. */
enum class PosterAspect(
    val label: String,
    val ratio: Float,
    val width: Int,
    val height: Int,
    val platform: String,
) {
    TIKTOK("9:16 TikTok", 9f / 16f, 1080, 1920, "TikTok"),
    YOUTUBE("16:9 YouTube", 16f / 9f, 1920, 1080, "YouTube"),
    INSTAGRAM("4:5 Instagram", 4f / 5f, 1080, 1350, "Instagram"),
    SQUARE("1:1 Persegi", 1f, 1080, 1080, "Persegi"),
    PORTRAIT("3:4 Potret", 3f / 4f, 1080, 1440, "Potret"),
    SCREEN("4:3 Layar", 4f / 3f, 1440, 1080, "Layar"),
    PINTEREST("2:3 Pinterest", 2f / 3f, 1080, 1620, "Pinterest"),
    PHOTO("3:2 Foto", 3f / 2f, 1620, 1080, "Foto"),
    ;

    val sizeLabel: String get() = "Ukuran $width × $height px ($platform)"
}

enum class PosterQuality(val label: String) { OFF("Mati"), SHARP("Tajam"), HD("HD") }

enum class PosterMotion(val label: String) { MOVE("Bergerak"), STILL("Diam") }

enum class PosterLight(val label: String) {
    AUTO("Otomatis"), CREAM("Krem"), YELLOW("Kuning"), ORANGE("Oranye"),
    PINK("Pink"), GREY("Abu-abu muda"),
}

enum class GlassStyle(val label: String) {
    SMOKE("Kaca asap"), CLEAR("Kaca bening"), MILK("Kaca susu"), DARK("Gelap"),
}

enum class BackgroundMode(val label: String) {
    ORIGINAL("Asli"), BLURRED_COVER("Sampul buram"), GRADIENT("Gradasi"), SOLID("Polos"),
}

enum class PosterLook(val label: String) { CLEAN("Bersih"), CINEMA("Sinema"), OLD("Film lama") }

enum class PosterColor(val label: String) {
    ORIGINAL("Asli"), WARM("Hangat"), COOL("Sejuk"), NEON("Neon"), FILM("Film"),
}

enum class PosterFormat(val label: String) { PNG("PNG"), JPEG("JPEG") }

enum class PosterArrangement(val label: String) {
    ORBIT("Orbit"), FAN("Kipas"), ROWS("Baris"), COLUMNS("Kolom"),
    COLLAGE("Kolase"), HERO("Satu besar"),
}

enum class ShareFormat(val label: String) { VIDEO("Video"), MOTION("Foto bergerak"), IMAGE("Gambar") }

enum class ShareAudio(val label: String) { SONG("Lagu"), SILENT("Tanpa suara") }

enum class ShareQuality(val label: String) { HD720("720p"), Q2K("2K") }

/** Where one glass card sits, as fractions of the poster, plus its tilt. */
data class CardPlacement(val x: Float, val y: Float, val rotation: Float, val scale: Float)

/**
 * One line of text the user placed on the poster.
 *
 * [x] and [y] are the anchor as fractions of the poster (0..1), so the same
 * layer lands in the same spot at preview size, video size and export size.
 * [rotation] is degrees clockwise around that anchor. Kept in [PosterState]
 * so the Compose preview and the Canvas renderer draw from one source.
 */
data class PosterText(
    val id: Int,
    val text: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val rotation: Float = 0f,
)

/**
 * A soft orbit around the middle, deterministic per seed so "Acak desain"
 * changes the picture and a redraw does not.
 */
fun posterCards(
    count: Int,
    seed: Int,
    arrangement: PosterArrangement = PosterArrangement.ORBIT,
): List<CardPlacement> {
    if (count <= 0) return emptyList()
    val random = Random(seed)
    return when (arrangement) {
        PosterArrangement.ORBIT -> List(count) { index ->
            val angle = (index.toFloat() / count) * 6.2831855f + random.nextFloat() * 0.5f
            val radius = 0.26f + random.nextFloat() * 0.12f
            CardPlacement(
                x = 0.5f + cos(angle) * radius,
                y = 0.5f + sin(angle) * radius * 0.9f,
                rotation = random.nextFloat() * 22f - 11f,
                scale = 0.86f + random.nextFloat() * 0.26f,
            )
        }
        PosterArrangement.FAN -> List(count) { index ->
            val t = if (count == 1) 0.5f else index / (count - 1f)
            val angle = (-58f + t * 116f) * (Math.PI / 180f).toFloat()
            CardPlacement(
                x = 0.5f + sin(angle) * 0.34f,
                y = 0.64f - cos(angle) * 0.16f,
                rotation = -26f + t * 52f,
                scale = 0.88f + random.nextFloat() * 0.12f,
            )
        }
        PosterArrangement.ROWS -> List(count) { index ->
            CardPlacement(
                x = 0.32f + (index % 2) * 0.36f,
                y = 0.30f + (index / 2) * 0.24f,
                rotation = random.nextFloat() * 10f - 5f,
                scale = 0.9f,
            )
        }
        PosterArrangement.COLUMNS -> List(count) { index ->
            CardPlacement(
                x = 0.26f + (index % 3) * 0.24f,
                y = 0.34f + (index / 3) * 0.30f,
                rotation = random.nextFloat() * 8f - 4f,
                scale = 0.88f,
            )
        }
        PosterArrangement.COLLAGE -> List(count) { index ->
            CardPlacement(
                x = 0.24f + random.nextFloat() * 0.52f,
                y = 0.22f + random.nextFloat() * 0.52f,
                rotation = random.nextFloat() * 28f - 14f,
                scale = 0.78f + random.nextFloat() * 0.3f,
            )
        }
        PosterArrangement.HERO -> List(count) { index ->
            if (index == 0) {
                CardPlacement(0.5f, 0.40f, 0f, 1.28f)
            } else {
                val n = (count - 1).coerceAtLeast(1)
                CardPlacement(
                    x = 0.18f + (index - 1) * (0.64f / n),
                    y = 0.74f,
                    rotation = random.nextFloat() * 8f - 4f,
                    scale = 0.62f,
                )
            }
        }
    }
}

/** The orbit added on top of [posterCards] at [timeSeconds]. */
fun orbitOffset(index: Int, timeSeconds: Float): Pair<Float, Float> {
    val phase = index * 1.7f
    val bounce = kotlin.math.abs(sin(timeSeconds * 1.6f + phase)) * 0.008f
    return (sin(timeSeconds * 0.55f + phase) * 0.012f) to
        (cos(timeSeconds * 0.42f + phase) * 0.018f - bounce)
}

/** Everything the poster studio edits. One value so a randomiser is a copy. */
data class PosterState(
    val aspect: PosterAspect = PosterAspect.TIKTOK,
    val quality: PosterQuality = PosterQuality.OFF,
    val scale: Float = 100f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val fillScreen: Boolean = true,
    val rotation: Float = 0f,
    val mirror: Boolean = false,
    val motion: PosterMotion = PosterMotion.MOVE,
    val dim: Float = 17f,
    val blur: Float = 0f,
    val cardLight: Float = 35f,
    val light: PosterLight = PosterLight.AUTO,
    val arrangement: PosterArrangement = PosterArrangement.ORBIT,
    val cardSeed: Int = 7,
    /**
     * Where the user dragged each card, keyed by the song's video id (not its
     * index, so reordering the pick keeps every card where it was put), as
     * fractions of the poster.
     */
    val cardOffsets: Map<String, Pair<Float, Float>> = emptyMap(),
    val glass: GlassStyle = GlassStyle.SMOKE,
    val perspective: Float = 50f,
    val thickness: Float = 40f,
    val glassBlur: Float = 60f,
    val turbidity: Float = 85f,
    val corner: Float = 50f,
    val reflection: Float = 50f,
    val focusDepth: Float = 25f,
    val shadowStrength: Float = 60f,
    val shadowBlur: Float = 50f,
    val shadowDistance: Float = 50f,
    val shadowAngle: Float = 40f,
    val background: BackgroundMode = BackgroundMode.ORIGINAL,
    val vignette: Float = 50f,
    val look: PosterLook = PosterLook.CLEAN,
    val color: PosterColor = PosterColor.ORIGINAL,
    val keyLight: Float = 30f,
    val glow: Float = 15f,
    /** Text layers, each with its own position and rotation. */
    val texts: List<PosterText> = emptyList(),
    val stickers: List<String> = emptyList(),
    val format: PosterFormat = PosterFormat.PNG,
) {
    /** Keeps every slider in range and every count inside its stated limit. */
    fun sanitized() = copy(
        scale = scale.coerceIn(40f, 200f),
        offsetX = offsetX.coerceIn(-50f, 50f),
        offsetY = offsetY.coerceIn(-50f, 50f),
        dim = dim.coerceIn(0f, 100f),
        blur = blur.coerceIn(0f, 100f),
        cardLight = cardLight.coerceIn(0f, 100f),
        vignette = vignette.coerceIn(0f, 100f),
        keyLight = keyLight.coerceIn(0f, 100f),
        glow = glow.coerceIn(0f, 100f),
        texts = texts.take(MAX_TEXTS).map {
            it.copy(
                x = it.x.coerceIn(0f, 1f),
                y = it.y.coerceIn(0f, 1f),
                rotation = it.rotation % 360f,
            )
        },
        stickers = stickers.take(MAX_STICKERS),
    )

    /**
     * "Acak desain": a new arrangement of the cards AND a new backdrop to
     * put them on. Only the composition changes (never the picked songs or
     * the user's text), so the poster is a different design, not a
     * different poster.
     */
    fun randomized(random: Random = Random.Default): PosterState =
        sanitized().copy(
            cardSeed = random.nextInt(1, Int.MAX_VALUE),
            cardOffsets = emptyMap(),
            arrangement = PosterArrangement.entries.random(random),
            // The background is drawn from the Gaya latar choices only (Asli,
            // Sampul buram, Gradasi, Polos) and nothing else is touched: the
            // card style, look and light belong to their own tabs.
            background = BackgroundMode.entries.random(random),
        )

    companion object {
        const val MAX_STICKERS = 30
        const val MAX_SONGS = 5
        const val MAX_TEXTS = 8
    }
}
