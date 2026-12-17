package com.ay.gallery.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Removes metadata from media files without re-compressing them. Pure JVM code.
 * Works from allow-lists: only structures needed to display or play the file are kept.
 * Anything it can't parse with confidence throws, so callers fail closed.
 */
object Scrubber {
    // ---------------------------------------------------------------- JPEG
    fun jpeg(src: ByteArray): ByteArray {
        fun u8(i: Int): Int = if (i < src.size) src[i].toInt() and 255 else throw IOException("Truncated JPEG")
        if (u8(0) != 0xFF || u8(1) != 0xD8) throw IOException("Not a JPEG")
        val body = ByteArrayOutputStream(src.size)
        var orientation = 1
        var i = 2
        while (true) {
            if (u8(i) != 0xFF) throw IOException("Bad JPEG marker")
            while (u8(i + 1) == 0xFF) i++
            val m = u8(i + 1)
            if (m == 0xD9) { body.write(0xFF); body.write(0xD9); break } // everything after EOI is dropped
            val len = (u8(i + 2) shl 8) or u8(i + 3)
            val end = i + 2 + len
            if (len < 2 || end > src.size) throw IOException("Bad JPEG segment")
            fun starts(s: String) = len >= s.length + 2 && s.indices.all { src[i + 4 + it].toInt() == s[it].code }
            if (m == 0xE1 && starts("Exif\u0000\u0000")) orientation = readOrientation(src, i + 10, end)
            val keep = when (m) {
                0xC0, 0xC1, 0xC2, 0xC3, 0xC4, 0xDA, 0xDB, 0xDD -> true
                0xE2 -> starts("ICC_PROFILE\u0000")
                0xEE -> starts("Adobe")
                in 0xE0..0xEF, 0xFE -> false
                else -> throw IOException("Unexpected JPEG marker $m")
            }
            if (keep) body.write(src, i, end - i)
            i = end
            if (m == 0xDA) { // entropy-coded data runs until the next real marker
                val from = i
                while (!(u8(i) == 0xFF && u8(i + 1) != 0 && u8(i + 1) !in 0xD0..0xD7)) i++
                body.write(src, from, i - from)
            }
        }
        val out = ByteArrayOutputStream(body.size() + 40)
        out.write(0xFF); out.write(0xD8)
        if (orientation in 2..8) out.write(orientationSegment(orientation))
        body.writeTo(out)
        return out.toByteArray()
    }

    private fun readOrientation(b: ByteArray, t: Int, end: Int): Int = runCatching {
        val le = b[t].toInt() == 'I'.code
        fun u16(p: Int): Int {
            check(p + 2 <= end)
            val x = b[p].toInt() and 255
            val y = b[p + 1].toInt() and 255
            return if (le) x or (y shl 8) else (x shl 8) or y
        }
        fun u32(p: Int) = if (le) u16(p) or (u16(p + 2) shl 16) else (u16(p) shl 16) or u16(p + 2)
        val ifd = t + u32(t + 4)
        for (n in 0 until u16(ifd)) {
            val e = ifd + 2 + n * 12
            if (u16(e) == 0x0112) return@runCatching u16(e + 8)
        }
        1
    }.getOrDefault(1)

    /** The only EXIF written back: which way up the picture is. */
    private fun orientationSegment(o: Int): ByteArray = byteArrayOf(
        -1, 0xE1.toByte(), 0, 34, 'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
        'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8,
        0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, o.toByte(), 0, 0, 0, 0, 0, 0,
    )

    // ----------------------------------------------------------------- PNG
    private val PNG_KEEP = setOf(
        "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "sBIT", "bKGD", "acTL", "fcTL", "fdAT",
    )

    fun png(src: ByteArray): ByteArray {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (src.size < 8 || !src.copyOf(8).contentEquals(sig)) throw IOException("Not a PNG")
        val out = ByteArrayOutputStream(src.size)
        out.write(sig)
        var i = 8
        while (true) {
            if (i + 12 > src.size) throw IOException("Truncated PNG")
            var len = 0L
            for (k in 0..3) len = (len shl 8) or (src[i + k].toLong() and 255)
            val end = i + 12L + len
            if (end > src.size) throw IOException("Bad PNG chunk")
            val type = String(src, i + 4, 4, Charsets.ISO_8859_1)
            if (type in PNG_KEEP) out.write(src, i, (end - i).toInt())
            i = end.toInt()
            if (type == "IEND") return out.toByteArray()
        }
    }

    // ----------------------------------------------------- MP4 / MOV / 3GP
    private class Box(val type: String, val start: Long, val body: Long, val end: Long)

    private fun boxes(f: RandomAccessFile, from: Long, to: Long): List<Box> {
        val out = ArrayList<Box>()
        var p = from
        while (p < to) {
            if (p + 8 > to) throw IOException("Trailing bytes in video container")
            f.seek(p)
            var size = f.readInt().toLong() and 0xFFFFFFFFL
            val t = ByteArray(4).also { f.readFully(it) }
            var head = 8L
            if (size == 1L) { size = f.readLong(); head = 16 } else if (size == 0L) size = to - p
            if (size < head || size > to - p) throw IOException("Bad box size")
            out += Box(String(t, Charsets.ISO_8859_1), p, p + head, p + size)
            p += size
        }
        return out
    }

