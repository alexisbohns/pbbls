package app.pbbls.android.features.path.spine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `StonePressRequestsTests`: a press request is state a row claims when it appears, and a claim says whether it won. */
class StonePressRequestsTest {
    @Test
    fun `a request is pending with a rising sequence, and a newer one replaces it`() {
        val requests = StonePressRequests()
        assertNull(requests.pending)
        requests.request("first")
        assertEquals(PressRequest("first", 1), requests.pending)
        requests.request("second")
        assertEquals(PressRequest("second", 2), requests.pending)
    }

    @Test
    fun `claiming a stale request leaves the newer one pending`() {
        val requests = StonePressRequests()
        requests.request("first")
        val stale = requests.pending!!
        requests.request("first")
        assertFalse(requests.claim(stale))
        assertEquals(2, requests.pending?.seq)
    }

    @Test
    fun `claiming the pending request clears it, and cancel clears it too`() {
        val requests = StonePressRequests()
        requests.request("first")
        assertTrue(requests.claim(requests.pending!!))
        assertNull(requests.pending)
        requests.request("second")
        assertNotNull(requests.pending)
        requests.cancel()
        assertNull(requests.pending)
    }

    @Test
    fun `a request is claimed once, the second claim of the same request is refused`() {
        val requests = StonePressRequests()
        requests.request("first")
        val request = requests.pending!!
        assertTrue(requests.claim(request))
        assertFalse(requests.claim(request))
    }
}
