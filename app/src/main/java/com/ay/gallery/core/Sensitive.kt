package com.ay.gallery.core

/** Spots identity and payment numbers in recognised text. Pure JVM code. */
object Sensitive {
    private val d = arrayOf(
        intArrayOf(0,1,2,3,4,5,6,7,8,9), intArrayOf(1,2,3,4,0,6,7,8,9,5), intArrayOf(2,3,4,0,1,7,8,9,5,6),
        intArrayOf(3,4,0,1,2,8,9,5,6,7), intArrayOf(4,0,1,2,3,9,5,6,7,8), intArrayOf(5,9,8,7,6,0,4,3,2,1),
        intArrayOf(6,5,9,8,7,1,0,4,3,2), intArrayOf(7,6,5,9,8,2,1,0,4,3), intArrayOf(8,7,6,5,9,3,2,1,0,4),
        intArrayOf(9,8,7,6,5,4,3,2,1,0),
    )
    private val p = arrayOf(
        intArrayOf(0,1,2,3,4,5,6,7,8,9), intArrayOf(1,5,7,6,2,8,3,0,9,4), intArrayOf(5,8,0,3,7,9,6,1,4,2),
        intArrayOf(8,9,1,6,0,4,3,5,2,7), intArrayOf(9,4,5,3,1,2,6,8,7,0), intArrayOf(4,2,8,6,5,7,3,9,0,1),
        intArrayOf(2,7,9,3,8,0,6,4,1,5), intArrayOf(7,0,4,6,9,1,3,2,5,8),
    )

    fun verhoeff(digits: String): Boolean {
        var c = 0
        digits.reversed().forEachIndexed { i, ch -> c = d[c][p[i % 8][ch - '0']] }
        return c == 0
    }

    fun luhn(digits: String): Boolean {
        var sum = 0
        digits.reversed().forEachIndexed { i, ch ->
            var v = ch - '0'
            if (i % 2 == 1) { v *= 2; if (v > 9) v -= 9 }
            sum += v
        }
        return sum % 10 == 0
    }

    private val aadhaar = Regex("""(?<![0-9])[2-9][0-9]{3}[ -]?[0-9]{4}[ -]?[0-9]{4}(?![ -]?[0-9])""")
    private val pan = Regex("""(?<![a-z0-9])[a-z]{3}[pcfhatbljg][a-z][0-9]{4}[a-z](?![a-z0-9])""", RegexOption.IGNORE_CASE)
    // 4-4-4-4 (Visa, Mastercard, RuPay) or 4-6-5 (Amex), so an expiry date printed alongside isn't swallowed.
    private val card = Regex("""(?<![0-9])(?:[0-9]{4}([ -]?)[0-9]{4}\1[0-9]{4}\1[0-9]{4}|3[47][0-9]{2}([ -]?)[0-9]{6}\2[0-9]{5})(?![0-9])""")

    private fun normalise(text: String) = buildString {
        for (ch in text) append(if (ch in '०'..'९') '0' + (ch - '०') else ch) // Hindi digits
    }

    fun scan(text: String): Set<String> {
        val t = normalise(text)
        val out = LinkedHashSet<String>()
        if (aadhaar.findAll(t).any { m -> verhoeff(m.value.filter(Char::isDigit)) }) out += "Aadhaar"
        if (pan.containsMatchIn(t)) out += "PAN"
        if (card.findAll(t).any { m ->
                val n = m.value.filter(Char::isDigit)
                n.length in 15..19 && n[0] in "23456" && n.toSet().size > 1 && luhn(n)
            }) out += "Bank card"
        return out
    }
}
