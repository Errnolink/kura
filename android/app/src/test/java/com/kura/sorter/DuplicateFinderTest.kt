package com.kura.sorter

import com.kura.sorter.ml.DuplicateFinder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class DuplicateFinderTest {

    private fun unitAt(angle: Double, axis: Int, dim: Int = 8): FloatArray =
        FloatArray(dim).also { it[0] = cos(angle).toFloat(); it[axis] = sin(angle).toFloat() }

    private fun cosAngle(c: Double) = kotlin.math.acos(c)

    @Test
    fun groupsCopiesAndChainsButNotNearMisses() = runBlocking {
        val base = unitAt(0.0, 1)
        val copy = unitAt(cosAngle(0.995), 1)
        val chained = unitAt(cosAngle(0.995) * 2, 1)
        val nearMiss = unitAt(cosAngle(0.97), 2)
        val other = FloatArray(8).also { it[5] = 1f }
        val groups = DuplicateFinder.group(listOf(base, copy, nearMiss, chained, other))
        assertEquals(listOf(listOf(0, 1, 3)), groups.map { it.sorted() })
    }

    @Test
    fun emptyAndSingleInputsHaveNoGroups() = runBlocking {
        assertEquals(emptyList<List<Int>>(), DuplicateFinder.group(emptyList()))
        val v = FloatArray(4) { 1f / sqrt(4f) }
        assertEquals(emptyList<List<Int>>(), DuplicateFinder.group(listOf(v)))
    }
}
