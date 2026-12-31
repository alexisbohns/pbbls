package app.pbbls.android.core.data

import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.voice.VoiceRepositing
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentWireJson
import app.pbbls.android.core.model.PebbleCompletePayload
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/** Every moment and pebble write (#1048). Throws; callers map with `toDataError()` + `momentWriteErrorRes`. */
interface MomentWriteServicing {
    /** `save_moment`; returns the moment id. */
    suspend fun saveMoment(payload: MomentSavePayload): String

    /** `complete_pebble`; returns the pebble id. Does not check achievements (A-7). */
    suspend fun completePebble(payload: PebbleCompletePayload): String

    /**
     * `set_moment_audience`: who can read the moment, and whether its photos follow. Always a call of its own: when it
     * fails, the moment keeps the audience it had.
     */
    suspend fun setAudience(
        momentId: String,
        sharing: MomentSharing,
    )

    /**
     * `set_moment_souls`: who was there, always the whole set; empty is nobody. The moment needs no pebble, and one it
     * has follows on the server.
     */
    suspend fun setMomentSouls(
        momentId: String,
        soulIds: List<String>,
    )

    /** `delete_pebble`: the pebble only, the moment stays. Takes a PEBBLE id. */
    suspend fun deletePebble(pebbleId: String)

    /** `delete_moment`, then a best-effort delete of the returned snap and voice files; clears the moment's Complete autosave. */
    suspend fun deleteMoment(momentId: String)

    /**
     * The sum of every `karma_events.delta` for [pebbleId] (all reasons), or null
     * when the read fails. Never throws. Edit pebble reads it either side of
     * `complete_pebble`: the difference is what that save earned (R13).
     */
    suspend fun karmaTotal(pebbleId: String): Int?

    /** The delta the last write recorded for [pebbleId], or null. Never throws. */
    suspend fun karmaDelta(
        pebbleId: String,
        reason: KarmaReason,
    ): Int?
}

@Singleton
class MomentWriteService
    @Inject
    constructor(
        private val supabase: SupabaseService,
        private val snapFiles: SnapWriteRepositing,
        private val completeSnapshots: CompleteSnapshotStoring,
        private val voiceFiles: VoiceRepositing,
    ) : MomentWriteServicing {
        override suspend fun saveMoment(payload: MomentSavePayload): String =
            supabase.client.postgrest
                .rpc(
                    "save_moment",
                    buildJsonObject { put("payload", MomentWireJson.encodeToJsonElement(MomentSavePayload.serializer(), payload)) },
                ).decodeAs<String>()

        override suspend fun completePebble(payload: PebbleCompletePayload): String =
            supabase.client.postgrest
                .rpc(
                    "complete_pebble",
                    buildJsonObject { put("payload", MomentWireJson.encodeToJsonElement(PebbleCompletePayload.serializer(), payload)) },
                ).decodeAs<String>()

        override suspend fun setAudience(
            momentId: String,
            sharing: MomentSharing,
        ) {
            supabase.client.postgrest.rpc("set_moment_audience", momentAudienceParams(momentId, sharing))
        }

        override suspend fun setMomentSouls(
            momentId: String,
            soulIds: List<String>,
        ) {
            supabase.client.postgrest.rpc("set_moment_souls", momentSoulsParams(momentId, soulIds))
        }

        override suspend fun deletePebble(pebbleId: String) {
            supabase.client.postgrest.rpc("delete_pebble", buildJsonObject { put("p_pebble_id", pebbleId) })
        }

        override suspend fun deleteMoment(momentId: String) {
            val result =
                supabase.client.postgrest
                    .rpc("delete_moment", buildJsonObject { put("p_moment_id", momentId) })
                    .decodeAs<DeleteMomentResult>()
            // A half-finished completion of a deleted moment can never be resumed (A-5).
            completeSnapshots.clear(momentId)
            // The rows are gone server-side; the files must follow even if the
            // caller leaves. Best-effort: the orphan sweep is the backstop.
            withContext(NonCancellable) {
                result.storagePaths.forEach { snapFiles.deleteFiles(storagePrefix = it) }
                result.voiceStoragePaths.forEach { voiceFiles.delete(it) }
            }
        }

        override suspend fun karmaTotal(pebbleId: String): Int? =
            runCatchingCancellable {
                supabase.client
                    .from("karma_events")
                    .select(Columns.raw("delta")) {
                        filter { eq("ref_id", pebbleId) }
                    }.decodeList<KarmaDeltaRow>()
                    .sumOf { it.delta }
            }.onFailure { logFailure(TAG, "karma total read failed for $pebbleId", it, Log.WARN) }
                .getOrNull()

        /** Mirrors `functions/_shared/karma-delta.ts`: newest row for (ref_id, reason). */
        override suspend fun karmaDelta(
            pebbleId: String,
            reason: KarmaReason,
        ): Int? =
            runCatchingCancellable {
                supabase.client
                    .from("karma_events")
                    .select(Columns.raw("delta")) {
                        filter {
                            eq("ref_id", pebbleId)
                            eq("reason", reason.wire())
                        }
                        order("created_at", Order.DESCENDING)
                        limit(1)
                    }.decodeList<KarmaDeltaRow>()
                    .firstOrNull()
                    ?.delta
            }.onFailure { logFailure(TAG, "karma read-back failed for $pebbleId", it, Log.WARN) }
                .getOrNull()

        companion object {
            private const val TAG = "moment-write"

            internal fun KarmaReason.wire(): String =
                when (this) {
                    KarmaReason.PEBBLE_CREATED -> "pebble_created"
                    KarmaReason.PEBBLE_ENRICHED -> "pebble_enriched"
                }
        }
    }

/** `p_connection_ids` is sent for `people` only: the server refuses ids at any other level. Pure; JVM-tested. */
internal fun momentAudienceParams(
    momentId: String,
    sharing: MomentSharing,
): JsonObject =
    buildJsonObject {
        put("p_moment_id", momentId)
        put("p_audience", sharing.level.wire)
        if (sharing.level == MomentAudience.PEOPLE) {
            putJsonArray("p_connection_ids") { sharing.connectionIds.sorted().forEach { add(it) } }
        }
        put("p_share_photos", sharing.photosShared)
    }

/** Lowercased, as the database writes ids. Pure; JVM-tested. */
internal fun momentSoulsParams(
    momentId: String,
    soulIds: List<String>,
): JsonObject =
    buildJsonObject {
        put("p_moment_id", momentId.lowercase())
        putJsonArray("p_soul_ids") { soulIds.forEach { add(it.lowercase()) } }
    }

@Serializable
internal data class DeleteMomentResult(
    @SerialName("storage_paths")
    val storagePaths: List<String> = emptyList(),
    /** The moment's voice object, absent from a reply that predates voice notes. */
    @SerialName("voice_storage_paths")
    val voiceStoragePaths: List<String> = emptyList(),
)

@Serializable
private data class KarmaDeltaRow(
    val delta: Int,
)
