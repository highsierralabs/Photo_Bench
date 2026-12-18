package com.highsierralabs.photobench

/**
 * The licence text as the help screen shows it (pre-review fix A-2): the file is hard-wrapped at about 80 columns for a
 * terminal, which a phone's narrower line breaks again mid-sentence. Pure.
 */
internal object Licence {
    /** The text's paragraphs (separated by blank lines), each unwrapped into one line with its indentation dropped. */
    fun paragraphs(raw: String): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) out += current.toString()
            current.setLength(0)
        }
        for (line in raw.lines()) {
            val t = line.trim()
            if (t.isEmpty()) {
                flush()
                continue
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(t.replace(Regex("\\s+"), " "))
        }
        flush()
        return out
    }
}
