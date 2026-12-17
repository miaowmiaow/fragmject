package com.example.fragmject.feature.demo.ui.calendar

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 农历公开入口与边界分支：顶层包装、闰月换算、农历文案、节气与起算日。
 */
class LunarUtilsEdgeCaseTest {

    @Test
    fun `top level wrappers delegate to lunar utils`() {
        assertEquals(1, getDaysOfTwoDate(2024, 1, 1, 2024, 1, 2))
        assertTrue(LunarUtils.getDateOfSolarTerms(2024, 2) > 0)
        assertTrue(LunarUtils.jcrt("建").contains("宜"))
        assertEquals("日值岁破 大事不宜", LunarUtils.calConv2(0, 0, 6, 0, 0, 0, 0))
        assertTrue(LunarUtils.getYiJi(2024, 2).isNotEmpty())
        assertTrue(LunarUtils.getYiJi(2024, 2, 10).isNotBlank())
        assertNotNull(getLunarDate(2024, 2, 10))
    }

    @Test
    fun `solar date conversion supports leap month`() {
        val regular = LunarUtils.getSunDate(2023, 2, 1, isLeap = false)
        val leap = LunarUtils.getSunDate(2023, 2, 1, isLeap = true)

        assertEquals(2023, regular[Calendar.YEAR])
        assertEquals(2, regular[Calendar.MONTH] + 1)
        assertEquals(2023, leap[Calendar.YEAR])
        assertEquals(3, leap[Calendar.MONTH] + 1)
        assertEquals(22, leap[Calendar.DAY_OF_MONTH])
    }

    @Test
    fun `lunar string renders normal and leap months`() {
        val regular = LunarUtils.getLunarString(2024, 2, 10)
        assertTrue(regular.contains("甲辰年"))
        assertTrue(regular.contains("正月"))
        assertTrue(regular.contains("初一"))

        val beforeSpring = LunarUtils.getLunarString(2024, 1, 15)
        assertTrue(beforeSpring.contains("癸卯年"))

        val leapMonth = LunarUtils.getLunarString(2023, 3, 22)
        assertTrue(leapMonth.contains("闰"))
    }

    @Test
    fun `out of range dates degrade and base date conversion works`() {
        val tooEarly = LunarUtils.getLunarDate(1900, 1, 30)
        val tooLate = LunarUtils.getLunarDate(2101, 1, 1)
        assertTrue(tooEarly.lunarYear.isEmpty())
        assertTrue(tooEarly.lunarMonth.isEmpty())
        assertTrue(tooLate.lunarDay.isEmpty())

        assertEquals(19000131, LunarUtils.getDateFromBaseDate(0))
        assertEquals(19000201, LunarUtils.getDateFromBaseDate(1))
    }

    @Test
    fun `solar term days expose the term name`() {
        val termDays = LunarAlmanac.getDateOfSolarTerms(2024, 2)
        val first = termDays / 100
        val second = termDays % 100

        assertNotNull(LunarUtils.getLunarDate(2024, 2, first).solarTerms)
        assertNotNull(LunarUtils.getLunarDate(2024, 2, second).solarTerms)
    }

    @Test
    fun `leap month lookups stay valid across a leap year`() {
        for (dayOfYear in 1..365) {
            val date = java.time.LocalDate.ofYearDay(2023, dayOfYear)
            val lunar = LunarUtils.getLunarDateInt(date.year, date.monthValue, date.dayOfMonth)
            assertTrue(lunar > 0)
            val lunarDate = LunarUtils.getLunarDate(date.year, date.monthValue, date.dayOfMonth)
            assertTrue(lunarDate.lunarMonth.isNotEmpty())
            assertTrue(lunarDate.getDay().isNotEmpty())
            assertTrue(lunarDate.isFestival() || lunarDate.getFestival().isEmpty())
            assertTrue(lunarDate.getFirstFestival().isNotEmpty())
        }
    }

    @Test
    fun `constellation covers every month range`() {
        for (month in 1..12) {
            val monthName = LunarAlmanac.getConstellation(month, 15)
            assertTrue("month=$month should map to a constellation", monthName.isNotBlank())
        }
        // 每个分界区间至少命中一次
        assertEquals(LunarTables.CONSTELLATIONS[1], LunarUtils.getConstellation(1, 20))
        assertEquals(LunarTables.CONSTELLATIONS[2], LunarUtils.getConstellation(2, 19))
        assertEquals(LunarTables.CONSTELLATIONS[4], LunarUtils.getConstellation(4, 20))
        assertEquals(LunarTables.CONSTELLATIONS[5], LunarUtils.getConstellation(5, 21))
        assertEquals(LunarTables.CONSTELLATIONS[6], LunarUtils.getConstellation(6, 21))
        assertEquals(LunarTables.CONSTELLATIONS[7], LunarUtils.getConstellation(7, 22))
        assertEquals(LunarTables.CONSTELLATIONS[8], LunarUtils.getConstellation(8, 23))
        assertEquals(LunarTables.CONSTELLATIONS[9], LunarUtils.getConstellation(9, 23))
        assertEquals(LunarTables.CONSTELLATIONS[10], LunarUtils.getConstellation(10, 23))
        assertEquals(LunarTables.CONSTELLATIONS[11], LunarUtils.getConstellation(11, 22))
        assertEquals(LunarTables.CONSTELLATIONS[0], LunarUtils.getConstellation(12, 22))
    }

    @Test
    fun `yi ji applies solar term adjustments and clamps day`() {
        val febTerm = LunarAlmanac.solarTerm(2024, 2)
        val janNode = LunarAlmanac.solarTerm(2024, 0)

        assertTrue(LunarAlmanac.getYiJi(2024, 2, febTerm).isNotBlank())
        assertTrue(LunarAlmanac.getYiJi(2024, 1, janNode).isNotBlank())
        assertTrue(LunarAlmanac.getYiJi(2024, 2, 35).isNotBlank())
    }
}
