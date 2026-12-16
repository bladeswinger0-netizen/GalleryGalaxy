package com.ay.gallery.core

/** Perceptual (difference) hash and grouping. Pure JVM code. */
object Similar {
    /** [gray] is a 9x8 row-major luminance grid. */
    fun dHash(gray: IntArray): Long {
        require(gray.size == 72)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            h = h shl 1
            if (gray[y * 9 + x] > gray[y * 9 + x + 1]) h = h or 1L
        }
        return h
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Groups indices whose hash is within [maxDistance] of the group's first member
     * (no chaining, so A~B~C doesn't merge unrelated A and C).
     */
    fun groups(hashes: LongArray, maxDistance: Int): List<List<Int>> {
        val used = BooleanArray(hashes.size)
        val out = ArrayList<List<Int>>()
        for (i in hashes.indices) {
            if (used[i]) continue
            val g = arrayListOf(i)
            for (j in i + 1 until hashes.size) {
                if (!used[j] && distance(hashes[i], hashes[j]) <= maxDistance) {
                    used[j] = true
                    g += j
                }
            }
            if (g.size > 1) out += g
        }
        return out
    }

    /** Flat images (blank pages, black frames) hash alike without being alike. */
    fun isFlat(gray: IntArray): Boolean = (gray.max() - gray.min()) < 24
}
