package com.example.fragmject.feature.demo.ui.calendar

import androidx.compose.material3.CalendarLocale
import androidx.compose.ui.unit.dp
import com.example.fragmject.core.domain.repository.ScheduleRepository
import com.example.fragmject.core.testing.MainDispatcherRule
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * 日历模型与页面态的边界路径：越界索引、日期 Lunar 代理、模式文本与取消分支。
 */
class CalendarEdgeCaseTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val model = CalendarModel(CalendarLocale("en-US"))

    @Test
    fun `model exposes local date fields and rejects out of range inputs`() {
        assertNotNull(model.localYear.takeIf { it > 0 })
        assertNotNull(model.localMonth.takeIf { it in 1..12 })
        assertNull(model.monthModeByIndex(-1))
        assertNull(model.calendarDate(LocalDate.of(1899, 12, 31)))
        assertNull(model.calendarDate(LocalDate.of(2101, 1, 1)))
        assertEquals(0, model.weekModeIndexByDate(1899, 1))
        assertEquals(0, model.weekModeIndexByDate(2024, 2, week = 99))
        assertEquals(model.startYear(), model.yearByWeekModeIndex(-1))
        assertEquals(0, model.monthByWeekModeIndex(-1))
        assertEquals(0, model.weekByWeekModeIndex(-1))
        assertEquals(0, CalendarMonth(2024, 2, mutableListOf(), mutableListOf()).weeksInMonth())
        assertEquals(1, CalendarMonth(2024, 2, mutableListOf(mutableListOf()), mutableListOf()).weeksInMonth())
    }

    @Test
    fun `calendar date exposes lunar getters`() {
        val date = model.calendarDate(LocalDate.of(2024, 2, 10))
        assertNotNull(date)
        assertNotNull(date!!.animalsYear().takeIf { it.isNotEmpty() })
        assertNotNull(date.lunarYear().takeIf { it.isNotEmpty() })
        assertNotNull(date.lunarMonth().takeIf { it.isNotEmpty() })
    }

    @Test
    fun `mode labels and state defaults`() {
        assertEquals("Week", CalendarMode.Week.toString())
        assertEquals("Month", CalendarMode.Month.toString())
        assertEquals("MonthFill", CalendarMode.MonthFill.toString())
        assertEquals("Unknown", CalendarMode(9).toString())

        val state = CalendarState()
        assertEquals(CalendarMode.Week, state.mode)
        state.mode = CalendarMode.MonthFill
        assertEquals(CalendarMode.MonthFill, state.mode)
    }

    @Test
    fun `content specs carry their fields`() {
        val heights = WeekContentHeights(1f, 2f, 3f)
        assertEquals(3f, heights.monthFillModeHeight)
        val spec = ScheduleContentSpec(
            date = CalendarDate(2024, 2, 10, week = 0),
            mode = CalendarMode.Month,
            height = 10.dp,
            schedule = listOf("a"),
        )
        assertEquals(listOf("a"), spec.schedule)
        assertEquals(10.dp, spec.height)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `schedule cancellation is propagated without leaving optimistic entry`() = runTest {
        val target = LocalDate.of(2030, 1, 1)
        val repository = CancellingScheduleRepository()
        val viewModel = CalendarViewModel(repository)
        viewModel.addSchedule(target, "x")
        advanceUntilIdle()

        assertEquals(1, repository.setCalls)
        assertFalse(viewModel.scheduleMap.value.containsKey(target))
    }

    private class CancellingScheduleRepository : ScheduleRepository {
        var setCalls = 0
        override suspend fun getSchedule(year: Int, month: Int, day: Int): List<String> = emptyList()
        override suspend fun setSchedule(year: Int, month: Int, day: Int, list: List<String>) {
            setCalls++
            throw CancellationException("cancelled")
        }
    }
}
