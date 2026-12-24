package app.openpay.wallet.data.face

import app.openpay.wallet.domain.usecase.IssuerArtSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DefaultIssuerArtRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private var now = 1_700_000_000_000L
    private val ttl = 60_000L
    private val first = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
    private val second = byteArrayOf(12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1)

    private fun repository(
        source: IssuerArtSource?,
        cacheDir: File = File(temp.root, "cache"),
    ) = DefaultIssuerArtRepository(
        source = source,
        cacheDir = cacheDir,
        ioDispatcher = Dispatchers.Unconfined,
        clock = { now },
        ttlMillis = ttl,
    )

    @Test
    fun freshCacheAvoidsNetworkAndStaleCacheIsServedOffline() = runBlocking {
        val source = FakeArtSource()
        val repo = repository(source)

        val fetched = repo.obtain("gate", allowNetwork = true)
        assertArrayEquals(first, fetched)
        assertEquals(1, source.calls)
        assertEquals("gate", source.lastIssuer)

        val fromFreshCache = repo.obtain("gate", allowNetwork = false)
        assertArrayEquals(first, fromFreshCache)
        assertEquals("fresh cache must not call the source", 1, source.calls)

        now += ttl + 1
        val staleOffline = repo.obtain("gate", allowNetwork = false)
        assertArrayEquals(first, staleOffline)
        assertEquals("offline mode must not call the source even for stale cache", 1, source.calls)
    }

    @Test
    fun staleCacheRefreshesOnlyWhenAllowedAndFallsBackOnFailure() = runBlocking {
        val source = FakeArtSource()
        val repo = repository(source)
        assertArrayEquals(first, repo.obtain("gate", allowNetwork = true))
        now += ttl + 1

        source.answer = second
        source.failure = true
        val fallback = repo.obtain("gate", allowNetwork = true)
        assertArrayEquals("network failure must keep stale cache", first, fallback)
        assertEquals(2, source.calls)
        assertArrayEquals(first, File(temp.root, "cache/art-gate.bin").readBytes())

        source.failure = false
        val refreshed = repo.obtain("gate", allowNetwork = true)
        assertArrayEquals(second, refreshed)
        assertEquals(3, source.calls)
        assertArrayEquals(second, File(temp.root, "cache/art-gate.bin").readBytes())

        assertArrayEquals(second, repo.obtain("gate", allowNetwork = false))
        assertEquals("newly refreshed cache is fresh", 3, source.calls)
    }

    @Test
    fun nullOrEmptyFetchFallsBackToCachedBytes() = runBlocking {
        val source = FakeArtSource()
        val repo = repository(source)
        assertArrayEquals(first, repo.obtain("gate", allowNetwork = true))
        now += ttl + 1
        source.answer = null
        assertArrayEquals(first, repo.obtain("gate", allowNetwork = true))
        assertEquals(2, source.calls)

        val noSource = repository(null, cacheDir = File(temp.root, "empty"))
        assertNull(noSource.obtain("gate", allowNetwork = true))
    }

    @Test
    fun invalidIdsAreRejectedWithoutNetworkAndClearCacheIsScoped() = runBlocking {
        val source = FakeArtSource()
        val cacheDir = File(temp.root, "cache")
        val repo = repository(source, cacheDir)

        for (bad in listOf("", "../gate", "gate/other", "gate?x=1", ".hidden", "a".repeat(65))) {
            assertNull("should reject '$bad'", repo.obtain(bad, allowNetwork = true))
        }
        assertEquals(0, source.calls)
        assertFalse(cacheDir.exists())

        cacheDir.mkdirs()
        File(cacheDir, "keep.txt").writeText("keep")
        val oldArt = File(cacheDir, "art-gate.bin").also { it.writeBytes(first) }
        repo.clearCache()
        assertFalse(oldArt.exists())
        assertTrue(File(cacheDir, "keep.txt").isFile)
    }

    private class FakeArtSource : IssuerArtSource {
        var answer: ByteArray? = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        var failure: Boolean = false
        var calls: Int = 0
            private set
        var lastIssuer: String? = null
            private set

        override suspend fun fetch(issuerId: String): ByteArray? {
            calls++
            lastIssuer = issuerId
            if (failure) throw IOException("simulated offline")
            return answer
        }
    }
}
