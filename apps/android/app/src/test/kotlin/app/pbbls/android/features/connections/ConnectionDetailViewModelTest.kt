package app.pbbls.android.features.connections

import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedMomentsPage
import app.pbbls.android.core.model.SharedPhoto
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.postgrestException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime

class ConnectionDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val service =
        FakeConnectionsService(connections = listOf(Connection("c-1", "2026-12-01T10:00:00Z", ConnectionPeer("Tom"))))
    private val viewModel = ConnectionDetailViewModel(service)

    private fun moments(vararg ids: String) = ids.map { SharedMoment(id = it, happenedAt = OffsetDateTime.parse("2026-12-20T09:12:00Z")) }

    private fun gone() = postgrestException("not_found", sqlState = "P0002")

    private fun content() = viewModel.uiState.value as ConnectionDetailUiState.Content

    private fun TestScope.open(vararg pages: SharedMomentsPage) {
        if (pages.isNotEmpty()) service.sharedPages = pages.toList()
        viewModel.start("c-1")
        advanceUntilIdle()
    }

    @Test
    fun `opens on the person and their first page`() =
        runTest {
            open(SharedMomentsPage(moments("a", "b"), hasMore = false))

            assertEquals("Tom", content().connection.peer.displayName)
            assertEquals(listOf("a", "b"), content().moments.map { it.id })
            assertEquals(NextPage.NONE, content().next)
        }

    @Test
    fun `someone who is not a connection any more is gone, whichever read says so`() =
        runTest {
            viewModel.start("c-2")
            advanceUntilIdle()
            assertEquals(ConnectionDetailUiState.Gone, viewModel.uiState.value)

            service.failNextPage = gone()
            open()
            assertEquals(ConnectionDetailUiState.Gone, viewModel.uiState.value)
        }

    @Test
    fun `a failed first load offers a retry`() =
        runTest {
            service.failNextPage = IOException("offline")
            open()
            assertTrue(viewModel.uiState.value is ConnectionDetailUiState.Error)

            viewModel.retry()
            advanceUntilIdle()
            assertTrue(content().moments.isEmpty())
        }

    @Test
    fun `the next page continues after the last moment, without repeats`() =
        runTest {
            open(SharedMomentsPage(moments("a", "b"), hasMore = true), SharedMomentsPage(moments("b", "c"), hasMore = false))
            viewModel.loadMore()
            viewModel.loadMore()
            advanceUntilIdle()

            assertEquals(listOf("c-1" to null, "c-1" to "b"), service.sharedMomentsCalls)
            assertEquals(listOf("a", "b", "c"), content().moments.map { it.id })
            assertEquals(NextPage.NONE, content().next)
        }

    @Test
    fun `a full page with nothing readable stops the paging`() =
        runTest {
            open(SharedMomentsPage(moments("a"), hasMore = true), SharedMomentsPage(emptyList(), hasMore = true))
            viewModel.loadMore()
            advanceUntilIdle()

            assertEquals(NextPage.NONE, content().next)
        }

    @Test
    fun `a failed next page keeps the list and can be asked for again`() =
        runTest {
            open(SharedMomentsPage(moments("a"), hasMore = true))
            service.failNextPage = IOException("offline")
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(NextPage.FAILED, content().next)
            assertEquals(1, content().moments.size)

            service.failNextPage = gone()
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(ConnectionDetailUiState.Gone, viewModel.uiState.value)
        }

    @Test
    fun `a failed refresh keeps the list`() =
        runTest {
            open(SharedMomentsPage(moments("a"), hasMore = false))
            service.failNextPage = IOException("offline")
            viewModel.refresh()
            assertTrue(content().isRefreshing)
            advanceUntilIdle()

            assertEquals(listOf("a"), content().moments.map { it.id })
            assertTrue(!content().isRefreshing)
        }

    @Test
    fun `a photo is read once, and one that failed is tried again after a refresh`() =
        runTest {
            open(SharedMomentsPage(moments("a"), hasMore = false))
            val photo = SharedPhoto("p", "u/p")
            assertNull(viewModel.photo(photo))
            assertNull(viewModel.photo(photo))
            assertEquals(1, service.sharedPhotoCalls.size)

            service.sharedPhotos = mapOf("u/p" to byteArrayOf(1))
            viewModel.refresh()
            advanceUntilIdle()
            assertArrayEquals(byteArrayOf(1), viewModel.photo(photo))
            viewModel.photo(photo)
            assertEquals(2, service.sharedPhotoCalls.size)
        }
}
