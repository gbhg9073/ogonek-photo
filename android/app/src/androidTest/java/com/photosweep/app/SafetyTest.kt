package com.photosweep.app

import android.Manifest
import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Правила безопасности проверяются на настоящей галерее эмулятора (учебные фото: tools/make_android_samples.py).
 * Само удаление здесь подменено: тесты смотрят, какие файлы программа просит удалить.
 */
@RunWith(AndroidJUnit4::class)
class SafetyTest {
    @get:Rule
    val access: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
    )

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private lateinit var model: AppModel
    private val requested = mutableListOf<List<Long>>()
    private val recorder: suspend (List<Media>) -> Boolean = { list -> requested.add(list.map { it.id }); true }

    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Before fun setUp() = runBlocking {
        main {
            model = AppModel(app)
            model.store = "test-"
            model.resetAll()
            model.changeTrial(true)
            model.access = Access.Full
        }
        withContext(Dispatchers.Main) { model.reload() }
        requested.clear()
        assertTrue("Нужны учебные фото и доступ к галерее", model.items.size >= 12)
    }

    @After fun tearDown() = main { model.changeTrial(true) }

    private val ids get() = model.items.map { it.id }

    private fun delete(confirm: suspend (List<Media>) -> Boolean = recorder) =
        runBlocking(Dispatchers.Main) { model.deleteMarked(confirm) }

    @Test fun onlyMarkedIsSentToDelete() {
        val chosen = ids.shuffled().take(3).toSet()
        main { model.mark(chosen) }
        delete()
        assertEquals(1, requested.size)
        assertEquals(chosen, requested[0].toSet())
    }

    @Test fun emptyTrashDeletesNothing() {
        val result = delete()
        assertTrue(requested.isEmpty())
        assertEquals(0, result?.count)
    }

    @Test fun undoneFilesAreNeverDeleted() {
        val list = ids
        main {
            model.mark(list.take(4))
            model.unmark(listOf(list[0]))
            model.keep(listOf(list[1]))
            model.reset(listOf(list[2]))
        }
        delete()
        assertEquals(listOf(listOf(list[3])), requested)
    }

    @Test fun trialModeLimitsDeletion() {
        main { model.mark(ids) }
        val all = ids.size
        delete()
        assertEquals(AppModel.TRIAL_LIMIT, requested[0].size)
        main { model.changeTrial(false) }
        delete()
        assertEquals(all, requested[1].size)
    }

    @Test fun cancelChangesNothing() {
        val chosen = ids.take(4)
        main { model.mark(chosen) }
        val result = delete { false }
        assertNull("Отмена должна прерывать удаление", result)
        assertEquals(chosen.toSet(), model.marked)
        assertEquals(0L, model.freed)
    }

    /** Если из галереи ничего не пропало, самопроверка обязана это заметить. */
    @Test fun selfCheckNoticesMismatch() {
        main { model.mark(listOf(ids[0])) }
        val result = delete()!!
        assertFalse(result.exact)
        assertEquals(0, result.count)
        assertEquals(0L, model.freed)
        assertTrue("Неудалённое остаётся в корзине", ids[0] in model.marked)
    }

    @Test fun keepBestAlwaysLeavesOne() = main {
        repeat(300) {
            val group = ids.shuffled().take(Random.nextInt(2, 9))
            model.mark(group.shuffled().take(Random.nextInt(0, group.size + 1)))
            val best = group.random()
            model.keepBest(best, group)
            assertFalse(best in model.marked)
            assertTrue(best in model.kept)
            assertEquals(listOf(best), group.filter { it !in model.marked })
            model.reset(group)
        }
    }

    @Test fun randomActionsDeleteNothing() {
        val before = Gallery.ids(app.contentResolver)
        main {
            val expected = HashSet<Long>()
            repeat(3000) {
                val some = ids.shuffled().take(Random.nextInt(1, 5))
                when (Random.nextInt(5)) {
                    0 -> { model.mark(some); expected.addAll(some) }
                    1 -> { model.unmark(some); expected.removeAll(some.toSet()) }
                    2 -> { model.keep(some); expected.removeAll(some.toSet()) }
                    3 -> { model.reset(some); expected.removeAll(some.toSet()) }
                    else -> { model.toggle(some[0]); if (!expected.add(some[0])) expected.remove(some[0]) }
                }
                assertEquals(expected, model.marked)
                assertTrue(model.marked.none { it in model.kept })
            }
        }
        assertTrue(requested.isEmpty())
        assertEquals(before, Gallery.ids(app.contentResolver))
    }

    @Test fun marksSurviveRestart() {
        val chosen = ids.take(5)
        main {
            model.mark(chosen)
            model.keep(listOf(ids[6]))
            model.saveNow()
            val next = AppModel(app)
            next.store = "test-"
            assertEquals(chosen.toSet(), next.marked)
            assertEquals(setOf(ids[6]), next.kept)
        }
    }

    @Test fun settledGroupsAreRemembered() {
        val group = ids.take(3)
        main {
            model.mark(listOf(group[0]))
            model.keepUnmarked(group)
            assertEquals(setOf(group[0]), model.marked)
            assertEquals(setOf(group[1], group[2]), model.kept)
            model.saveNow()
            val next = AppModel(app)
            next.store = "test-"
            assertEquals(group.toSet(), next.settled)
        }
    }

    /** Учебный набор: у трёх снимков есть сжатая копия 2/3 размера, и есть три серии по три кадра. */
    @Test fun copiesAndSeriesAreFoundAndNotMixed() = runBlocking {
        val list = model.items.asReversed().filter { !it.video }
        val found = withContext(Dispatchers.Default) { Analyzer(app, app.contentResolver).use { it.process(list.indices, list) } }
        assertTrue(found.size >= 12)

        val copies = Groups.copies(list, found)
        val small = copies.filter { g -> g.items.any { it.name.contains("-WA") } }
        assertEquals("Копии: ${copies.map { g -> g.items.map { it.name } }}", 3, small.size)
        for (g in small) {
            assertEquals(2, g.items.size)
            assertEquals(1, g.items.count { it.name.contains("-WA") })
        }
        // Похожие кадры: три серии ровно по три кадра, ничего лишнего.
        val series = Groups.similar(list, found, Scanner.DEFAULT_LIMIT)
        assertEquals("Серии: ${series.map { g -> g.items.map { it.name } }}", 3, series.size)
        for (g in series) {
            assertEquals(3, g.items.size)
            assertEquals(1, g.items.map { it.name.substring(0, 12) }.toSet().size)
        }
    }

    /** Из копий остаётся оригинал, а не сжатая версия. */
    @Test fun bestCopyIsTheLargest() {
        val scanner = model.scanner
        val pictures = model.items.filter { !it.video && !it.favorite }
        val biggest = pictures.maxOf { it.width.toLong() * it.height }
        repeat(50) {
            val best = scanner.best(pictures.shuffled(), copies = true)!!
            assertEquals(biggest, best.width.toLong() * best.height)
        }
    }

    @Test fun screenshotsVideosAndMonthsAreSorted() {
        assertTrue(model.videos.size >= 3)
        assertTrue(model.videos.all { it.video })
        assertEquals(1, model.videos.count { it.recording })
        assertEquals(4, model.screenshots.size)
        assertEquals(model.screenshots.size, model.screenshotMonths.sumOf { it.items.size })
        assertEquals(model.items.size, model.months.sumOf { it.items.size })
        assertTrue(model.videos.all { it.size > 0 })
        // Новые сверху.
        assertEquals(model.items.sortedByDescending { it.date }.map { it.date }, model.items.map { it.date })
    }
}
