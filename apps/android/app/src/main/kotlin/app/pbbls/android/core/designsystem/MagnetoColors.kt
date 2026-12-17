package app.pbbls.android.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver

/**
 * The magnéto's own materials (ports iOS `MagnetoPalette`, value for value): cream moulded plastic, smoked glass,
 * wound tape, reel metal and the key caps. They are an object's materials and not chrome, so they follow neither the
 * wallpaper nor the contrast level; the record key is the brand's light `primary` and the digits near the cap its
 * night `error`, in both schemes.
 *
 * Night is the same object in a dimmer room: iOS multiplies the drawn body by `#F0F0F0`. Here every colour is
 * multiplied instead, which gives the same pixels without a layer to filter on each frame.
 */
@Immutable
class MagnetoColors private constructor(
    isNight: Boolean,
) {
    private val dim = if (isNight) 0xF0 / 255f else 1f

    /** The body's long shadow on the ground, which is outside the body and so not dimmed. */
    val groundCast = if (isNight) Color.Black.copy(alpha = 0.62f) else Color(0xFF463016).copy(alpha = 0.30f)

    /** The same shadow where it is drawn as part of the body. */
    val cast = groundCast.dimmed()

    // ---- Body ----

    val bodyTop = tone(0xFBF6EC)
    val bodyMiddle = tone(0xF2EADC)
    val bodyBottom = tone(0xE6DBC8)
    val bodyGlint = tone(0xFFFFFF, 0.95f)
    val bodySideGlint = tone(0xFFFFFF, 0.5f)
    val bodyShade = tone(0x7A603C, 0.22f)

    /** The moulded edge under the body, near then far. */
    val bodyEdgeNear = tone(0xCDBFA8)
    val bodyEdgeFar = tone(0xC4B59B)
    val bodyContact = tone(0x463016, 0.18f)

    // ---- Window ----

    val glassCentre = tone(0x36302A)
    val glassMiddle = tone(0x211D19)
    val glassEdge = tone(0x1A1714)
    val glassDepth = tone(0x000000, 0.6f)
    val glassFoot = tone(0xFFFFFF, 0.07f)
    val glare = tone(0xFFFFFF)

    /** The lips of a recess cut into the body: dark above, lit below. */
    val recessShade = tone(0x78603C, 0.35f)
    val recessShadeSoft = tone(0x78603C, 0.30f)
    val recessLight = tone(0xFFFFFF, 0.95f)
    val screwLight = tone(0x5A5149)
    val screwDark = tone(0x2A2520)
    val screwRing = tone(0x000000, 0.5f)

    // ---- Tape ----

    val tapeLight = tone(0x3C2C22)
    val tapeDark = tone(0x33251D)
    val tapePath = tone(0x3A2A20)
    val packEdge = tone(0x000000, 0.6f)
    val packDepth = tone(0x000000, 0.2f)
    val rollerFace = tone(0xCFC8BC)
    val rollerRing = tone(0x6F685E)
    val headTop = tone(0xD9D3C8)
    val headBottom = tone(0x9C958A)
    val headGlint = tone(0xFFFFFF, 0.7f)
    val headShadow = tone(0x000000, 0.5f)

    // ---- Reels ----

    val reelLight = tone(0xFFFCF6)
    val reelMiddle = tone(0xF1E9DC)
    val reelEdge = tone(0xD8CCB8)
    val reelRim = tone(0xFFFFFF, 0.8f)
    val reelOutline = tone(0xB9AB94)
    val reelLip = tone(0xCFC3AF, 0.55f)
    val reelShadow = tone(0x000000, 0.55f)
    val hubLight = tone(0xB56A78)
    val hubDark = tone(0x7A3A46)
    val hubRing = tone(0x5E2C36)
    val hubWell = tone(0x26201C)
    val hubTab = tone(0x8E4955)
    val spindle = tone(0xB4ACA0)
    val spindleRing = tone(0x6E665C)
    val hubGlint = tone(0xFFFFFF, 0.45f)

    // ---- Grille ----

    val grilleSlot = tone(0x3A332B)
    val grilleDepth = tone(0x000000, 0.6f)
    val grilleLip = tone(0xFFFFFF, 0.9f)

    // ---- Display ----

    val displayTop = tone(0x2A2520)
    val displayBottom = tone(0x1E1B17)
    val displayDepth = tone(0x000000, 0.6f)
    val digits = tone(0xF1E7D4)
    val digitsRecording = tone(0xF4BDC7)
    val digitsWarning = DarkScheme.error.dimmed()
    val caption = tone(0xA89C8A)
    val lampOffLight = tone(0x5A4148)
    val lampOffDark = tone(0x3A2A2E)
    val lampDepth = tone(0x000000, 0.6f)
    val lampOnCore = tone(0xF3B7C1)
    val lampOnMiddle = tone(0xC2697A)
    val lampOnEdge = tone(0x8E4955)
    val lampGlowNear = tone(0xD66E82, 0.6f)
    val lampGlowFar = tone(0x8E4955, 0.35f)

    // ---- Key tray ----

    val trayTop = tone(0xDDD1BD)
    val trayBottom = tone(0xE9E0D0)
    val trayDepth = tone(0x6E5430, 0.30f)
    val trayFoot = tone(0xFFFFFF, 0.7f)
    val trayLip = tone(0xFFFFFF, 0.9f)

    // ---- Keys ----

    val creamKey = CREAM_KEY.map { it.dimmed() }

    /** A dead cream key only loses its ink. */
    val creamKeyDisabled = CREAM_KEY.copy(ink = CREAM_KEY.ink.copy(alpha = 0.28f)).map { it.dimmed() }

    val recordKey = RECORD_KEY.map { it.dimmed() }

    /** A dead record key fades whole, skirt and shadows included. */
    val recordKeyDisabled = RECORD_KEY.copy(ink = RECORD_KEY.ink.copy(alpha = 0.45f)).map { it.faded().dimmed() }

    private fun tone(
        rgb: Int,
        alpha: Float = 1f,
    ): Color = hex(rgb, alpha).dimmed()

    private fun Color.dimmed(): Color = if (dim == 1f) this else copy(red = red * dim, green = green * dim, blue = blue * dim)

    companion object {
        private val Light by lazy { MagnetoColors(isNight = false) }
        private val Night by lazy { MagnetoColors(isNight = true) }

        fun of(isNight: Boolean): MagnetoColors = if (isNight) Night else Light

        private fun hex(
            rgb: Int,
            alpha: Float = 1f,
        ) = Color(0xFF000000.toInt() or rgb).copy(alpha = alpha)

        private val CREAM_KEY =
            MagnetoKeyColors(
                ink = hex(0x4A4239),
                faceTop = hex(0xF6F0E6),
                faceMiddle = hex(0xE8DFD0),
                faceMiddleAt = 0.6f,
                faceBottom = hex(0xDBD0BE),
                glint = hex(0xFFFFFF),
                glintDown = hex(0xFFFFFF, 0.7f),
                shade = hex(0x6E5430, 0.18f),
                shadeDown = hex(0x6E5430, 0.2f),
                skirt = hex(0xB8A88E),
                contact = hex(0x463016, 0.28f),
                contactDown = hex(0x463016, 0.35f),
                cast = hex(0x463016, 0.22f),
                castDown = hex(0x463016, 0.15f),
                inkGlow = Color.Transparent,
            )

        private val RECORD_KEY =
            MagnetoKeyColors(
                ink = hex(0xF8E6E9),
                // Light over the berry at the top, a little at the middle, shade at the foot.
                faceTop = hex(0xFFFFFF, 0.2f).compositeOver(LightScheme.primary),
                faceMiddle = hex(0xFFFFFF, 0.05f).compositeOver(LightScheme.primary),
                faceMiddleAt = 0.55f,
                faceBottom = hex(0x000000, 0.1f).compositeOver(LightScheme.primary),
                glint = hex(0xFFDCE2, 0.55f),
                glintDown = hex(0xFFDCE2, 0.35f),
                shade = hex(0x3C141E, 0.3f),
                shadeDown = hex(0x3C141E, 0.3f),
                skirt = hex(0x5E2C36),
                contact = hex(0x461E1E, 0.3f),
                contactDown = hex(0x461E1E, 0.4f),
                cast = hex(0x461E1E, 0.25f),
                castDown = hex(0xBE6072, 0.45f),
                inkGlow = hex(0xFFD3DB),
            )

        private const val FADE_SATURATION = 0.45f
        private const val FADE_BRIGHTNESS = 0.05f

        /** iOS's `.saturation(0.45).brightness(0.05)` on one colour. */
        private fun Color.faded(): Color {
            val m = ColorMatrix().apply { setToSaturation(FADE_SATURATION) }

            fun channel(row: Int) = (m[row, 0] * red + m[row, 1] * green + m[row, 2] * blue + FADE_BRIGHTNESS).coerceIn(0f, 1f)
            return Color(channel(0), channel(1), channel(2), alpha)
        }
    }
}

