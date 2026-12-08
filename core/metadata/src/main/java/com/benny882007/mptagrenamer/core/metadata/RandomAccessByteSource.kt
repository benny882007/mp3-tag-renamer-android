package com.benny882007.mptagrenamer.core.metadata

import java.io.Closeable
import java.io.IOException

/**
 * Read-only random-access view of a document.
 *
 * Implementations must return exactly [length] bytes or throw an exception.
 * They must not silently return a short buffer. Calls may be made repeatedly and
 * in arbitrary order. The caller owns the source and must close it.
 */
interface RandomAccessByteSource : Closeable {
    /** Current document length in bytes. */
    val size: Long

    /**
     * Reads exactly [length] bytes starting at [offset].
     *
     * @throws IllegalArgumentException for negative or out-of-range arguments.
     * @throws java.io.EOFException if the underlying document becomes shorter mid-read.
     * @throws java.io.IOException for access or I/O failures.
     */
    fun read(offset: Long, length: Int): ByteArray
}


/**
 * The source exists but cannot provide the random-access operations required by metadata readers.
 * Kept in the metadata boundary so storage implementations can report this without
 * introducing a reverse dependency from metadata to storage.
 */
class UnsupportedRandomAccessException(message: String, cause: Throwable? = null) :
    IOException(message, cause)
