package app.pbbls.android.core.data

import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.WholeSecondTimestampSerializer
import io.github.jan.supabase.annotations.SupabaseExperimental
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Every moment read (#1048). Extracted because the Path, detail, edit and list ViewModels have tests. */
interface MomentReadServicing {
    suspend fun loadPath(): List<PathMoment>

    /** The moments that happened from [start] to [end], [end] left out: a month's, for the stones of its cover. */
    suspend fun loadPathBetween(
        start: Instant,
        end: Instant,
    ): List<PathMoment>

    suspend fun loadMoment(momentId: String): MomentDetail

    suspend fun loadMomentsWithSoul(soulId: String): List<MomentDetail>

    suspend fun loadMomentsInCollection(collectionId: String): List<MomentDetail>

    /** The moment this photo is on, null when it is on none. Throws when the read fails, or goes out signed out. */
    suspend fun momentIdOfSnap(snapId: String): String?

    /** As [momentIdOfSnap], for a voice. */
    suspend fun momentIdOfVoice(voiceId: String): String?

    /** The caller's own moments with this name at this second, newest first. Throws as [momentIdOfSnap] does. */
    suspend fun momentsNamed(
        name: String,
        happenedAt: OffsetDateTime,
    ): List<MomentDetail>

    suspend fun resolveGlyph(pebbleId: String): PebbleGlyph?
}

/**
 * `path_moments()` for the timeline and `v_moments_full` for everything that
 * needs a whole moment. Single-statement reads, so direct calls (root AGENTS.md).
 * Errors propagate; callers own their loading and error state.
 */
@Singleton
class MomentReadService
    @Inject
    constructor(
        private val supabase: SupabaseService,
    ) : MomentReadServicing {
        override suspend fun loadPath(): List<PathMoment> =
            supabase.client.postgrest
                .rpc("path_moments")
                .decodeList<PathMoment>()
                .also(::logDrift)

        override suspend fun loadPathBetween(
            start: Instant,
            end: Instant,
        ): List<PathMoment> =
            supabase.client.postgrest
                .rpc("path_moments") {
                    filter {
                        // Whole seconds, as every timestamp that crosses to the server.
                        gte("happened_at", start.truncatedTo(ChronoUnit.SECONDS).toString())
                        lt("happened_at", end.truncatedTo(ChronoUnit.SECONDS).toString())
                    }
                }.decodeList<PathMoment>()
                .also(::logDrift)

        private fun logDrift(moments: List<PathMoment>) {
            // Valence.fromOrDefault is pure and log-free; decode drift is surfaced here, once per load.
            moments
                .mapNotNull { it.pebble }
                .filter { p -> Valence.entries.none { it.positiveness == p.positiveness && it.intensity == p.intensity } }
                .forEach { Log.e(TAG, "unexpected valence (${it.positiveness}, ${it.intensity}) on pebble ${it.id}") }
        }

        /** [NoSuchElementException] when the moment is not there, which a read without the user's token may never say. */
        override suspend fun loadMoment(momentId: String): MomentDetail =
            signedIn
                .from(VIEW)
                .select(Columns.raw(COLUMNS)) { filter { eq("id", momentId) } }
                .decodeSingle()

        override suspend fun loadMomentsWithSoul(soulId: String): List<MomentDetail> = listContaining("souls", withSoul(soulId))

        override suspend fun loadMomentsInCollection(collectionId: String): List<MomentDetail> =
            listContaining("pebble", inCollection(collectionId))

        /**
         * For the reads whose "no rows" decides something. The library sends a request with the public key when it has no
         * live session: once a refresh has failed, and each time the app leaves the screen, while [SupabaseService.session]
         * still says signed in. The policies of `snaps` and `voice_notes` then answer an empty list, not an error, and the
         * file of a kept moment would be deleted. The view refuses the public key today, but by a grant nothing here can see, and
         * an edit is given up when its moment is gone. This instance refuses to send without the user's token; it is decided as
         * the request is built, so no session can end between a check and the read.
         */
        @OptIn(SupabaseExperimental::class)
        private val signedIn: Postgrest by lazy {
            Postgrest.create(supabase.client, Postgrest.createConfig { requireValidSession = true })
        }

        override suspend fun momentIdOfSnap(snapId: String): String? = momentHolding(snapId, table = "snaps")

        override suspend fun momentIdOfVoice(voiceId: String): String? = momentHolding(voiceId, table = "voice_notes")

        private suspend fun momentHolding(
            mediaId: String,
            table: String,
        ): String? =
            signedIn
                .from(table)
                .select(Columns.raw("moment_id")) { filter { eq("id", mediaId.lowercase()) } }
                .decodeList<MediaRow>()
                .firstOrNull()
                ?.momentId

        /** Decoded row by row: one this build cannot read is skipped, or it would fail the look-up for ever. */
        override suspend fun momentsNamed(
            name: String,
            happenedAt: OffsetDateTime,
        ): List<MomentDetail> {
            val owner =
                supabase.client.auth
                    .currentUserOrNull()
                    ?.id ?: error("no signed-in session")
            val rows =
                signedIn
                    .from(VIEW)
                    .select(Columns.raw(COLUMNS)) {
                        filter {
                            eq("user_id", owner)
                            eq("name", name)
                            eq("happened_at", WholeSecondTimestampSerializer.encode(happenedAt))
                        }
                        order("created_at", Order.DESCENDING)
                    }.decodeList<JsonElement>()
            return rows.mapNotNull { row ->
                runCatchingCancellable { ROWS.decodeFromJsonElement<MomentDetail>(row) }
                    .onFailure { logFailure(TAG, "a moment that does not decode was skipped", it) }
                    .getOrNull()
            }
        }

        override suspend fun resolveGlyph(pebbleId: String): PebbleGlyph? =
            supabase.client.postgrest
                .rpc("resolve_pebble_glyph", buildJsonObject { put("p_pebble_id", pebbleId) })
                .decodeAs<PebbleGlyph?>()

        /**
         * `[column] @> ...`. `souls` is the moment's own people, so a person's list holds bare moments too (#1871);
         * collections hang on the caller's pebble. The view answers the caller's own moments only.
         */
        private suspend fun listContaining(
            column: String,
            containment: String,
        ): List<MomentDetail> =
            supabase.client
                .from(VIEW)
                .select(Columns.raw(COLUMNS)) {
                    filter { filter(column, FilterOperator.CS, containment) }
                    order("happened_at", Order.DESCENDING)
                }.decodeList()

        companion object {
            private const val TAG = "moments"
            private const val VIEW = "v_moments_full"
            private val ROWS = Json { ignoreUnknownKeys = true }

            internal const val COLUMNS =
                "id, name, description, happened_at, created_at, snaps, pebble, voice, " +
                    "audience, audience_connection_ids, photos_shared, souls"

            internal fun withSoul(soulId: String): String = buildJsonArray { addJsonObject { put("id", soulId.lowercase()) } }.toString()

            internal fun inCollection(collectionId: String): String =
                buildJsonObject { putJsonArray("collections") { addJsonObject { put("id", collectionId) } } }.toString()
        }
    }

/** A row of `snaps` or `voice_notes`. */
@Serializable
private data class MediaRow(
    @SerialName("moment_id")
    val momentId: String,
)
