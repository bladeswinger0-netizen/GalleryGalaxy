package com.ay.gallery.core

/** Finds the best-looking JPEG that fits under a byte limit. Pure JVM code. */
object SizeFit {
    data class Result(val bytes: ByteArray, val scale: Float, val quality: Int)

    /** [encode] returns the JPEG bytes for a given scale (0..1] and quality (1..100). */
    fun fit(maxBytes: Int, encode: (scale: Float, quality: Int) -> ByteArray): Result? {
        var scale = 1f
        repeat(24) {
            var lo = 35
            var hi = 95
            var best: Result? = null
            while (lo <= hi) {
                val q = (lo + hi) / 2
                val b = encode(scale, q)
                if (b.size <= maxBytes) {
                    best = Result(b, scale, q)
                    lo = q + 1
                } else hi = q - 1
            }
            if (best != null) return best
            scale *= 0.82f
        }
        return null
    }
}
