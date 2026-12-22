package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import com.android.tools.screenshot.PreviewTest

/**
 * The moment objects over the lab's fixtures (#1744), on demand: the lab's own row, so a preview shows what the lab
 * shows. Each model part adds its `@PreviewTest` here, through [ObjectPreview].
 */
private const val PHONE_WIDTH = 390

/** [model] drawing [snapshot] in [form], on the Path's ground, as the lab's row does. */
@Composable
private fun ObjectPreview(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    form: MomentObjectForm = MomentObjectForm.PATH,
) {
    Surface(color = PebblesTheme.spine.colors.ground) {
        Box(Modifier.width(PHONE_WIDTH.dp).padding(vertical = 24.dp)) {
            ObjectLabRow(model, snapshot, form, available = PHONE_WIDTH.dp)
        }
    }
}

private val classic: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.CLASSIC))

@Composable
private fun ClassicRows() {
    PebblesTheme {
        Column {
            ObjectFixtures.Photo.entries.forEach { ObjectPreview(classic, ObjectFixtures.photo(it)) }
            ObjectPreview(classic, ObjectFixtures.noPhotoWords())
        }
    }
}

@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@PreviewLargeFont
@Composable
fun ClassicObjects() {
    ClassicRows()
}

private val instant: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.INSTANT))

