package com.photosweep.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Сезоны: смена каждые три месяца, звёзды прошлых сезонов. Те же проверки есть в версии для iPhone. */
class SeasonTest {
    private fun s(y: Int, m: Int, d: Int = 15) = Season.of(LocalDate.of(y, m, d))

    @Test fun calendarSeasons() {
        assertEquals(SeasonKind.Winter, s(2026, 12).kind)
        assertEquals(s(2026, 12), s(2027, 2, 28))
        assertEquals(SeasonKind.Spring, s(2027, 3, 1).kind)
        assertEquals(SeasonKind.Summer, s(2027, 8, 31).kind)
        assertEquals(SeasonKind.Autumn, s(2027, 11, 30).kind)
        assertEquals(s(2027, 3).id, s(2027, 1).id + 1)
        assertEquals(s(2027, 12).id, s(2027, 10).id + 1)
        assertEquals(LocalDate.of(2026, 12, 1), s(2027, 1).start)
        assertEquals(LocalDate.of(2027, 3, 1), s(2027, 1).end)
        assertEquals(1, s(2027, 2).daysLeft(LocalDate.of(2027, 2, 28)))
        assertEquals(29, s(2028, 2).daysLeft(LocalDate.of(2028, 2, 1)))
    }

    @Test fun firstLaunchKeepsProgress() {
        val (st, star) = rollSeason(SeasonState(0, 0, emptyList()), 12_000_000_000, s(2026, 12))
        assertNull(star)
        assertEquals(12_000_000_000, st.freed(12_000_000_000))
    }

    @Test fun sameSeasonChangesNothing() {
        val st = SeasonState(s(2026, 12).id, 3_000_000_000, emptyList())
        assertEquals(st to null, rollSeason(st, 9_000_000_000, s(2027, 2)))
    }

    @Test fun newSeasonMakesStarAndStartsOver() {
        val winter = SeasonState(s(2027, 1).id, 2_000_000_000, emptyList())
        val (st, star) = rollSeason(winter, 24_000_000_000, s(2027, 3))
        assertEquals(SeasonStar(winter.id, 22_000_000_000), star)
        assertEquals(4, star!!.places)
        assertEquals(2, star.glow)
        assertEquals(0L, st.freed(24_000_000_000))
        assertEquals(listOf(star), st.stars)
        // Освободили ещё — это уже весна.
        assertEquals(1_000_000_000, st.freed(25_000_000_000))
    }

    @Test fun emptySeasonLeavesNoStar() {
        val (st, star) = rollSeason(SeasonState(s(2027, 1).id, 5, emptyList()), 5, s(2027, 7))
        assertNull(star)
        assertEquals(s(2027, 7).id, st.id)
        assertEquals(emptyList<SeasonStar>(), st.stars)
    }

    @Test fun starGlow() {
        assertEquals(0, SeasonStar(1, 300_000_000).glow)
        assertEquals(1, SeasonStar(1, 5_000_000_000).glow)
        assertEquals(3, SeasonStar(1, 41_000_000_000).glow)
        assertEquals(8, SeasonStar(1, 99_000_000_000).places)
    }

    @Test fun starsSurviveSaving() {
        val list = listOf(SeasonStar(8108, 17_000_000_000), SeasonStar(8109, 1))
        assertEquals(list, SeasonStar.decode(SeasonStar.encode(list)))
        assertEquals(emptyList<SeasonStar>(), SeasonStar.decode(""))
        assertEquals(emptyList<SeasonStar>(), SeasonStar.decode("мусор;1:x"))
    }
}
