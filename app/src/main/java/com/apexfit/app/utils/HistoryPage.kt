package com.apexfit.app.utils

/** Page only display rows; never truncate analytical inputs. */
object HistoryPage {
    const val SIZE = 20
    fun count(size: Int): Int = if (size <= 0) 1 else (size - 1) / SIZE + 1
    fun clamp(page: Int, size: Int): Int = page.coerceIn(0, count(size) - 1)
    fun <T> rows(items: List<T>, page: Int): List<T> {
        val start = clamp(page, items.size) * SIZE
        return items.subList(start, start + minOf(SIZE, items.size - start))
    }
}
