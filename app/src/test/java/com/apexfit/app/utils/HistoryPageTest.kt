package com.apexfit.app.utils

import org.junit.Assert.*
import org.junit.Test

class HistoryPageTest {
    @Test fun everyRecordRemainsAccessibleWithoutDuplication() {
        val source = (1..10003).toList()
        val pages = (0 until HistoryPage.count(source.size)).map { HistoryPage.rows(source, it) }
        assertTrue(pages.all { it.size <= HistoryPage.SIZE })
        assertEquals(source, pages.flatten())
        assertEquals(3, pages.last().size)
    }

    @Test fun shrinkingHistoryClampsPageAndHandlesEmptySource() {
        assertEquals(emptyList<Int>(), HistoryPage.rows(emptyList<Int>(), 99))
        assertEquals(listOf(21), HistoryPage.rows((1..21).toList(), 99))
        assertEquals((1..20).toList(), HistoryPage.rows((1..21).toList(), -1))
        assertEquals(1, HistoryPage.count(20))
        assertEquals(2, HistoryPage.count(21))
        assertEquals(1, HistoryPage.count(0))
    }
}
