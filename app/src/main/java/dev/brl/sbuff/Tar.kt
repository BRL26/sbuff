package dev.brl.sbuff

import android.system.Os
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Minimal tar extractor for the Alpine mini root filesystem.
 * Handles regular files, directories, symlinks, hard links, GNU long names and PAX headers,
 * and keeps file modes and symlinks (Alpine depends on both).
 */
object Tar {
    private const val BLOCK = 512

    /** File system operations, so the extractor can be tested on the JVM. */
    interface Ops {
        fun chmod(path: String, mode: Int)
        fun symlink(target: String, link: String)
        fun link(existing: String, link: String)
    }

    private val androidOps = object : Ops {
        override fun chmod(path: String, mode: Int) {
            Os.chmod(path, mode)
        }

        override fun symlink(target: String, link: String) {
            Os.symlink(target, link)
        }

        override fun link(existing: String, link: String) {
            Os.link(existing, link)
        }
    }

    fun extract(stream: InputStream, dest: File, warn: (String) -> Unit = {}, ops: Ops = androidOps) {
        val base = dest.canonicalFile
        var longName: String? = null
        var longLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        var paxSize: Long? = null
        val header = ByteArray(BLOCK)

        while (true) {
            if (!readFully(stream, header, 0, BLOCK)) return
            if (header.all { it == 0.toByte() }) return

            val rawName = cString(header, 0, 100)
            val mode = parseNumber(header, 100, 8).toInt()
            var size = parseNumber(header, 124, 12)
            val type = header[156].toInt().toChar()
            val rawLink = cString(header, 157, 100)
            val prefix = cString(header, 345, 155)

            if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                if (size < 0 || size > 4L * 1024 * 1024) return
                val data = readExact(stream, size.toInt())
                val text = String(data, Charsets.UTF_8)
                when (type) {
                    'L' -> longName = text.trimEnd('\u0000')
                    'K' -> longLink = text.trimEnd('\u0000')
                    else -> {
                        for (raw in text.split('\n')) {
                            val sp = raw.indexOf(' ')
                            if (sp <= 0) continue
                            val kv = raw.substring(sp + 1).trimEnd('\r')
                            val eq = kv.indexOf('=')
                            if (eq <= 0) continue
                            val key = kv.substring(0, eq)
                            val value = kv.substring(eq + 1)
                            when (key) {
                                "path" -> paxPath = value
                                "linkpath" -> paxLink = value
                                "size" -> paxSize = value.toLongOrNull()
                            }
                        }
                    }
                }
                skipPadding(stream, size)
                continue
            }

            var name = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
            longName?.let { name = it }
            longName = null
            paxPath?.let { name = it }
            paxPath = null
            var link = rawLink
            longLink?.let { link = it }
            longLink = null
            paxLink?.let { link = it }
            paxLink = null
            paxSize?.let { size = it }
            paxSize = null

            val rel = normalize(name)
            if (rel == null) {
                warn("skipping unsafe path: $name")
                skipData(stream, size)
                continue
            }
            if (rel.isEmpty()) {
                skipData(stream, size)
                continue
            }
            val out = File(base, rel)
            if (!out.canonicalPath.startsWith(base.path + File.separator)) {
                warn("skipping path outside rootfs: $name")
                skipData(stream, size)
                continue
            }

            try {
                when (type) {
                    '5' -> {
                        out.mkdirs()
                        chmod(out, mode, ops)
                        skipData(stream, size)
                    }
                    '0', '\u0000', '7' -> {
                        out.parentFile?.mkdirs()
                        if (out.isDirectory) out.deleteRecursively()
                        FileOutputStream(out).use { fos -> copyExactly(stream, fos, size) }
                        chmod(out, mode, ops)
                        skipPadding(stream, size)
                    }
                    '2' -> {
                        out.parentFile?.mkdirs()
                        out.delete()
                        ops.symlink(link, out.absolutePath)
                        skipData(stream, size)
                    }
                    '1' -> {
                        val targetRel = normalize(link)
                        out.parentFile?.mkdirs()
                        out.delete()
                        if (targetRel == null || targetRel.isEmpty()) {
                            warn("bad hard link: $name -> $link")
                        } else {
                            ops.link(File(base, targetRel).absolutePath, out.absolutePath)
                        }
                        skipData(stream, size)
                    }
                    else -> skipData(stream, size)
                }
            } catch (e: Exception) {
                warn("skipping $rel: ${e.message ?: e.javaClass.simpleName}")
                skipDataSafe(stream, size)
            }
        }
    }

    private fun normalize(name: String): String? {
        val parts = ArrayList<String>()
        for (p in name.replace('\\', '/').split('/')) {
            when (p) {
                "", "." -> {}
                ".." -> return null
                else -> parts.add(p)
            }
        }
        return parts.joinToString("/")
    }

    private fun chmod(file: File, mode: Int, ops: Ops) {
        if (mode <= 0) return
        try {
            ops.chmod(file.absolutePath, mode and 0x1FF)
        } catch (_: Exception) {
            try {
                if (mode and 0x40 != 0) file.setExecutable(true, false)
            } catch (_: Exception) {
            }
        }
    }

    private fun readFully(stream: InputStream, buf: ByteArray, off: Int, len: Int): Boolean {
        var done = 0
        while (done < len) {
            val n = stream.read(buf, off + done, len - done)
            if (n < 0) return done == len
            done += n
        }
        return true
    }

    private fun readExact(stream: InputStream, size: Int): ByteArray {
        val data = ByteArray(size)
        var done = 0
        while (done < size) {
            val n = stream.read(data, done, size - done)
            if (n < 0) throw EOFException("unexpected end of tar")
            done += n
        }
        return data
    }

    private fun copyExactly(stream: InputStream, out: FileOutputStream, size: Long) {
        val buf = ByteArray(16 * 1024)
        var left = size
        while (left > 0) {
            val want = minOf(left, buf.size.toLong()).toInt()
            val n = stream.read(buf, 0, want)
            if (n < 0) throw EOFException("unexpected end of tar")
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun skipData(stream: InputStream, size: Long) {
        var left = size
        val buf = ByteArray(8192)
        while (left > 0) {
            val want = minOf(left, buf.size.toLong()).toInt()
            val n = stream.read(buf, 0, want)
            if (n < 0) return
            left -= n
        }
        skipPadding(stream, size)
    }

    private fun skipDataSafe(stream: InputStream, size: Long) {
        try {
            skipData(stream, size)
        } catch (_: Exception) {
        }
    }

    private fun skipPadding(stream: InputStream, size: Long) {
        val pad = ((BLOCK - (size % BLOCK)) % BLOCK).toInt()
        if (pad == 0) return
        val buf = ByteArray(pad)
        readFully(stream, buf, 0, pad)
    }

    private fun parseNumber(buf: ByteArray, off: Int, len: Int): Long {
        if (buf[off].toInt() and 0x80 != 0) {
            var v = 0L
            for (i in 1 until len) {
                v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
            }
            return v
        }
        var v = 0L
        var i = off
        val end = off + len
        while (i < end && (buf[i] == ' '.code.toByte() || buf[i] == 0.toByte())) i++
        while (i < end) {
            val c = buf[i].toInt() and 0xFF
            if (c < '0'.code || c > '7'.code) break
            v = v * 8 + (c - '0'.code)
            i++
        }
        return v
    }

    private fun cString(buf: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && buf[end] != 0.toByte()) end++
        return String(buf, off, end - off, Charsets.UTF_8)
    }
}
