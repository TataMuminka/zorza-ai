package pl.tatamuminka.zorza.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-memory ring buffer of diagnostic events, shareable from the UI. */
object DiagLog {
    private const val MAX_LINES = 500
    private val lines = ArrayDeque<String>()
    private val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun add(message: String) {
        if (lines.size >= MAX_LINES) lines.removeFirst()
        lines.addLast("${format.format(Date())} $message")
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n")
}
