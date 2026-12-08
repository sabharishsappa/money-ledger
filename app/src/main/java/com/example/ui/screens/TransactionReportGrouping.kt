package com.example.ui.screens

/**
 * Pure grouping model for the Reports › Transactions report.
 *
 * The person picks an ordered list of 1..[MAX_LEVELS] levels (for example Month › Note 1 › Date)
 * and rows are bucketed level by level into a tree. Kept free of Compose so it can be unit tested.
 */
internal enum class ReportGroupLevel(val label: String, val isTimeLevel: Boolean) {
    MONTH("Month", true),
    DATE("Date", true),
    NOTE_1("Note 1", false),
    NOTE_2("Note 2", false),
    TAG("Tag", false),
    ACCOUNT("Account", false),
    CATEGORY("Category", false),
    TYPE("Type", false);

    companion object {
        const val MAX_LEVELS = 3

        val DEFAULT_ORDER: List<ReportGroupLevel> = listOf(MONTH, DATE)

        /** One-tap presets shown in the grouping dialog. */
        val PRESETS: List<List<ReportGroupLevel>> = listOf(
            listOf(MONTH, DATE),
            listOf(MONTH, NOTE_1, DATE),
            listOf(NOTE_1, MONTH, DATE),
            listOf(MONTH, NOTE_1),
            listOf(NOTE_1, DATE),
            listOf(DATE),
            listOf(MONTH, TAG),
            listOf(TAG, MONTH),
            listOf(MONTH, CATEGORY),
            listOf(ACCOUNT, MONTH)
        )

        fun encode(order: List<ReportGroupLevel>): String = order.joinToString(",") { it.name }

        /** Returns null when the stored text has no valid level, so callers fall back to the default. */
        fun decode(raw: String): List<ReportGroupLevel>? =
            normalize(raw.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } })
                .takeIf { it.isNotEmpty() }

        /** Drops duplicates and caps the order at [MAX_LEVELS]. */
        fun normalize(order: List<ReportGroupLevel>): List<ReportGroupLevel> =
            order.distinct().take(MAX_LEVELS)

        fun label(order: List<ReportGroupLevel>): String = order.joinToString(" › ") { it.label }
    }
}

/** The bucket a row falls into for one level. */
internal data class ReportGroupKey(
    val id: String,
    val label: String,
    /** Sort value for time levels (month index or epoch day). */
    val sortLong: Long = 0L,
    /** Sort value for text levels (lower-case label). */
    val sortText: String = "",
    /** Blank buckets ("No Note", "No Category") always sort last. */
    val isBlank: Boolean = false,
    val epochDay: Long? = null
)

internal data class ReportGroupNode<T>(
    /** Full path key, unique across the whole tree for the current order. */
    val key: String,
    val level: ReportGroupLevel,
    val depth: Int,
    val label: String,
    val isBlank: Boolean,
    val epochDay: Long?,
    /** Every row inside this group, in the input (display) order. */
    val rows: List<T>,
    val children: List<ReportGroupNode<T>>,
    /** True when this group and all its parents are Month / Date, so it covers one unbroken time span. */
    val isContiguousTimeSpan: Boolean
) {
    val isLeafGroup: Boolean get() = children.isEmpty()
}

/**
 * Builds the group tree. [rows] must already be in display order (newest or oldest first);
 * rows keep that order inside each group. Month / Date buckets follow [newestFirst];
 * text buckets sort A to Z with blank buckets last.
 */
internal fun <T> buildReportGroupTree(
    rows: List<T>,
    order: List<ReportGroupLevel>,
    newestFirst: Boolean,
    keyFor: (T, ReportGroupLevel) -> ReportGroupKey
): List<ReportGroupNode<T>> {
    val levels = ReportGroupLevel.normalize(order).ifEmpty { ReportGroupLevel.DEFAULT_ORDER }
    if (rows.isEmpty()) return emptyList()
    return buildLevel(rows, levels, 0, levels.joinToString("_") { it.name }, true, newestFirst, keyFor)
}

private fun <T> buildLevel(
    rows: List<T>,
    levels: List<ReportGroupLevel>,
    depth: Int,
    parentKey: String,
    parentIsTime: Boolean,
    newestFirst: Boolean,
    keyFor: (T, ReportGroupLevel) -> ReportGroupKey
): List<ReportGroupNode<T>> {
    val level = levels[depth]
    val buckets = LinkedHashMap<String, Pair<ReportGroupKey, MutableList<T>>>()
    rows.forEach { row ->
        val k = keyFor(row, level)
        buckets.getOrPut(k.id) { k to mutableListOf() }.second.add(row)
    }

    val sorted = if (level.isTimeLevel) {
        if (newestFirst) buckets.values.sortedByDescending { it.first.sortLong }
        else buckets.values.sortedBy { it.first.sortLong }
    } else {
        buckets.values.sortedWith(
            compareBy<Pair<ReportGroupKey, MutableList<T>>> { it.first.isBlank }
                .thenBy { it.first.sortText }
                .thenBy { it.first.sortLong }
        )
    }

    val isTime = parentIsTime && level.isTimeLevel
    val isLast = depth == levels.lastIndex
    return sorted.map { (k, groupRows) ->
        val fullKey = "$parentKey/${k.id}"
        ReportGroupNode(
            key = fullKey,
            level = level,
            depth = depth,
            label = k.label,
            isBlank = k.isBlank,
            epochDay = k.epochDay,
            rows = groupRows,
            children = if (isLast) emptyList()
            else buildLevel(groupRows, levels, depth + 1, fullKey, isTime, newestFirst, keyFor),
            isContiguousTimeSpan = isTime
        )
    }
}

/** Every group key in the tree, at every depth. */
internal fun <T> collectReportGroupKeys(nodes: List<ReportGroupNode<T>>): Set<String> {
    val out = HashSet<String>()
    fun walk(list: List<ReportGroupNode<T>>) {
        list.forEach { node ->
            out.add(node.key)
            walk(node.children)
        }
    }
    walk(nodes)
    return out
}
