package app.pbbls.android.core.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.SoulRow
import app.pbbls.android.core.model.SoulWithGlyph
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/** The reference-data seam — see [SupabaseServicing] for why these exist (#848). */
interface ReferenceDataServicing {
    val domains: List<Domain>
    val souls: List<SoulWithGlyph>
    val collections: List<PebbleCollection>
    val hasLoaded: Boolean

    /** The last [load] failed and nothing is cached: a picker shows Retry rather than spin (souls spec S7). */
    val loadFailed: Boolean

    /** One at a time: during another it waits, and loads only if that one brought nothing, or another account's. */
    suspend fun load()

    /** Waits for the [load] under way, if there is one, then loads once if nothing has loaded. */
    suspend fun loadIfMissing()

    /** Whether [domains] is what the server has now, as [refreshSouls]. */
    suspend fun refreshDomains(): Boolean

    /** Whether [souls] is what the server has now; on a failure it stays the older list. */
    suspend fun refreshSouls(): Boolean

    /** Whether [collections] is what the server has now, as [refreshSouls]. */
    suspend fun refreshCollections(): Boolean

    suspend fun createSoul(name: String): SoulWithGlyph?
}

/** Restoring a draft waits this long to tell a retired domain from a new one, and then keeps it. */
private const val DOMAINS_WAIT_MS = 3_000L

/**
 * The domains a draft's [ids] are held to when it comes back, or null when nothing proves one gone: a list read before a
 * domain was added lacks it as it lacks a retired one, so it is read again first.
 */
suspend fun ReferenceDataServicing.domainsToTrust(ids: List<String>): Set<String>? {
    if (!hasLoaded) return null
    val isFresh =
        domains.map { it.id }.containsAll(ids) || withTimeoutOrNull(DOMAINS_WAIT_MS) { refreshDomains() } == true
    return if (isFresh) domains.map { it.id }.toSet() else null
}

/**
 * Session cache of the three reference lists the pebble form needs (domains,
 * souls, collections) — ports ReferenceDataService.swift. `load()` is kicked from
 * RootScreen once a user id is present (souls/collections are RLS-scoped). A
 * failed load leaves empty lists; a page that needs them asks again as it opens
 * ([loadMissingLists]), and its Retry after that.
 * `refreshSouls()` closes iOS's stale-list gap after inline soul creation (D11).
 */
