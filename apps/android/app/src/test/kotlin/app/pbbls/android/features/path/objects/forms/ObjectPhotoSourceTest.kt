package app.pbbls.android.features.path.objects.forms

import android.app.Application
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class ObjectPhotoSourceTest {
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
}
