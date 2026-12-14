package com.benny882007.mptagrenamer

import android.icu.text.Transliterator
import android.icu.util.VersionInfo
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil

/**
 * Device-side diagnostic only. It records platform ICU behavior and timing;
 * it deliberately does not assert linguistic output or add a production dependency.
 *
 * Run: ./gradlew :app:connectedDebugAndroidTest
 * Read: adb logcat -d -s PlatformIcuDiagnostics:I
 */
@RunWith(AndroidJUnit4::class)
class PlatformIcuDiagnosticsTest {

    @Test
    fun collectPlatformIcuDiagnostics() {
        assertTrue("This diagnostic requires Android 15/API 35+", Build.VERSION.SDK_INT >= 35)

        val availableIds = mutableListOf<String>()
        val enumeration = Transliterator.getAvailableIDs()
        while (enumeration.hasMoreElements()) availableIds += enumeration.nextElement()
        availableIds.sort()

        val corpus = linkedMapOf(
            "russian" to listOf("Привет мир", "Щука", "Ёлка", "Подъезд", "съешь ещё этих мягких булок"),
            "german" to listOf("Größe", "München", "Straße", "Ärger", "Fußgängerzone"),
            "japanese_kana" to listOf("こんにちは", "さくら", "カタカナ", "スーパー", "ちょっと"),
            "japanese_kanji" to listOf("東京", "日本語", "山田太郎", "漢字かな交じり文", "東京都新宿区"),
            "english" to listOf("Hello world", "Don't stop", "The quick brown fox", "Björk", "co-operate")
        )

        val candidateIds = listOf(
            "Any-Latin", "Cyrillic-Latin", "Russian-Latin",
            "Katakana-Latin", "Hiragana-Latin", "Japanese-Latin", "Han-Latin",
            "Katakana-Latin/BGN", "ja_Hrkt-ja_Latn/BGN", "Han-Latin/Names"
        )
        val presentCandidates = candidateIds.filter { it in availableIds }

        val report = JSONObject()
            .put("apiLevel", Build.VERSION.SDK_INT)
            .put("release", Build.VERSION.RELEASE)
            .put("device", Build.DEVICE)
            .put("manufacturer", Build.MANUFACTURER)
            .put("model", Build.MODEL)
            .put("buildFingerprint", Build.FINGERPRINT)
            .put("icuVersion", VersionInfo.ICU_VERSION.toString())
            .put("availableTransliteratorIds", JSONArray(availableIds))
            .put("candidateIdsPresent", JSONArray(presentCandidates))

        val outputs = JSONObject()
        presentCandidates.forEach { id ->
            val transliterator = runCatching { Transliterator.getInstance(id) }.getOrNull()
                ?: return@forEach
            val languageResults = JSONObject()
            corpus.forEach { (language, values) ->
                languageResults.put(language, JSONArray(values.map(transliterator::transliterate)))
            }
            outputs.put(id, languageResults)
        }
        report.put("corpusOutputs", outputs)

        val runBenchmark = InstrumentationRegistry.getArguments()
            .getString("runBenchmark")?.toBooleanStrictOrNull() ?: false

        val benchmarkIds = presentCandidates.filter {
            it in setOf(
                "Any-Latin", "Cyrillic-Latin", "Katakana-Latin", "Hiragana-Latin",
                "Japanese-Latin", "Han-Latin", "Katakana-Latin/BGN",
                "ja_Hrkt-ja_Latn/BGN", "Han-Latin/Names"
            )
        }
        if (runBenchmark) {
            report.put("benchmarks", JSONArray().apply {
            benchmarkIds.forEach { id ->
                val initStart = SystemClock.elapsedRealtimeNanos()
                val transliterator = runCatching { Transliterator.getInstance(id) }.getOrNull()
                    ?: return@forEach
                val instanceCreationNanos = SystemClock.elapsedRealtimeNanos() - initStart
                val inputs = corpus.values.flatten()
                repeat(200) { transliterator.transliterate(inputs[it % inputs.size]) }

                val batchResults = JSONArray()
                listOf(50, 500, 5_000, 20_000).forEach { batchSize ->
                    val batch = List(batchSize) { inputs[it % inputs.size] }
                    val repetitions = if (batchSize >= 20_000) 3 else 7
                    val timings = LongArray(repetitions)
                    val runtime = Runtime.getRuntime()
                    val heapBefore = runtime.totalMemory() - runtime.freeMemory()
                    val gcBefore = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1L

                    repeat(repetitions) { sample ->
                        val started = SystemClock.elapsedRealtimeNanos()
                        var checksum = 0
                        batch.forEach { checksum += transliterator.transliterate(it).length }
                        timings[sample] = SystemClock.elapsedRealtimeNanos() - started
                        check(checksum >= 0)
                    }

                    val heapAfter = runtime.totalMemory() - runtime.freeMemory()
                    val gcAfter = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1L
                    val sorted = timings.sorted()
                    val p95Index = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(sorted.indices)
                    val median = sorted[sorted.size / 2]
                    batchResults.put(
                        JSONObject()
                            .put("batchSize", batchSize)
                            .put("repetitions", repetitions)
                            .put("medianBatchNanos", median)
                            .put("p95BatchNanos", sorted[p95Index])
                            .put("medianNanosPerString", median / batchSize)
                            .put("heapUsedDeltaBytes", heapAfter - heapBefore)
                            .put("gcCountDelta", if (gcBefore >= 0 && gcAfter >= 0) gcAfter - gcBefore else JSONObject.NULL)
                    )
                }
                this@apply.put(
                    JSONObject()
                        .put("id", id)
                        .put("instanceCreationNanos", instanceCreationNanos)
                        .put("batches", batchResults)
                )
            }
            })
        } else {
            report.put("benchmarks", JSONArray())
                .put("benchmarkSkippedReason", "Disabled by default; pass runBenchmark=true on a physical device for performance measurements")
        }

        val serialized = report.toString()
        val chunks = serialized.chunked(LOG_CHUNK_SIZE)
        chunks.forEachIndexed { index, chunk ->
            Log.i(TAG, "part=${index + 1}/${chunks.size} $chunk")
        }
    }

    private companion object {
        const val TAG = "PlatformIcuDiagnostics"
        const val LOG_CHUNK_SIZE = 3_000
    }
}
