package com.ay.gallery.core

/** Selection state while a finger drags from [anchor] across a grid. Pure JVM code. */
object DragSelect {
    /**
     * Always computed from [base] (the selection before the drag began), so dragging back
     * shrinks the range again. Starting on a selected item deselects the range instead.
     */
    fun apply(ids: List<Long>, base: Set<Long>, anchor: Int, current: Int): Set<Long> {
        if (anchor !in ids.indices) return base
        val end = current.coerceIn(0, ids.lastIndex)
        val range = ids.subList(minOf(anchor, end), maxOf(anchor, end) + 1).toSet()
        return if (ids[anchor] in base) base - range else base + range
    }
}