    private fun zero(f: RandomAccessFile, from: Long, to: Long) {
        val buf = ByteArray(1 shl 16)
        f.seek(from)
        var left = to - from
        while (left > 0) {
            val n = minOf(left, buf.size.toLong()).toInt()
            f.write(buf, 0, n)
            left -= n
        }
    }

    /** Turns a box into empty padding of the same size, so no media offsets move. */
    private fun wipe(f: RandomAccessFile, b: Box) {
        f.seek(b.start + 4)
        f.write("free".toByteArray())
        zero(f, b.body, b.end)
    }

    private fun zeroDates(f: RandomAccessFile, b: Box) {
        f.seek(b.body)
        val v = f.read()
        zero(f, b.body + 4, b.body + 4 + if (v == 1) 16 else 8)
    }

    /** Scrubs [file] in place. Always pass a private copy, never the user's original. */
    fun mp4(file: File) {
        RandomAccessFile(file, "rw").use { f ->
            val top = boxes(f, 0, f.length())
            if (top.none { it.type == "moov" } || top.any { it.type == "moof" }) throw IOException("Unsupported video layout")
            for (b in top) when (b.type) {
                "ftyp", "mdat" -> {}
                "moov" -> moov(f, b)
                else -> wipe(f, b)
            }
        }
    }

    private fun moov(f: RandomAccessFile, moov: Box) {
        for (b in boxes(f, moov.body, moov.end)) when (b.type) {
            "mvhd" -> zeroDates(f, b)
            "trak" -> trak(f, b)
            "cmov", "mvex" -> throw IOException("Unsupported video layout")
            else -> wipe(f, b)
        }
    }

    private fun trak(f: RandomAccessFile, trak: Box) {
        val kids = boxes(f, trak.body, trak.end)
        val mdia = kids.singleOrNull { it.type == "mdia" } ?: throw IOException("Track without media box")
        val media = boxes(f, mdia.body, mdia.end)
        val hdlr = media.singleOrNull { it.type == "hdlr" } ?: throw IOException("Track without handler")
        f.seek(hdlr.body + 8)
        val kind = String(ByteArray(4).also { f.readFully(it) }, Charsets.ISO_8859_1)
        if (kind != "vide" && kind != "soun") {
            // GPS / sensor / text track: erase its samples from mdat, then the track itself.
            eraseSamples(f, media)
            wipe(f, trak)
            return
        }
        for (b in kids) when (b.type) {
            "tkhd" -> zeroDates(f, b)
            "mdia", "edts" -> {}
            else -> wipe(f, b)
        }
        for (b in media) when (b.type) {
            "mdhd" -> zeroDates(f, b)
            "hdlr" -> zero(f, minOf(b.body + 24, b.end), b.end) // free-text handler name
            "minf" -> {}
            else -> wipe(f, b)
        }
    }

    private fun eraseSamples(f: RandomAccessFile, media: List<Box>) {
        val minf = media.singleOrNull { it.type == "minf" } ?: throw IOException("Track without minf")
        val stblBox = boxes(f, minf.body, minf.end).singleOrNull { it.type == "stbl" } ?: throw IOException("Track without stbl")
        val t = boxes(f, stblBox.body, stblBox.end).associateBy { it.type }
        fun u32(): Long = f.readInt().toLong() and 0xFFFFFFFFL
        fun count(): Int = u32().also { if (it > 5_000_000) throw IOException("Sample table too large") }.toInt()

        val stsz = t["stsz"] ?: throw IOException("Unsupported sample sizes")
        f.seek(stsz.body + 4)
        val fixed = u32()
        val n = count()
        val sizes = LongArray(n) { if (fixed != 0L) fixed else u32() }

        val co = t["stco"] ?: t["co64"] ?: throw IOException("Track without chunk offsets")
        f.seek(co.body + 4)
        val offsets = LongArray(count()) { if (co.type == "co64") f.readLong() else u32() }

        val stsc = t["stsc"] ?: throw IOException("Track without stsc")
        f.seek(stsc.body + 4)
        val runs = List(count()) { Pair(u32(), u32()).also { u32() } }

        var sample = 0
        for (c in offsets.indices) {
            val per = runs.lastOrNull { it.first <= c + 1 }?.second ?: throw IOException("Bad stsc")
            var len = 0L
            var k = 0L
            while (k < per && sample < n) { len += sizes[sample++]; k++ }
            if (offsets[c] < 0 || offsets[c] + len > f.length()) throw IOException("Sample outside file")
            zero(f, offsets[c], offsets[c] + len)
        }
        if (sample != n) throw IOException("Incomplete sample table")
    }
}
