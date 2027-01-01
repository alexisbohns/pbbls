package app.pbbls.android.features.path.objects.forms

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.logFailure
import coil3.compose.LocalPlatformContext
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * The seam a model signs its photo through: [LocalSnapURLCache] in, a model Coil
 * can load out. Nothing here retries: a photo that cannot be signed (offline, no
 * cache in the composition, a signing error) logs once per path and the object draws
 * its bed.
 */
internal object ObjectPhotoSource {
    private const val TAG = "objects"
    private const val LOGGED_LIMIT = 256

    private val logged = LinkedHashSet<String>()

    /** True the first time [key] is seen: a failure logs once per path, not once per composition. */
    internal fun firstTime(key: String): Boolean =
        synchronized(logged) {
            if (logged.size >= LOGGED_LIMIT) logged.clear()
            logged.add(key)
        }

    /** Forgets what was logged, so a test sees a path's failure again. */
    @VisibleForTesting
    internal fun forgetLogged() = synchronized(logged) { logged.clear() }

    /**
     * Logs a photo's failure to load (a decode or network error Coil reports) once per [storagePath]: the signed url
     * changes with every signing, so it is no key. The message is the error's class only, never its text, which may
     * carry the signed url and its token.
     */
    internal fun loadFailed(
        storagePath: String,
        error: Throwable,
    ) {
        if (firstTime("load|$storagePath")) Log.w(TAG, "object photo failed to load: ${error::class.java.simpleName}")
    }

    /** The signed URLs for [storagePath], or null when there is no cache or signing failed (logged). */
    suspend fun sign(
        cache: SnapURLCache?,
        storagePath: String,
    ): SnapUrls? {
        if (cache == null) {
            if (firstTime("nocache|$storagePath")) Log.w(TAG, "photo not signed: no SnapURLCache in the composition")
            return null
        }
        return runCatchingCancellable { cache.signedUrls(storagePath) }
            .onFailure { if (firstTime("failed|$storagePath")) logFailure(TAG, "photo not signed", it) }
            .getOrNull()
    }

    /**
     * The request Coil loads: the original, with the thumb as the placeholder it already holds. No crossfade, whatever
     * the app's loader sets: iOS sets the photo with no animation, an object at rest animates nothing, and a fade would
     * leave the bed showing through a half-transparent picture under the silver tone for its length.
     */
    fun request(
        context: coil3.PlatformContext,
        urls: SnapUrls,
    ): ImageRequest =
        ImageRequest
            .Builder(context)
            .data(urls.original)
            .placeholderMemoryCacheKey(MemoryCache.Key(urls.thumb))
            .crossfade(false)
            .build()
}

/**
 * The signed urls for a photo's storage path; null while it signs, when
 * [storagePath] is null, and for good when signing failed. The signing runs once
 * per path and is keyed on it, so a recomposition never signs again. The signed
 * urls are held with the path they belong to, so a reused composition given
 * another path shows no photo (never the previous moment's) while the new one
 * signs.
 */
@Composable
internal fun rememberSignedSnapUrls(storagePath: String?): SnapUrls? {
    val cache = LocalSnapURLCache.current
    val signed by produceState<Pair<String, SnapUrls>?>(initialValue = null, storagePath, cache) {
        value = null
        val path = storagePath ?: return@produceState
        value = ObjectPhotoSource.sign(cache, path)?.let { path to it }
    }
    return signed?.takeIf { it.first == storagePath }?.second
}

/** The Coil request for a photo's storage path, once signed (see [rememberSignedSnapUrls]); null until then. */
@Composable
fun rememberObjectPhotoRequest(storagePath: String?): ImageRequest? {
    val context = LocalPlatformContext.current
    val urls = rememberSignedSnapUrls(storagePath)
    return remember(urls, context) { urls?.let { ObjectPhotoSource.request(context, it) } }
}
