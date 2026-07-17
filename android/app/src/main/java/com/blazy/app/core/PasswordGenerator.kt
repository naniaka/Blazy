package com.blazy.app.core

/**
 * Generates escalating, target-aware password waves.
 *
 * Wave 1  → built-in wordlist
 * Wave 2  → email-username mutations  (john → john123, john2024, john!, …)
 * Wave 3  → leet-speak + keyboard walks
 * Wave 4  → compound mutations (prefix+suffix matrix)
 * Wave 5+ → full expansion (all prior waves merged + reversed + mixed case)
 */
object PasswordGenerator {

    private val YEAR_SUFFIXES   = listOf("", "123", "1234", "12345", "2023", "2024", "2025", "!", "@", "#", "1!", "01", "007")
    private val COMMON_PREFIXES = listOf("", "my", "the", "super", "admin", "user", "pass", "qwerty", "login")
    private val LEET = mapOf('a' to "4", 'e' to "3", 'i' to "1", 'o' to "0", 's' to "5", 't' to "7", 'l' to "1", 'g' to "9")

    private val COMMON_PASSWORDS = listOf(
        "123456","password","12345678","qwerty","123456789","12345","1234","111111",
        "1234567","dragon","123123","baseball","iloveyou","master","sunshine","ashley",
        "bailey","passw0rd","shadow","123321","654321","superman","michael","football",
        "letmein","welcome","monkey","abc123","696969","mustang","access","shadow",
        "000000","trustno1","batman","dragon","pass","jordan","harley","ranger",
        "iwantu","buster","soccer","hockey","killer","george","hunter","punk",
        "admin","admin123","password1","password123","test","guest","root","toor",
        "pass123","hello","hello123","changeme","secret","temp","temp123","user"
    )

    private val KEYBOARD_WALKS = listOf(
        "qwerty","qwertyuiop","asdfgh","zxcvbn","qweasdzxc",
        "1qaz2wsx","!qaz@wsx","1q2w3e4r","1q2w3e","qazwsx"
    )

    /** Returns the password set for a given wave number. */
    fun wave(n: Int, target: String, basePasswords: List<String>): List<String> {
        val parts = target.substringBefore("@").split(".", "-", "_").filter { it.length > 2 }
        return when (n) {
            1    -> basePasswords + COMMON_PASSWORDS
            2    -> mutate(parts) + KEYBOARD_WALKS
            3    -> leetSpeak(parts + COMMON_PASSWORDS.take(20))
            4    -> compoundMatrix(parts)
            else -> fullExpansion(parts, basePasswords, n)
        }.distinct()
    }

    // email-local-part + year/symbol suffixes
    private fun mutate(parts: List<String>): List<String> = buildList {
        for (part in parts) {
            for (suf in YEAR_SUFFIXES) {
                add(part + suf)
                add(part.capitalize() + suf)
                add(part.uppercase() + suf)
            }
        }
        // combinations of two parts
        if (parts.size >= 2) {
            val a = parts[0]; val b = parts[1]
            YEAR_SUFFIXES.forEach { s -> add(a + b + s); add(b + a + s) }
        }
    }

    // leet substitution
    private fun leetSpeak(words: List<String>): List<String> = words.flatMap { word ->
        listOf(
            word,
            word.map { LEET[it.lowercaseChar()] ?: it }.joinToString(""),
            word.replaceFirstChar { it.uppercase() }.map { LEET[it.lowercaseChar()] ?: it }.joinToString("")
        )
    }

    // prefix × part × suffix matrix
    private fun compoundMatrix(parts: List<String>): List<String> = buildList {
        for (part in (parts + COMMON_PASSWORDS.take(10))) {
            for (pre in COMMON_PREFIXES) {
                for (suf in YEAR_SUFFIXES) {
                    add(pre + part + suf)
                }
            }
        }
    }

    // full expansion merging all strategies + reversal + mixed case
    private fun fullExpansion(parts: List<String>, base: List<String>, wave: Int): List<String> {
        val pool = (base + mutate(parts) + leetSpeak(parts) + compoundMatrix(parts) + COMMON_PASSWORDS + KEYBOARD_WALKS).distinct()
        val extra = pool.map { it.reversed() } + pool.map { it.replaceFirstChar { c -> c.uppercase() } }
        // Each successive wave adds length-filtered expansions
        val minLen = minOf(wave + 4, 12)
        return (pool + extra).filter { it.length >= minLen }.shuffled()
    }
}
