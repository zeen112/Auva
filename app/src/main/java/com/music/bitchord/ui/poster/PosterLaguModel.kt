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

enum class PosterArrangement(val label: String) { ORBIT("Orbit") }

enum class ShareFormat(val label: String) { VIDEO("Video"), MOTION("Foto bergerak"), IMAGE("Gambar") }

enum class ShareAudio(val label: String) { SONG("Lagu"), SILENT("Tanpa suara") }

enum class ShareQuality(val label: String) { HD720("720p"), Q2K("2K") }

/** Where one glass card sits, as fractions of the poster, plus its tilt. */
data class CardPlacement(val x: Float, val y: Float, val rotation: Float, val scale: Float)

/**
 * A soft orbit around the middle, deterministic per seed so "Acak desain"
 * changes the picture and a redraw does not.
 */
fun posterCards(count: Int, seed: Int): List<CardPlacement> {
    if (count <= 0) return emptyList()
    val random = Random(seed)
    return List(count) { index ->
        val angle = (index.toFloat() / count) * 6.2831855f + random.nextFloat() * 0.5f
        val radius = 0.26f + random.nextFloat() * 0.12f
        CardPlacement(
            x = 0.5f + cos(angle) * radius,
            y = 0.5f + sin(angle) * radius * 0.9f,
            rotation = (random.nextFloat() * 22f - 11f),
            scale = 0.86f + random.nextFloat() * 0.26f,
        )
    }
}

/** The orbit added on top of [posterCards] at [timeSeconds]. */
fun orbitOffset(index: Int, timeSeconds: Float): Pair<Float, Float> {
    val phase = index * 1.7f
    return (sin(timeSeconds * 0.55f + phase) * 0.012f) to
        (cos(timeSeconds * 0.42f + phase) * 0.018f)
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
    val texts: List<String> = emptyList(),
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
        texts = texts.take(8),
        stickers = stickers.take(MAX_STICKERS),
    )

    /** "Acak desain": a new orbit and a few tasteful changes, nothing destructive. */
    fun randomized(random: Random = Random.Default): PosterState {
        val next = random.nextInt(1, Int.MAX_VALUE)
        return sanitized().copy(
            cardSeed = next,
            glass = GlassStyle.entries[random.nextInt(GlassStyle.entries.size)],
            look = PosterLook.entries[random.nextInt(PosterLook.entries.size)],
            color = PosterColor.entries[random.nextInt(PosterColor.entries.size)],
            background = BackgroundMode.entries[random.nextInt(BackgroundMode.entries.size)],
            corner = 30f + random.nextFloat() * 60f,
            reflection = 25f + random.nextFloat() * 60f,
            perspective = 35f + random.nextFloat() * 40f,
        )
    }

    companion object {
        const val MAX_STICKERS = 30
        const val MAX_SONGS = 5
    }
}
