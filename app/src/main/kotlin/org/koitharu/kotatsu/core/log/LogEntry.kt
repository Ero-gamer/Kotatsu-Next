package org.koitharu.kotatsu.core.log

/**
 * One captured log line. [msg] starts with the thread as `[name] `. [time] is the capture time (epoch ms); entries
 * parsed back from the log files carry only the printed [stamp] (the files do not store the year).
 */
class LogEntry(
    val time: Long,
    val level: Int,
    val tag: String,
    val msg: String,
    val stamp: String? = null,
) {

    val letter: Char
        get() = levelLetter(level)
}

/** Level numbers are the ones of [android.util.Log]: 2 = verbose ... 6 = error. */
internal fun levelLetter(level: Int): Char = when {
    level >= 6 -> 'E'
    level == 5 -> 'W'
    level == 4 -> 'I'
    level == 3 -> 'D'
    else -> 'V'
}

internal fun letterLevel(letter: Char): Int = when (letter) {
    'E', 'F', 'A' -> 6
    'W' -> 5
    'I' -> 4
    'D' -> 3
    else -> 2
}