@Singleton
class ReferenceDataService
    @Inject
    constructor(
        private val supabase: SupabaseService,
    ) : ReferenceDataServicing {
        override var domains: List<Domain> by mutableStateOf(emptyList())
            private set

        override var souls: List<SoulWithGlyph> by mutableStateOf(emptyList())
            private set

        override var collections: List<PebbleCollection> by mutableStateOf(emptyList())
            private set

        override var hasLoaded: Boolean by mutableStateOf(false)
            private set

        override var loadFailed: Boolean by mutableStateOf(false)
            private set

        /** Held by the load in flight. */
        private val loading = Mutex()

        /** The loads that succeeded. */
        private var loads = 0

        /** Whose the last of them was: souls and collections are the account's own. */
        private var loadedFor: String? = null

        private val userId: String? get() = supabase.session?.user?.id

        override suspend fun load() {
            val before = loads
            loading.withLock { if (loads == before || loadedFor != userId) attempt() }
        }

        override suspend fun loadIfMissing() = loading.withLock { if (!hasLoaded) attempt() }

        private suspend fun attempt() {
            val asker = userId
            try {
                coroutineScope {
                    val domainsDeferred = async { fetchDomains() }
                    val soulsDeferred = async { fetchSouls() }
                    val collectionsDeferred = async { fetchCollections() }
                    domains = domainsDeferred.await()
                    souls = soulsDeferred.await()
                    collections = collectionsDeferred.await()
                    hasLoaded = true
                    loadFailed = false
                    loads += 1
                    loadedFor = asker
                }
                Log.i(TAG, "loaded ${domains.size} domains, ${souls.size} souls, ${collections.size} collections")
            } catch (e: CancellationException) {
                logFailure(TAG, "reference data load was given up", e, Log.WARN)
                // A request the client dropped by itself is a failure: only the caller's own end may travel.
                currentCoroutineContext().ensureActive()
                loadFailed = !hasLoaded
            } catch (e: Exception) {
                logFailure(TAG, "reference data load failed; pickers offer a retry", e)
                loadFailed = !hasLoaded
            }
        }

        override suspend fun refreshDomains(): Boolean =
            try {
                domains = fetchDomains()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailure(TAG, "domains refresh failed", e)
                false
            }

        override suspend fun refreshSouls(): Boolean =
            try {
                souls = fetchSouls()
                true
            } catch (e: Exception) {
                logFailure(TAG, "souls refresh failed", e)
                false
            }

        override suspend fun refreshCollections(): Boolean =
            try {
                collections = fetchCollections()
                true
            } catch (e: Exception) {
                logFailure(TAG, "collections refresh failed", e)
                false
            }

        /**
         * Inserts a name-only soul (`souls.glyph_id` has a system-glyph default) and
         * returns the persisted row, updating the [souls] cache in place so the
         * form's selected pill renders immediately — closing iOS's stale-list gap
         * deterministically (D11/D12). Ports `CreateSoulSheet.save()`; mirrors
         * [fetchSouls]'s embedded select. Returns null on failure (logged) so the
         * inline dialog can stay open.
         */
        override suspend fun createSoul(name: String): SoulWithGlyph? {
            val userId = supabase.session?.user?.id
            if (userId == null) {
                Log.e(TAG, "createSoul: no session")
                return null
            }
            return try {
                val payload =
                    buildJsonObject {
                        put("user_id", userId)
                        put("name", name)
                    }
                val inserted =
                    supabase.client
                        .from("souls")
                        .insert(payload) {
                            select(
                                Columns.raw(
                                    "id, name, glyph_id, glyphs(id, name, strokes, view_box), pebbles_count:moment_souls(count)",
                                ),
                            )
                        }.decodeSingle<SoulRow>()
                        .toSoulWithGlyph()
                souls = (souls + inserted).sortedBy { it.name }
                inserted
            } catch (e: Exception) {
                logFailure(TAG, "createSoul failed", e)
                null
            }
        }

        /**
         * Reads `v_domains_with_glyph`, not the `domains` table: the Complete flow's
         * domain step renders each domain's default glyph alongside its name and
         * description, and the view is where `strokes` / `view_box` are already
         * flattened onto the row (`security_invoker = true`, granted to
         * `authenticated`). Columns are listed explicitly so the view's
         * `default_glyph_id` — which no client needs — never rides along.
         */
        private suspend fun fetchDomains(): List<Domain> =
            supabase.client
                .from("v_domains_with_glyph")
                .select(Columns.list("id", "slug", "name", "label", "strokes", "view_box")) {
                    order("name", Order.ASCENDING)
                }.decodeList<Domain>()

        // The pebbles_count aggregate rides along because the chooser's tiles and rows render it —
        // omitting it showed a permanent 0 for every soul (#563). Mirrors the iOS
        // ReferenceDataService select.
        private suspend fun fetchSouls(): List<SoulWithGlyph> =
            supabase.client
                .from("souls")
                .select(
                    Columns.raw("id, name, glyph_id, glyphs(id, name, strokes, view_box), pebbles_count:moment_souls(count)"),
                ) {
                    order("name", Order.ASCENDING)
                }.decodeList<SoulRow>()
                .map { it.toSoulWithGlyph() }

        private suspend fun fetchCollections(): List<PebbleCollection> =
            supabase.client
                .from("collections")
                .select(Columns.list("id", "name")) {
                    order("name", Order.ASCENDING)
                }.decodeList<PebbleCollection>()

        companion object {
            private const val TAG = "reference-data"
        }
    }

val LocalReferenceDataService =
    staticCompositionLocalOf<ReferenceDataServicing> {
        error("LocalReferenceDataService not provided — wrap the tree in MainActivity's CompositionLocalProvider")
    }
