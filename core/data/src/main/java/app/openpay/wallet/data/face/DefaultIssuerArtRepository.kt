package app.openpay.wallet.data.face

import app.openpay.wallet.domain.repositories.IssuerArtRepository
import app.openpay.wallet.domain.usecase.IssuerArtSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Public issuer art cache. [obtain] returns fresh cached bytes without any network call. It
 * only attempts the network when [allowNetwork] is true, and always falls back to cached bytes
 * (even stale) or null on failure, timeout or invalid content.
 */
class DefaultIssuerArtRepository(
    private val source: IssuerArtSource?,
    private val cacheDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) : IssuerArtRepository {
    override suspend fun obtain(issuerId: String, allowNetwork: Boolean): ByteArray? = withContext(ioDispatcher) {
        if (!ISSUER_ID.matches(issuerId)) return@withContext null
        val destination = File(cacheDir, "art-$issuerId.bin")
        var cached: ByteArray? = null
        var fresh = false
        if (destination.isFile && destination.length() in 1..MAX_ART_BYTES) {
            val bytes = runCatching { destination.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                cached = bytes
                val age = clock() - destination.lastModified()
                fresh = age in 0..ttlMillis
            }
        }
        if (cached != null && fresh) return@withContext cached
        if (!allowNetwork || source == null) return@withContext cached

        val fetched = try {
            source.fetch(issuerId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
        if (fetched == null || fetched.isEmpty() || fetched.size > MAX_ART_BYTES) {
            return@withContext cached
        }
        cacheDir.mkdirs()
        val temp = File(cacheDir, ".art-${UUID.randomUUID()}.tmp")
        return@withContext try {
            temp.writeBytes(fetched)
            temp.setLastModified(clock())
            try {
                // File.renameTo cannot replace an existing file on Windows. Move with
                // REPLACE_EXISTING (atomically when the filesystem supports it) so a stale
                // cache can actually be refreshed; a failed move keeps the previous cache.
                try {
                    Files.move(
                        temp.toPath(),
                        destination.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (error: AtomicMoveNotSupportedException) {
                    Files.move(
                        temp.toPath(),
                        destination.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
                destination.setLastModified(clock())
                fetched
            } catch (error: IOException) {
                cached
            }
        } catch (error: Exception) {
            fetched
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    override suspend fun clearCache() {
        withContext(ioDispatcher) {
            cacheDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("art-") && it.name.endsWith(".bin") }
                ?.forEach { it.delete() }
        }
    }

    private companion object {
        val ISSUER_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        const val MAX_ART_BYTES = 512 * 1024
        const val DEFAULT_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
