package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.LinkDeclining
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.souls.SoulChooserMode
import app.pbbls.android.core.ui.souls.SoulChooserSheetContent
import app.pbbls.android.core.ui.souls.SoulChooserState
import app.pbbls.android.core.ui.souls.SoulLinking
import com.android.tools.screenshot.PreviewTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import java.io.IOException
import java.lang.reflect.Proxy

// "Is Inès also your connection?" in the chooser of "Who was there?" (F16), against the canvas' page 7.

private fun soul(
    name: String,
    d: String,
) = SoulWithGlyph(name, name, "g-$name", Glyph("g-$name", strokes = listOf(GlyphStroke(d, 6.0)), viewBox = "0 0 200 200"), 12)

private val people =
    listOf(
        soul("Inès", "M30,30 C60,10 140,10 170,30 S190,140 170,170 S60,190 30,170 S10,60 30,30"),
        soul("Léa", "M 20 120 Q 100 40 180 120"),
        soul("Tom", "M 40 150 L 100 50 L 160 150"),
        soul("Maman", "M 50 50 L 150 150 M 150 50 L 50 150"),
    )

private val peers =
    listOf("Inès Moreau", "Tom", "Zoé Blanc").map { Connection("c-$it", "2026-10-03T12:00:00Z", ConnectionPeer(it)) }

private enum class Link { ANSWERS, FAILS, WAITS }

private object NeverDeclined : LinkDeclining {
    override fun isDeclined(
        ownerId: String,
        soulId: String,
        connectionId: String,
    ) = false

    override fun decline(
        ownerId: String,
        soulId: String,
        connectionId: String,
    ) = Unit

    override fun clearAll() = Unit
}

private class Links(
    private val link: Link,
    // Whatever else is asked for is nothing.
    others: ConnectionsServicing =
        Proxy.newProxyInstance(ConnectionsServicing::class.java.classLoader, arrayOf(ConnectionsServicing::class.java)) { _, _, _ ->
            null
        } as ConnectionsServicing,
) : ConnectionsServicing by others {
    override suspend fun list() = peers

    override suspend fun soulLinks() = people.map { SoulLink(it.id, it.name, "c-Tom".takeIf { _ -> it.name == "Tom" }) }

    override suspend fun linkSoul(
        soulId: String,
        connectionId: String?,
    ) = when (link) {
        Link.ANSWERS -> Unit
        Link.FAILS -> throw IOException()
        Link.WAITS -> awaitCancellation()
    }
}

@Composable
private fun Chooser(
    link: Link? = null,
    query: String? = null,
) {
    val linking =
        SoulLinking(emptyList(), "me", Links(link ?: Link.ANSWERS), NeverDeclined, CoroutineScope(Dispatchers.Unconfined))
            .apply { load() }
    val state = SoulChooserState(SoulChooserMode.Pick(allowsSkip = false), people, listOf("Tom", "Inès"))
    if (link != null) linking.question(state.selection)?.let(linking::link)
    if (query != null) {
        state.openSearch()
        state.updateQuery(query)
    }
    PebblesTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            SoulChooserSheetContent(
                state = state,
                title = stringResource(R.string.souls_who_was_there),
                isLoaded = true,
                loadFailed = false,
                hapticsOn = true,
                onBack = {},
                onDone = {},
                onCreate = {},
                onRetry = {},
                onHaptic = {},
                modifier = Modifier.fillMaxSize(),
                linking = linking,
            )
        }
    }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 720, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 900, locale = "fr", fontScale = 2f)
@Preview(name = "dark", showBackground = true, widthDp = 412, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun LinkQuestion_Asked() = Chooser()

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 720, locale = "fr")
@Composable
fun LinkQuestion_Sending() = Chooser(Link.WAITS)

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 720, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 900, locale = "fr", fontScale = 2f)
@Composable
fun LinkQuestion_Failed() = Chooser(Link.FAILS)

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 720, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 900, locale = "fr", fontScale = 2f)
@Composable
fun LinkQuestion_Made() = Chooser(Link.ANSWERS)

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 720, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 900, locale = "fr", fontScale = 2f)
@Composable
fun LinkQuestion_NewName() = Chooser(query = "Zoé")
