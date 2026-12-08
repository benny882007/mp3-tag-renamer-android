package com.benny882007.mptagrenamer.core.storage

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.benny882007.mptagrenamer.core.metadata.RandomAccessByteSource
import java.io.Closeable
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Random-access implementation backed by a seekable SAF file descriptor.
 *
 * Providers that expose pipes or otherwise non-seekable descriptors are rejected.
 * Reads are serialized because SeekableByteChannel uses a mutable cursor.
 */
class ChannelRandomAccessByteSource(
    private val channel: SeekableByteChannel,
    private val owner: Closeable = channel
) : RandomAccessByteSource {

    private val lock = Any()

    override val size: Long
        get() = synchronized(lock) {
            ensureOpen()
            channel.size()
        }

    override fun read(offset: Long, length: Int): ByteArray = synchronized(lock) {
        ensureOpen()
        require(offset >= 0) { "Offset must not be negative" }
        require(length >= 0) { "Length must not be negative" }

        val currentSize = channel.size()
        require(offset <= currentSize && length.toLong() <= currentSize - offset) {
            "Requested range is outside the document"
        }
        if (length == 0) return@synchronized ByteArray(0)

        channel.position(offset)
        val buffer = ByteBuffer.allocate(length)
        while (buffer.hasRemaining()) {
            val count = channel.read(buffer)
            if (count < 0) throw EOFException("Document ended before the requested range was read")
            if (count == 0) throw IOException("The document channel returned no data")
        }
        buffer.array()
    }

    override fun close() {
        synchronized(lock) { owner.close() }
    }

    private fun ensureOpen() {
        if (!channel.isOpen) throw IOException("Document source is closed")
    }
}

/**
 * Probes the operations required by the random-access source.
 *
 * Access denial is kept distinct from a provider that exposes a non-seekable channel.
 */
internal fun probeSeekableChannel(channel: SeekableByteChannel) {
    try {
        channel.position(0)
        channel.size()
    } catch (error: SecurityException) {
        throw error
    } catch (error: Exception) {
        throw UnsupportedRandomAccessException(
            "The document provider does not expose a seekable file",
            error
        )
    }
}

/** Thrown when a SAF provider cannot supply a seekable file descriptor. */
class UnsupportedRandomAccessException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

/** Opens a SAF document for bounded random-access reads. */
object SafRandomAccessByteSource {
    @Throws(IOException::class, SecurityException::class)
    fun open(contentResolver: ContentResolver, uri: Uri): RandomAccessByteSource {
        val descriptor = contentResolver.openFileDescriptor(uri, "r")
            ?: throw FileNotFoundException("The document provider returned no file descriptor")
        val input = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
        try {
            val channel = input.channel
            probeSeekableChannel(channel)
            return ChannelRandomAccessByteSource(channel, input)
        } catch (error: Exception) {
            try {
                input.close()
            } catch (_: Exception) {
                // Preserve the original open/probe failure.
            }
            throw error
        }
    }
}
