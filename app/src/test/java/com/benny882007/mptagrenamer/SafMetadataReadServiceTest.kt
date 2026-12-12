package com.benny882007.mptagrenamer

import android.net.Uri
import com.benny882007.mptagrenamer.core.metadata.Id3v1TagReadResult
import com.benny882007.mptagrenamer.core.metadata.Id3v2ScanOutcome
import com.benny882007.mptagrenamer.core.metadata.MetadataReadFailure
import com.benny882007.mptagrenamer.core.metadata.MetadataReadResult
import com.benny882007.mptagrenamer.core.metadata.Mp3MetadataReader
import com.benny882007.mptagrenamer.core.metadata.RandomAccessByteSource
import java.io.IOException
import java.nio.charset.Charset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafMetadataReadServiceTest {

    @Test
    fun closesSourceAfterSuccessfulReadAndReturnsResolvedMetadata() = runBlocking {
        val source = RecordingSource()
        val reader = object : Mp3MetadataReader {
            override suspend fun read(
                source: RandomAccessByteSource,
                id3v1LegacyCharset: Charset?
            ) = MetadataReadResult.Success(
                id3v1 = Id3v1TagReadResult.NotPresent,
                id3v2 = Id3v2ScanOutcome.NotPresent
            )
        }
        val service = SafMetadataReadService({ source }, reader)

        val result = service.read(Uri.parse("content://provider/document/song.mp3"))

        assertTrue(source.closed)
        assertTrue(result.raw is MetadataReadResult.Success)
        assertEquals(emptyList<String>(), result.metadata?.title?.let { field ->
            (field.selected as? com.benny882007.mptagrenamer.core.domain.MetadataFieldState.Decoded)?.values
                ?: emptyList()
        })
        assertNull(result.metadata?.title?.alternatives?.firstOrNull())
    }

    @Test
    fun closesSourceAndClassifiesUnexpectedReaderFailure() = runBlocking {
        val source = RecordingSource()
        val reader = object : Mp3MetadataReader {
            override suspend fun read(
                source: RandomAccessByteSource,
                id3v1LegacyCharset: Charset?
            ): MetadataReadResult {
                throw IllegalStateException("simulated parser failure")
            }
        }
        val service = SafMetadataReadService({ source }, reader)

        val result = service.read(Uri.parse("content://provider/document/song.mp3"))

        assertTrue(source.closed)
        assertEquals(
            MetadataReadResult.Failure(MetadataReadFailure.IoError),
            result.raw
        )
        assertNull(result.metadata)
    }

    @Test
    fun closesSourceAndClassifiesReaderIoFailure() = runBlocking {
        val source = RecordingSource()
        val reader = object : Mp3MetadataReader {
            override suspend fun read(
                source: RandomAccessByteSource,
                id3v1LegacyCharset: Charset?
            ): MetadataReadResult {
                throw IOException("simulated read failure")
            }
        }
        val service = SafMetadataReadService({ source }, reader)

        val result = service.read(Uri.parse("content://provider/document/song.mp3"))

        assertTrue(source.closed)
        assertEquals(
            MetadataReadResult.Failure(MetadataReadFailure.IoError),
            result.raw
        )
        assertNull(result.metadata)
    }

    private class RecordingSource : RandomAccessByteSource {
        var closed = false
        override val size: Long = 0

        override fun read(offset: Long, length: Int): ByteArray = ByteArray(0)

        override fun close() {
            closed = true
        }
    }
}
