package com.kura.sorter.ml

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.sqrt

@RunWith(AndroidJUnit4::class)
class BackendParityTest {

    private class Row(val name: String, val embedding: FloatArray, val decision: RoutingDecision, val ms: Long)

    @Test
    fun backendMatchesCpu() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val count = args.getString("count")?.toInt() ?: 40
        val other = args.getString("other") ?: "htp"
        val dirs = (args.getString("dirs") ?: "/sdcard/Download,/sdcard/Pictures").split(',')
        val exts = setOf("jpg", "jpeg", "png", "webp")
        val files = dirs.flatMap { d ->
            File(d).listFiles { f -> f.isFile && f.length() > 0 && f.extension.lowercase() in exts }
                ?.sortedBy { it.name }.orEmpty()
        }
        val step = maxOf(1, files.size / count)
        val picked = files.filterIndexed { i, _ -> i % step == 0 }.take(count)
        assertTrue("no images found in $dirs", picked.isNotEmpty())

        val dump = args.getString("dump") == "1"
        val dumpDir = File(ctx.cacheDir, "parity").apply { if (dump) { deleteRecursively(); mkdirs() } }

        fun run(backend: String): Pair<String, List<Row>> = OnnxImageClassifier(ctx).use { c ->
            c.open(backend)
            val seeds = c.loadSeeds(emptyList())
            val dim = c.manifest.embeddingDim
            val rows = picked.mapIndexedNotNull { i, f ->
                runCatching {
                    val pre = c.preprocess(f)
                    val t0 = System.currentTimeMillis()
                    val r = c.classifyPreprocessed(pre, seeds, 0.45f, 0.10f, 0.22f)
                    val emb = KnnMemory.decodeFp16(r.embeddingFp16, dim)
                    if (dump) {
                        val inFile = File(dumpDir, "$i.in")
                        if (!inFile.exists()) inFile.writeBytes(floatsLe(pre.tensorInput))
                        File(dumpDir, "$i.$backend").writeBytes(floatsLe(emb))
                        File(dumpDir, "$i.meta").writeText("${f.name}\t${pre.origW}\t${pre.origH}\n")
                    }
                    Row(f.name, emb, r.decision, System.currentTimeMillis() - t0)
                }.getOrNull()
            }
            c.activeBackend to rows
        }

        val (cpuName, cpu) = run("cpu")
        val (otherName, oth) = run(other)
        val byName = oth.associateBy { it.name }

        var sameBucket = 0
        var sameClass = 0
        var minCos = 1.0
        var sumCos = 0.0
        val diffs = StringBuilder()
        val pairs = cpu.mapNotNull { a -> byName[a.name]?.let { a to it } }
        for ((a, b) in pairs) {
            val cos = cosine(a.embedding, b.embedding)
            sumCos += cos
            if (cos < minCos) minCos = cos
            if (a.decision.bucketKey == b.decision.bucketKey) sameBucket++
            else diffs.append("  ${a.name}: $cpuName=${a.decision.bucketKey}(${"%.3f".format(a.decision.confidence)},m=${"%.3f".format(a.decision.margin)}) $otherName=${b.decision.bucketKey}(${"%.3f".format(b.decision.confidence)},m=${"%.3f".format(b.decision.margin)}) cos=${"%.5f".format(cos)}\n")
            if (a.decision.predictedClass == b.decision.predictedClass) sameClass++
        }
        val n = pairs.size
        val report = buildString {
            append("parity $cpuName vs $otherName on $n images\n")
            append("bucket agree $sameBucket/$n, class agree $sameClass/$n\n")
            append("cosine mean ${"%.5f".format(sumCos / maxOf(1, n))}, min ${"%.5f".format(minCos)}\n")
            append("ms/img $cpuName ${cpu.map { it.ms }.average().toLong()}, $otherName ${oth.map { it.ms }.average().toLong()}\n")
            if (diffs.isNotEmpty()) append("disagreements:\n").append(diffs)
        }
        report.lines().forEach { Log.i("KuraParity", it) }
        File(ctx.cacheDir, "parity.txt").writeText(report)
        assertTrue("only $n of ${picked.size} images compared", n >= picked.size / 2)
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        return dot / (sqrt(na) * sqrt(nb))
    }

    private fun floatsLe(a: FloatArray): ByteArray {
        val bb = java.nio.ByteBuffer.allocate(a.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(a)
        return bb.array()
    }
}
