package com.photosweep.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Поиск копий и серий без галереи: те же проверки, что в версии для iPhone. */
class CopySearchTest {
    private fun random() = LongArray(4) { Random.nextLong() }

    private fun flip(hash: LongArray, count: Int): LongArray {
        val out = hash.copyOf()
        for (bit in (0 until 256).shuffled().take(count)) out[bit / 64] = out[bit / 64] xor (1L shl (bit % 64))
        return out
    }

    /** Случайный рисунок может оказаться почти однотонным - такие поиск пропускает намеренно. */
    private fun normal(): LongArray {
        while (true) {
            val h = random()
            val ones = h.sumOf { java.lang.Long.bitCount(it) }
            if (ones in 40..216) return h
        }
    }

    @Test fun findsEveryCopyWithinLimit() {
        repeat(2000) {
            val hash = normal()
            val a = CopyInfo(hash, 4000, 3000, null)
            val near = CopyInfo(flip(hash, Random.nextInt(0, Grouper.ALLOWED + 1)), 800, 600, null)
            val far = CopyInfo(flip(hash, Random.nextInt(Grouper.ALLOWED + 1, 61)), 800, 600, null)
            assertEquals(1, Grouper.copyGroups(listOf(a, near)).size)
            assertTrue(Grouper.copyGroups(listOf(a, far)).isEmpty())
        }
    }

    @Test fun burstIsNotACopy() {
        val now = 1_700_000_000_000L
        val a = CopyInfo(normal(), 4000, 3000, now)
        assertTrue("Кадры серии нельзя считать копиями", Grouper.copyGroups(listOf(a, a.copy(date = now + 2000))).isEmpty())
        assertEquals(1, Grouper.copyGroups(listOf(a, a.copy(date = now))).size)
        assertEquals(1, Grouper.copyGroups(listOf(a, a.copy(date = now + 86_400_000))).size)
    }

    @Test fun otherAspectIsNotACopy() {
        val h = normal()
        assertTrue(Grouper.copyGroups(listOf(CopyInfo(h, 4000, 3000, null), CopyInfo(h, 3000, 3000, null))).isEmpty())
    }

    /** Каждый снимок похож только на соседа: в одну группу вся цепочка попасть не должна. */
    @Test fun seriesIsNotAChain() {
        val chain = (0 until 12).map { i -> (maxOf(0, i - 5) until i).associateWith { (i - it) * 0.3f } }
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4, 5), listOf(6, 7), listOf(8, 9), listOf(10, 11)),
            Grouper.seriesGroups(chain, 0.4f))
        // Настоящая серия остаётся целой, даже если она длиннее пяти кадров.
        val series = (0 until 12).map { i -> (maxOf(0, i - 5) until i).associateWith { 0.2f } }
        assertEquals(listOf((0 until 12).toList()), Grouper.seriesGroups(series, 0.4f))
        assertTrue(Grouper.seriesGroups(series, 0.1f).isEmpty())
    }

    /** Два кадра серии похожи на одну и ту же сжатую копию, но вместе попасть не должны. */
    @Test fun burstIsNotJoinedThroughCopy() {
        val now = 1_700_000_000_000L
        val hash = normal()
        val a = CopyInfo(hash, 4000, 3000, now)
        val b = CopyInfo(flip(hash, 3), 4000, 3000, now + 2000)
        val small = CopyInfo(hash, 1600, 1200, null)
        val groups = Grouper.copyGroups(listOf(a, b, small))
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].size)
        assertTrue(2 in groups[0])
    }

    @Test fun flatImagesAreSkipped() {
        val flat = LongArray(4)
        assertTrue(Grouper.copyGroups(listOf(CopyInfo(flat, 100, 100, null), CopyInfo(flat, 100, 100, null))).isEmpty())
    }

    @Test fun manyPhotosAreFast() {
        val infos = (0 until 30_000).map { CopyInfo(normal(), 4000, 3000, it * 1_000_000L) }
        val start = System.nanoTime()
        val groups = Grouper.copyGroups(infos)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("слишком долго: $ms мс", ms < 10_000)
        assertTrue(groups.isEmpty())
    }

    @Test fun newestGroupsFirst() {
        assertEquals(listOf(listOf(4, 7), listOf(1, 2)), Grouper.order(listOf(listOf(2, 1), listOf(7, 4))))
    }
}

class RulesTest {
    @Test fun journey() {
        assertEquals(0.0, Journey(0).warmth, 0.0)
        assertEquals(0.5, Journey(Place.STEP / 2).warmth, 0.001)
        assertEquals(1, Journey(Place.STEP).index)
        assertTrue(Journey(Place.STEP * 8).finished)
        assertFalse(Journey(Place.STEP * 8 - 1).finished)
        assertEquals(7, Journey(Place.STEP * 100).index)
        assertEquals(Place.STEP, Journey(0).left)
    }

    @Test fun pluralForms() {
        assertEquals("1 файл", files(1))
        assertEquals("2 файла", files(2))
        assertEquals("5 файлов", files(5))
        assertEquals("11 файлов", files(11))
        assertEquals("21 файл", files(21))
        assertEquals("112 файлов", files(112))
        assertEquals("24 318 файлов", files(24318))
    }

    @Test fun sizes() {
        assertEquals("4,6 ГБ", fileSize(4_600_000_000))
        assertEquals("5 ГБ", fileSize(5_000_000_000))
        assertEquals("256 ГБ", fileSize(256_000_000_000))
        assertEquals("12,4 МБ", fileSize(12_400_000))
        assertEquals("830 КБ", fileSize(830_000))
        assertEquals("", sizeSuffix(0))
        assertEquals("1:05", durationText(65_000))
        assertEquals("1:00:01", durationText(3_601_000))
    }

    /** RAW никогда не попадает в один запрос с обычными файлами. */
    @Test fun rawIsDeletedSeparately() {
        val list = (0 until 6).toList()
        val raw = setOf(1, 4)
        assertEquals(listOf(0, 2, 3, 5), nextBatch(list, { it in raw }, Int.MAX_VALUE))
        assertEquals(listOf(0, 2, 3), nextBatch(list, { it in raw }, 3))
        assertEquals(listOf(1, 4), nextBatch(listOf(1, 4), { it in raw }, Int.MAX_VALUE))
    }

    @Test fun hashSeesDirectionOfLight() {
        // Слева направо темнеет: все точки «ярче соседа справа».
        val w = 300
        val h = 200
        val g = FloatArray(w * h) { k -> 255f - (k % w) * 0.8f }
        val hash = Analyzer.hashOf(g, w, h)
        assertEquals(256, hash.sumOf { java.lang.Long.bitCount(it) })
        // Ровный фон - ни одной точки.
        assertEquals(0, Analyzer.hashOf(FloatArray(w * h) { 128f }, w, h).sumOf { java.lang.Long.bitCount(it) })
    }
}
