package com.example

import com.example.ui.screens.ReportGroupKey
import com.example.ui.screens.ReportGroupLevel
import com.example.ui.screens.buildReportGroupTree
import com.example.ui.screens.collectReportGroupKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportGroupingTest {

    private data class Row(val id: Int, val month: Int, val day: Int, val note: String)

    private fun key(row: Row, level: ReportGroupLevel): ReportGroupKey = when (level) {
        ReportGroupLevel.MONTH -> ReportGroupKey("M${row.month}", "Month ${row.month}", sortLong = row.month.toLong())
        ReportGroupLevel.DATE -> ReportGroupKey("D${row.day}", "Day ${row.day}", sortLong = row.day.toLong(), epochDay = row.day.toLong())
        else -> if (row.note.isBlank()) {
            ReportGroupKey("N_blank", "No Note", isBlank = true)
        } else {
            ReportGroupKey("N_${row.note.lowercase()}", row.note, sortText = row.note.lowercase())
        }
    }

    // Display order: newest first.
    private val rows = listOf(
        Row(5, month = 2, day = 40, note = "Fuel"),
        Row(4, month = 2, day = 35, note = ""),
        Row(3, month = 2, day = 35, note = "Groceries"),
        Row(2, month = 1, day = 10, note = "fuel"),
        Row(1, month = 1, day = 5, note = "Rent")
    )

    @Test
    fun monthThenDate_groupsNewestFirst() {
        val tree = buildReportGroupTree(rows, listOf(ReportGroupLevel.MONTH, ReportGroupLevel.DATE), newestFirst = true, keyFor = ::key)
        assertEquals(listOf("Month 2", "Month 1"), tree.map { it.label })
        assertEquals(listOf("Day 40", "Day 35"), tree[0].children.map { it.label })
        assertEquals(listOf(4, 3), tree[0].children[1].rows.map { it.id })
        assertTrue(tree[0].children[1].isLeafGroup)
        assertTrue(tree[0].isContiguousTimeSpan)
        assertTrue(tree[0].children[0].isContiguousTimeSpan)
    }

    @Test
    fun oldestFirst_reversesTimeBuckets() {
        val tree = buildReportGroupTree(rows.reversed(), listOf(ReportGroupLevel.MONTH), newestFirst = false, keyFor = ::key)
        assertEquals(listOf("Month 1", "Month 2"), tree.map { it.label })
    }

    @Test
    fun monthNoteDate_sortsNotesAlphabeticallyWithBlankLast_andIsCaseInsensitive() {
        val order = listOf(ReportGroupLevel.MONTH, ReportGroupLevel.NOTE_1, ReportGroupLevel.DATE)
        val tree = buildReportGroupTree(rows, order, newestFirst = true, keyFor = ::key)
        val feb = tree[0]
        assertEquals(listOf("Fuel", "Groceries", "No Note"), feb.children.map { it.label })
        assertFalse(feb.children[0].isContiguousTimeSpan)
        // Date under a note is no longer one unbroken time span.
        assertFalse(feb.children[0].children[0].isContiguousTimeSpan)
        assertEquals(2, feb.children[0].children[0].depth)

        val noteFirst = buildReportGroupTree(rows, listOf(ReportGroupLevel.NOTE_1, ReportGroupLevel.MONTH), true, ::key)
        val fuel = noteFirst.first { it.label == "Fuel" }
        assertEquals(listOf(5, 2), fuel.rows.map { it.id })
        assertEquals(listOf("Month 2", "Month 1"), fuel.children.map { it.label })
    }

    @Test
    fun keysAreUniqueAcrossTree() {
        val order = listOf(ReportGroupLevel.MONTH, ReportGroupLevel.NOTE_1, ReportGroupLevel.DATE)
        val tree = buildReportGroupTree(rows, order, true, ::key)
        val keys = collectReportGroupKeys(tree)
        var count = 0
        fun walk(n: List<com.example.ui.screens.ReportGroupNode<Row>>) { n.forEach { count++; walk(it.children) } }
        walk(tree)
        assertEquals(count, keys.size)
    }

    @Test
    fun encodeDecode_roundTripsAndRejectsJunk() {
        val order = listOf(ReportGroupLevel.NOTE_1, ReportGroupLevel.MONTH, ReportGroupLevel.DATE)
        assertEquals(order, ReportGroupLevel.decode(ReportGroupLevel.encode(order)))
        assertNull(ReportGroupLevel.decode("NOPE,ALSO_NOPE"))
        assertEquals(
            listOf(ReportGroupLevel.MONTH, ReportGroupLevel.DATE, ReportGroupLevel.TAG),
            ReportGroupLevel.decode("MONTH,MONTH,DATE,TAG,TYPE")
        )
        assertEquals("Month › Date", ReportGroupLevel.label(ReportGroupLevel.DEFAULT_ORDER))
    }
}
