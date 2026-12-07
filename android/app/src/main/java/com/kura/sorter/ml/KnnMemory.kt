package com.kura.sorter.ml

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

data class KnnSeed(
    val label: String,
    val embedding: FloatArray
)

object KnnMemory {

    fun encodeFp16(vec: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(vec.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vec) {
            buf.putShort(floatToHalf(v))
        }
        return buf.array()
    }

    fun decodeFp16(bytes: ByteArray, dim: Int): FloatArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(dim)
        for (i in 0 until dim) {
            out[i] = halfToFloat(buf.getShort())
        }
        return normalizeL2(out)
    }

    fun normalizeL2(vec: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-8f) return vec
        val out = FloatArray(vec.size)
        for (i in vec.indices) out[i] = vec[i] / norm
        return out
    }

    fun parseSeedsBinary(input: InputStream, classes: List<String>): List<KnnSeed> {
        val raw = input.readBytes()
        if (raw.size < 16) return emptyList()
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        if (!magic.contentEquals("KURA".toByteArray(Charsets.US_ASCII))) return emptyList()
        val version = buf.int
        val count = buf.int
        val dim = buf.int
        if (version != 1 || count <= 0 || dim <= 0) return emptyList()

        val seeds = ArrayList<KnnSeed>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 1 + dim * 2) break
            val labelIdx = buf.get().toInt() and 0xFF
            val vec = FloatArray(dim)
            for (d in 0 until dim) {
                vec[d] = halfToFloat(buf.getShort())
            }
            val label = classes.getOrNull(labelIdx) ?: continue
            seeds.add(KnnSeed(label, normalizeL2(vec)))
        }
        return seeds
    }

    /**
     * Blend ONNX head probabilities with Cosine k-NN over user + Day-1 seeds.
     * Supports custom user buckets dynamically when >= 3 user seeds exist for that bucket.
     */
    fun blend(
        headProbs: FloatArray,
        headClasses: List<String>,
        queryEmbedding: FloatArray,
        seeds: List<KnnSeed>,
        k: Int = 7,
        tau: Float = 0.07f,
        lambda: Float = 0.30f,
        minMaxSim: Float = 0.72f
    ): Pair<List<String>, FloatArray> {
        val extraClasses = seeds.map { it.label }.distinct().filter { it !in headClasses }
        val allClasses = headClasses + extraClasses
        val baseProbs = FloatArray(allClasses.size)
        for (i in headClasses.indices) baseProbs[i] = headProbs[i]

        if (seeds.isEmpty()) return allClasses to baseProbs

        val scored = seeds.map { seed ->
            var dot = 0f
            val n = minOf(queryEmbedding.size, seed.embedding.size)
            for (i in 0 until n) dot += queryEmbedding[i] * seed.embedding[i]
            seed.label to dot
        }.sortedByDescending { it.second }.take(k)

        val maxSim = scored.firstOrNull()?.second ?: 0f
        if (maxSim < minMaxSim) return allClasses to baseProbs

        val classLogits = FloatArray(allClasses.size) { Float.NEGATIVE_INFINITY }
        for ((lbl, sim) in scored) {
            val idx = allClasses.indexOf(lbl)
            if (idx < 0) continue
            val scaled = sim / tau
            classLogits[idx] = if (classLogits[idx] == Float.NEGATIVE_INFINITY) {
                scaled
            } else {
                val m = maxOf(classLogits[idx], scaled)
                m + kotlin.math.ln(exp((classLogits[idx] - m).toDouble()) + exp((scaled - m).toDouble())).toFloat()
            }
        }

        val knnProbs = FloatArray(allClasses.size)
        val maxL = classLogits.filter { it > Float.NEGATIVE_INFINITY }.maxOrNull() ?: 0f
        var sumExp = 0.0
        for (i in classLogits.indices) {
            if (classLogits[i] > Float.NEGATIVE_INFINITY) {
                val e = exp((classLogits[i] - maxL).toDouble()).toFloat()
                knnProbs[i] = e
                sumExp += e
            }
        }
        if (sumExp > 0.0) {
            for (i in knnProbs.indices) knnProbs[i] = (knnProbs[i] / sumExp).toFloat()
        }

        val blended = FloatArray(allClasses.size)
        var normSum = 0f
        for (i in allClasses.indices) {
            val v = (1f - lambda) * baseProbs[i] + lambda * knnProbs[i]
            blended[i] = v
            normSum += v
        }
        if (normSum > 0f) {
            for (i in blended.indices) blended[i] /= normSum
        }
        return allClasses to blended
    }

    fun halfToFloat(hbits: Short): Float {
        val h = hbits.toInt() and 0xFFFF
        var mant = h and 0x03FF
        var exp = h and 0x7C00
        if (exp == 0x7C00) {
            exp = 0x3FC00
        } else if (exp != 0) {
            exp += 0x1C000
        } else if (mant != 0) {
            exp = 0x1C400
            do {
                mant = mant shl 1
                exp -= 0x400
            } while ((mant and 0x0400) == 0)
            mant = mant and 0x03FF
        }
        val bits = ((h and 0x8000) shl 16) or ((exp or mant) shl 13)
        return Float.fromBits(bits)
    }

    fun floatToHalf(f: Float): Short {
        val fbits = f.toRawBits()
        val sign = (fbits ushr 16) and 0x8000
        var valBits = (fbits and 0x7FFFFFFF) + 0x1000
        if (valBits >= 0x47800000) {
            return if ((fbits and 0x7FFFFFFF) >= 0x47800000) {
                if (valBits < 0x7F800000) (sign or 0x7C00).toShort()
                else (sign or 0x7C00 or ((fbits and 0x007FFFFF) ushr 13)).toShort()
            } else {
                (sign or 0x7BFF).toShort()
            }
        }
        if (valBits >= 0x38800000) {
            return (sign or ((valBits - 0x38000000) ushr 13)).toShort()
        }
        if (valBits < 0x33000000) return sign.toShort()
        valBits = (fbits and 0x7FFFFFFF) ushr 23
        return (sign or (((fbits and 0x7FFFFF) or 0x800000) + (0x800000 ushr (valBits - 102)) ushr (126 - valBits))).toShort()
    }
}