/** One key cap, up and down. */
@Immutable
data class MagnetoKeyColors(
    val ink: Color,
    val faceTop: Color,
    val faceMiddle: Color,
    /** How far down the face [faceMiddle] is. */
    val faceMiddleAt: Float,
    val faceBottom: Color,
    val glint: Color,
    val glintDown: Color,
    val shade: Color,
    val shadeDown: Color,
    val skirt: Color,
    val contact: Color,
    val contactDown: Color,
    val cast: Color,
    /** Under a cream key held down, its shadow; around the record key, its glow. */
    val castDown: Color,
    /** Around the ink of a latched key. */
    val inkGlow: Color,
) {
    internal fun map(transform: (Color) -> Color) =
        MagnetoKeyColors(
            ink = transform(ink),
            faceTop = transform(faceTop),
            faceMiddle = transform(faceMiddle),
            faceMiddleAt = faceMiddleAt,
            faceBottom = transform(faceBottom),
            glint = transform(glint),
            glintDown = transform(glintDown),
            shade = transform(shade),
            shadeDown = transform(shadeDown),
            skirt = transform(skirt),
            contact = transform(contact),
            contactDown = transform(contactDown),
            cast = transform(cast),
            castDown = transform(castDown),
            inkGlow = transform(inkGlow),
        )
}
