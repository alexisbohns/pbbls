package app.pbbls.android.testing

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.SoulWithGlyph

/**
 * In-memory [ReferenceDataServicing] (#848). See [PebblesTestHarness] for where
 * these live and why.
 *
 * What an open screen follows is Compose state; [collections] is a plain `var`.
 *
 * **It cannot be made to throw, deliberately.** Every method on the real
 * [app.pbbls.android.core.data.ReferenceDataService] swallows its own failure:
 * `load`, `refreshSouls` and `refreshCollections` wrap their whole body in
 * `try`/`catch` + `Log.e` and return normally, and `createSoul` returns null.
 * Reference-data failure is observable ONLY as a refresh answering false, "the lists stayed empty" or
 * "`hasLoaded` stayed false" — never as an exception. A fake that could throw
 * here would let a test assert an error path the screen can never actually
 * reach.
 *
 * So the error path is [createSoulResult] = null, and "the load failed" is
 * modelled by leaving the lists empty.
 */
class FakeReferenceDataService(
    domains: List<Domain> = emptyList(),
    souls: List<SoulWithGlyph> = emptyList(),
    override var collections: List<PebbleCollection> = emptyList(),
    hasLoaded: Boolean = false,
    loadFailed: Boolean = false,
) : ReferenceDataServicing {
    /** Compose state, as the real cache's: an open chooser and the sentence follow a load. */
    override var domains: List<Domain> by mutableStateOf(domains)
    override var hasLoaded: Boolean by mutableStateOf(hasLoaded)
    override var loadFailed: Boolean by mutableStateOf(loadFailed)
    override var souls: List<SoulWithGlyph> by mutableStateOf(souls)

    /**
     * What [createSoul] returns, built from the requested name. **null is the
     * error path** — the real service swallows the failure and returns null
     * rather than throwing.
     */
    var createSoulResult: (String) -> SoulWithGlyph? = { name ->
        SoulWithGlyph(
            id = "soul-$name",
            name = name,
            glyphId = "glyph-system",
            glyph = Glyph(id = "glyph-system", strokes = emptyList(), viewBox = "0 0 100 100"),
        )
    }

    /** Every name passed to [createSoul], oldest first. */
    val createSoulCalls = mutableListOf<String>()

    var loadCount = 0
        private set

    var refreshSoulsCount = 0
        private set

    var refreshCollectionsCount = 0
        private set

    override suspend fun load() {
        loadCount += 1
        loadGate?.await()
        if (loadFails) {
            loadFailed = !hasLoaded
        } else {
            domainsOnLoad?.let { domains = it }
            hasLoaded = true
        }
    }

    override suspend fun loadIfMissing() {
        if (!hasLoaded) load()
    }

    /** What the server holds, when it is not [domains]: a load brings it. */
    var domainsOnLoad: List<Domain>? = null

    /** What the server holds, when it is not [souls]: a refresh brings it. */
    var soulsOnRefresh: List<SoulWithGlyph>? = null

    /** The load gets no answer, which the real one swallows: [hasLoaded] stays as it was. */
    var loadFails = false

    /** Parks the load until completed. */
    var loadGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** A refresh gets no answer: the list stays as it was. */
    var refreshFails = false

    /** What the server holds, when it is not [domains]: a refresh brings it. */
    var domainsOnRefresh: List<Domain>? = null

    override suspend fun refreshDomains(): Boolean {
        if (refreshFails) return false
        domainsOnRefresh?.let { domains = it }
        return true
    }

    override suspend fun refreshSouls(): Boolean {
        refreshSoulsCount += 1
        if (refreshFails) return false
        soulsOnRefresh?.let { souls = it }
        return true
    }

    override suspend fun refreshCollections(): Boolean {
        refreshCollectionsCount += 1
        return !refreshFails
    }

    /**
     * Appends to [souls] on success, so a test can assert the cache updated —
     * re-sorting by name the way the real service does, because the picker's
     * ordering is what the cache update exists to keep correct.
     */
    override suspend fun createSoul(name: String): SoulWithGlyph? {
        createSoulCalls += name
        val created = createSoulResult(name) ?: return null
        souls = (souls + created).sortedBy { it.name }
        return created
    }
}
