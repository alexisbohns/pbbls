package app.pbbls.android.testing

import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import kotlinx.coroutines.CoroutineScope

/** The photo ratios of a phone where no photo can be read: each one is answered null, and nothing is fetched. */
fun noSnapRatios(scope: CoroutineScope): SnapAspectCache {
    val urls =
        object : SignedUrlProviding {
            override suspend fun signedUrls(storagePrefix: String) = error("no photo is stored here")
        }
    return SnapAspectCache(SnapURLCache(urls, scope, nowMillis = { 0L }), scope, SnapBoundsDecoder { null })
}
