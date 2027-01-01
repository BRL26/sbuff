package dev.brl.sbuff

/**
 * Small text helpers that do not depend on Android, so they can be unit tested on the JVM.
 */
object ShellWords {
    /** Split a command line into words. Supports single quotes, double quotes and backslash escapes. */
    fun split(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inWord = false
        var quote = '\u0000'
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quote != '\u0000' -> {
                    if (c == quote) quote = '\u0000' else cur.append(c)
                    inWord = true
                }
                c == '\'' || c == '"' -> {
                    quote = c
                    inWord = true
                }
                c == '\\' && i + 1 < line.length -> {
                    cur.append(line[i + 1])
                    i++
                    inWord = true
                }
                c.isWhitespace() -> {
                    if (inWord) {
                        out.add(cur.toString())
                        cur.setLength(0)
                        inWord = false
                    }
                }
                else -> {
                    cur.append(c)
                    inWord = true
                }
            }
            i++
        }
        if (inWord) out.add(cur.toString())
        return out
    }

    /** Quote one argument for /system/bin/sh. */
    fun shellQuote(arg: String): String {
        if (arg.isEmpty()) return "''"
        val safe = arg.all { it.isLetterOrDigit() || it in "_@%+=:,./-" }
        if (safe) return arg
        return "'" + arg.replace("'", "'\\''") + "'"
    }
}

object Ansi {
    private val csi = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")
    private val osc = Regex("\u001B\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)")
    private val ctrl = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

    /** Remove terminal escape sequences and control characters so output can be shown as plain text. */
    fun strip(s: String): String {
        var t = s.replace(csi, "").replace(osc, "")
        t = t.replace("\r", "")
        return t.replace(ctrl, "")
    }
}
