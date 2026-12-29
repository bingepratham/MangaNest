package com.example.manhwanest.update

/** Compares dotted versions number by number; "2.10.0" is newer than "2.9.0". */
object VersionCompare {
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff > 0
        }
        return false
    }

    private fun parts(version: String): List<Int>? {
        val core = version.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').substringBefore('+')
        val numbers = core.split('.').map { it.toIntOrNull() ?: return null }
        return numbers.ifEmpty { null }
    }
}