/** The instant print at the three photo ratios: portrait, square, landscape. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun InstantPhotos() {
    PebblesTheme {
        Column {
            ObjectFixtures.Photo.entries.forEach { ObjectPreview(instant, ObjectFixtures.photo(it)) }
        }
    }
}

/** The instant print's edges: the longest title and eight people, an emoji title, a stone with no glyph, a print before it is a pebble. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun InstantEdgeCases() {
    PebblesTheme {
        Column {
            ObjectPreview(instant, ObjectFixtures.longest)
            ObjectPreview(instant, ObjectFixtures.emojiTitle)
            ObjectPreview(instant, ObjectFixtures.noGlyph)
            ObjectPreview(instant, ObjectFixtures.photo(ObjectFixtures.Photo.SQUARE, pebble = false))
        }
    }
}

private val oldPrint: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.OLD_PRINT))

/** The old print at the three photo ratios: portrait, square, landscape. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun OldPrintPhotos() {
    PebblesTheme {
        Column {
            ObjectFixtures.Photo.entries.forEach { ObjectPreview(oldPrint, ObjectFixtures.photo(it)) }
        }
    }
}

/** The old print's edges: the longest title and eight people, a stone with no glyph, a print before it is a pebble, the narrowest print. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun OldPrintEdgeCases() {
    PebblesTheme {
        Column {
            ObjectPreview(oldPrint, ObjectFixtures.longest)
            ObjectPreview(oldPrint, ObjectFixtures.noGlyph)
            ObjectPreview(oldPrint, ObjectFixtures.photo(ObjectFixtures.Photo.SQUARE, pebble = false))
            ObjectPreview(oldPrint, ObjectFixtures.photo(ObjectFixtures.Photo.PORTRAIT, intensity = 1))
        }
    }
}

private val tag: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.TAG))

/** The tag alone, under its loop: a moment of words, a moment of voice. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun TagAlone() {
    PebblesTheme {
        Column {
            ObjectPreview(tag, ObjectFixtures.noPhotoWords())
            ObjectPreview(tag, ObjectFixtures.noPhotoVoice())
        }
    }
}

/** The tag tied to its print at the three photo ratios: portrait, square, landscape. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun TagWithPhotos() {
    PebblesTheme {
        Column {
            ObjectFixtures.Photo.entries.forEach { ObjectPreview(tag, ObjectFixtures.photo(it)) }
        }
    }
}

/** The tag's edges: the longest title, eight people and a full note, the same with a photo, an emoji title, a tag before it is a pebble. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun TagEdgeCases() {
    PebblesTheme {
        Column {
            ObjectPreview(tag, ObjectFixtures.longest(null))
            ObjectPreview(tag, ObjectFixtures.longest(ObjectFixtures.Photo.LANDSCAPE))
            ObjectPreview(tag, ObjectFixtures.emojiTitle)
            ObjectPreview(tag, ObjectFixtures.noPhotoWords(pebble = false))
        }
    }
}

private val telegram: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.TELEGRAM))

/** The telegram's forms: a moment of words, the longest message, a title and a short note with three people, before it is a pebble. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun TelegramForms() {
    PebblesTheme {
        Column {
            ObjectPreview(telegram, ObjectFixtures.noPhotoWords())
            ObjectPreview(telegram, ObjectFixtures.longest(null))
            ObjectPreview(telegram, ObjectFixtures.words(1, "Il a dit oui", "Rendez-vous dimanche. Ça stop!", souls = 3))
            ObjectPreview(telegram, ObjectFixtures.noPhotoWords(pebble = false))
        }
    }
}

/** The telegram's edges: a one-letter title, a title and no note, a title of Hebrew, one very long word, and the form opened. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun TelegramEdgeCases() {
    PebblesTheme {
        Column {
            ObjectPreview(telegram, ObjectFixtures.words(2, "A", "Rendez-vous dimanche.", souls = 1))
            ObjectPreview(telegram, ObjectFixtures.words(3, "Une nuit sans sommeil", null, souls = 2))
            ObjectPreview(telegram, ObjectFixtures.words(5, "לילה בלי שינה", "עדיין ער. ספרתי נשימות", souls = 2))
            ObjectPreview(telegram, ObjectFixtures.words(4, "W".repeat(60), "Z".repeat(160), souls = 0))
            ObjectPreview(telegram, ObjectFixtures.noPhotoWords(), MomentObjectForm.OPENED)
        }
    }
}

private val cassette: MomentObject = requireNotNull(MomentObjectDrawings.of(MomentObjects.CASSETTE))

/** The cassette's tapes: a voice alone, three people on a joyful pebble, eight on a peaceful one, and before it is a pebble. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun CassetteTapes() {
    PebblesTheme {
        Column {
            ObjectPreview(cassette, ObjectFixtures.noPhotoVoice())
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(
                    1,
                    "Sunday rehearsal",
                    souls = 3,
                    positiveness = 1,
                    emotion = "joyful",
                    glyphFrom = "Forest walk, all of us",
                ),
            )
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(
                    2,
                    "The whole choir at once",
                    souls = 8,
                    positiveness = 0,
                    emotion = "peaceful",
                    glyphFrom = "Mara on the seawall",
                ),
            )
            ObjectPreview(cassette, ObjectFixtures.noPhotoVoice(pebble = false))
        }
    }
}

/** The cassette's edges: no title, the longest title, an emoji title, no glyph, a Hebrew title, and the tape opened. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun CassetteEdgeCases() {
    PebblesTheme {
        Column {
            ObjectPreview(cassette, ObjectFixtures.voice(3, null, souls = 8))
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(
                    8,
                    ObjectFixtures.LONG_TITLE,
                    souls = 8,
                    positiveness = 1,
                    emotion = "joyful",
                    glyphFrom = "Forest walk, all of us",
                ),
            )
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(9, "🎉🎉🎉", souls = 2, positiveness = 1, emotion = "joyful", glyphFrom = "Forest walk, all of us"),
            )
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(4, "Bruno snoring", souls = 1, positiveness = 0, emotion = "peaceful", glyphFrom = null),
            )
            ObjectPreview(
                cassette,
                ObjectFixtures.voice(
                    5,
                    "חזרה של יום ראשון",
                    souls = 3,
                    positiveness = 1,
                    emotion = "joyful",
                    glyphFrom = "Forest walk, all of us",
                ),
            )
            ObjectPreview(cassette, ObjectFixtures.noPhotoVoice(), MomentObjectForm.OPENED)
        }
    }
}

/** The pebble's forms (the ink stamp, the postmark, the laid stone), on paper and on kraft, as the lab's Forms section draws them. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun ObjectForms() {
    PebblesTheme {
        Surface(color = PebblesTheme.spine.colors.ground) {
            Box(Modifier.width(PHONE_WIDTH.dp).padding(vertical = 24.dp)) { ObjectLabForms() }
        }
    }
}
