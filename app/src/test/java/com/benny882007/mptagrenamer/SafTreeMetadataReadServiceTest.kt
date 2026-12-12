package com.benny882007.mptagrenamer

import android.net.Uri
import com.benny882007.mptagrenamer.core.metadata.MetadataReadFailure
import com.benny882007.mptagrenamer.core.metadata.MetadataReadResult
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import java.io.IOException
import java.nio.charset.Charset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafTreeMetadataReadServiceTest {

    private val treeUri = Uri.parse("content://provider/tree/root")
    private val first = Mp3Document(
        Uri.parse("content://provider/document/first.mp3"),
        "first.mp3",
        canRename = true
    )
    private val second = Mp3Document(
        Uri.parse("content://provider/document/second.mp3"),
        "second.mp3",
        canRename = false
    )

    @Test
    fun readsEveryDocumentInTraversalOrderWithPerFileCharset() = runBlocking {
        val reads = mutableListOf<Pair<Uri, Charset?>>()
        val results = mutableListOf<SafTreeFileMetadataResult>()
        val service = SafTreeMetadataReadService(
            forEachMp3 = { requestedTree, onMp3 ->
                assertEquals(treeUri, requestedTree)
                onMp3(first)
                onMp3(second)
            },
            readDocument = { uri, charset ->
                reads += uri to charset
                SafMetadataReadResult(MetadataReadResult.UnsupportedFile, null)
            }
        )

        val processed = service.read(
            treeUri = treeUri,
            charsetNameFor = { uri ->
                if (uri == first.uri) "windows-1251" else null
            },
            charsetResolver = Charset::forName,
            onResult = { results += it }
        )

        assertEquals(2, processed)
        assertEquals(listOf(first, second), results.map { it.document })
        assertEquals(listOf(first.uri, second.uri), reads.map { it.first })
        assertEquals(Charset.forName("windows-1251"), reads[0].second)
        assertNull(reads[1].second)
        assertEquals("windows-1251", results[0].charsetNameUsed)
        assertNull(results[1].charsetNameUsed)
    }

    @Test
    fun recordsOneFailureForAFileAndContinuesWithNextDocument() = runBlocking {
        val results = mutableListOf<SafTreeFileMetadataResult>()
        val service = SafTreeMetadataReadService(
            forEachMp3 = { _, onMp3 ->
                onMp3(first)
                onMp3(second)
            },
            readDocument = { uri, _ ->
                if (uri == first.uri) throw IOException("simulated per-file failure")
                SafMetadataReadResult(MetadataReadResult.UnsupportedFile, null)
            }
        )

        val processed = service.read(
            treeUri = treeUri,
            charsetNameFor = { null },
            charsetResolver = Charset::forName,
            onResult = { results += it }
        )

        assertEquals(2, processed)
        assertEquals(2, results.size)
        assertEquals(
            MetadataReadResult.Failure(MetadataReadFailure.IoError),
            results[0].result.raw
        )
        assertEquals(MetadataReadResult.UnsupportedFile, results[1].result.raw)
    }

    @Test
    fun cancellationFromResultConsumerStopsFurtherReads() = runBlocking {
        var readCount = 0
        val service = SafTreeMetadataReadService(
            forEachMp3 = { _, onMp3 ->
                onMp3(first)
                onMp3(second)
            },
            readDocument = { _, _ ->
                readCount++
                SafMetadataReadResult(MetadataReadResult.UnsupportedFile, null)
            }
        )

        assertThrows(CancellationException::class.java) {
            runBlocking {
                service.read(
                    treeUri = treeUri,
                    charsetNameFor = { null },
                    charsetResolver = Charset::forName,
                    onResult = { throw CancellationException("stop batch") }
                )
            }
        }
        assertEquals(1, readCount)
    }
}
