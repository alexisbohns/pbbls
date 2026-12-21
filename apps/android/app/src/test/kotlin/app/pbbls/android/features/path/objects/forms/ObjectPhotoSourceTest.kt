package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.testing.PIXEL_TEST_SDK
import coil3.request.ImageRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectPhotoSourceTest {
    @get:Rule
    val compose = createComposeRule()

    private fun cache(provider: SignedUrlProviding) = SnapURLCache(provider, CoroutineScope(SupervisorJob()), nowMillis = { 0L })

    @Test
    fun `no cache in the composition signs nothing`() =
        runTest {
            assertNull(ObjectPhotoSource.sign(null, "owner/moment/photo"))
        }

    @Test
    fun `a signing error is swallowed and yields no urls`() =
        runTest {
            val failing =
                object : SignedUrlProviding {
                    override suspend fun signedUrls(storagePrefix: String): SnapUrls = throw IllegalStateException("offline")
                }
            assertNull(ObjectPhotoSource.sign(cache(failing), "owner/moment/photo"))
        }

    @Test
    fun `a signed path yields its urls`() =
        runTest {
            val provider =
                object : SignedUrlProviding {
                    override suspend fun signedUrls(storagePrefix: String) = SnapUrls("https://x/original", "https://x/thumb")
                }
            assertEquals(SnapUrls("https://x/original", "https://x/thumb"), ObjectPhotoSource.sign(cache(provider), "owner/moment/photo"))
        }

    private fun host(
        cache: SnapURLCache?,
        path: () -> String?,
        seen: (ImageRequest?) -> Unit,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalSnapURLCache provides cache) {
                seen(rememberObjectPhotoRequest(path()))
            }
        }
    }

    @Test
    fun `no cache in the composition gives no request`() {
        var request: ImageRequest? = null
        host(cache = null, path = { "owner/moment/photo" }, seen = { request = it })
        compose.waitForIdle()
        assertNull(request)
    }

    @Test
    fun `a null path gives no request`() {
        var request: ImageRequest? = null
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls("https://x/$storagePrefix", "https://x/thumb")
            }
        host(cache = cache(provider), path = { null }, seen = { request = it })
        compose.waitForIdle()
        assertNull(request)
    }

    @Test
    fun `a new path shows no photo while it signs`() {
        val gate = CompletableDeferred<SnapUrls>()
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String): SnapUrls =
                    if (storagePrefix == "a") SnapUrls("https://x/a", "https://x/a-thumb") else gate.await()
            }
        var path by mutableStateOf<String?>("a")
        var request: ImageRequest? = null
        host(cache(provider), { path }, { request = it })
        compose.waitUntil(5_000) { request != null }
        assertEquals("https://x/a", request?.data)
        path = "b"
        compose.waitForIdle()
        assertNull("the previous moment's photo must not show while the next signs", request)
        gate.complete(SnapUrls("https://x/b", "https://x/b-thumb"))
        compose.waitUntil(5_000) { request != null }
        assertEquals("https://x/b", request?.data)
    }

    @Test
    fun `a load failure logs once per path, as its class only`() {
        ObjectPhotoSource.forgetLogged()
        ShadowLog.reset()
        val secret = "https://x/original?token=SECRET"
        repeat(3) { ObjectPhotoSource.loadFailed("owner/moment/load", java.io.IOException(secret)) }
        // The signed url changes with every signing, so it is not the key: the same path under a new url is the same failure.
        ObjectPhotoSource.loadFailed("owner/moment/load", java.io.IOException("https://x/original?token=OTHER"))
        val logs = ShadowLog.getLogs().filter { it.tag == "objects" }
        assertEquals(1, logs.size)
        assertEquals("object photo failed to load: IOException", logs.single().msg)
        assertNull(logs.single().throwable)
    }
}
