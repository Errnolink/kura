package com.kura.sorter.ml

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

object DuplicateFinder {
    const val THRESHOLD = 0.98f

    suspend fun group(vectors: List<FloatArray>, threshold: Float = THRESHOLD): List<List<Int>> {
        val n = vectors.size
        if (n < 2) return emptyList()
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val edges = coroutineScope {
            (0 until workers).map { w ->
                async(Dispatchers.Default) {
                    val out = ArrayList<Long>()
                    var i = w
                    while (i < n) {
                        val a = vectors[i]
                        for (j in i + 1 until n) {
                            if (dot(a, vectors[j]) >= threshold) out.add(i.toLong() shl 32 or j.toLong())
                        }
                        i += workers
                    }
                    out
                }
            }.awaitAll()
        }
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) {
                val next = parent[c]
                parent[c] = r
                c = next
            }
            return r
        }
        for (list in edges) for (e in list) {
            val a = find((e ushr 32).toInt())
            val b = find((e and 0xFFFFFFFFL).toInt())
            if (a != b) parent[b] = a
        }
        return (0 until n).groupBy { find(it) }.values.filter { it.size > 1 }
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (k in a.indices) s += a[k] * b[k]
        return s
    }
}
