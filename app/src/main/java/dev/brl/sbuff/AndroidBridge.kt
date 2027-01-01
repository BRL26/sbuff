package dev.brl.sbuff

import android.content.Context
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64

/**
 * The "android" side of the host. A tiny TCP server on 127.0.0.1 that runs commands in the
 * phone's shell as the app user (like Termux), or through su when root is available.
 * The android script inside Alpine talks to it.
 */
object AndroidBridge {
    data class Result(val exit: Int, val output: String)

    private const val MAX_OUTPUT = 512 * 1024

    @Volatile
    var token: String = ""
        private set

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var tokenFile: File? = null

    fun start(ctx: Context, log: (String) -> Unit): Boolean {
        stop()
        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), Env.BRIDGE_PORT))
            val newToken = newToken()
            val file = File(Env.rootfs(ctx), "etc/sbuff/token")
            file.parentFile?.mkdirs()
            file.writeText(newToken + "\n")
            tokenFile = file
            token = newToken
            serverSocket = ss
            running = true
            Thread({ acceptLoop(ctx.applicationContext, ss, log) }, "sbuff-bridge").apply {
                isDaemon = true
            }.start()
            log("sbuff: Android bridge is on 127.0.0.1:${Env.BRIDGE_PORT}")
            true
        } catch (e: Exception) {
            log("sbuff: cannot start the Android bridge: ${e.message ?: e.javaClass.simpleName}")
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
            running = false
            token = ""
            false
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        token = ""
        try {
            tokenFile?.delete()
        } catch (_: Exception) {
        }
        tokenFile = null
    }

    private fun newToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val sb = StringBuilder()
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    private fun acceptLoop(ctx: Context, ss: ServerSocket, log: (String) -> Unit) {
        while (running) {
            val socket = try {
                ss.accept()
            } catch (e: Exception) {
                if (!running) break
                log("sbuff: bridge error: ${e.message ?: e.javaClass.simpleName}")
                continue
            }
            Thread({ handle(ctx, socket) }, "sbuff-bridge-conn").apply { isDaemon = true }.start()
        }
    }

    private fun handle(ctx: Context, socket: Socket) {
        try {
            socket.use { s ->
                s.soTimeout = 10000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val out = s.getOutputStream()

                val magic = reader.readLine()
                val gotToken = reader.readLine()
                val count = reader.readLine()?.toIntOrNull()
                if (magic != "SBUFF/1" || gotToken != token || count == null || count !in 0..64) {
                    writeResponse(out, 126, "sbuff: bad request\n")
                    return
                }
                val args = ArrayList<String>()
                for (i in 0 until count) {
                    val line = reader.readLine() ?: break
                    args.add(String(Base64.getDecoder().decode(line.trim()), Charsets.UTF_8))
                }
                s.soTimeout = 0
                val result = runOnPhone(ctx, args)
                writeResponse(out, result.exit, result.output)
            }
        } catch (_: Exception) {
            // Client went away or sent a broken request.
        }
    }

    private fun writeResponse(out: OutputStream, exit: Int, text: String) {
        try {
            out.write("EXIT $exit\n".toByteArray(Charsets.UTF_8))
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
        } catch (_: Exception) {
        }
    }

    /**
     * Run one "android" command. This is used both by the bridge (from inside Alpine) and
     * directly by the sbuff app terminal.
     */
    fun runOnPhone(ctx: Context, args: List<String>): Result {
        if (args.isEmpty()) return Result(2, "usage: android <command...>\n")
        if (args[0] == "su") {
            if (args.size < 2) return Result(2, "usage: android su -c '<command>'\n")
            val su = findSu()
                ?: return Result(
                    127,
                    "sbuff: root is not available on this phone (no su found).\n" +
                        "sbuff: root is optional. Run android commands without su.\n"
                )
            return exec(ctx, listOf(su) + args.drop(1))
        }
        val cmd = args.joinToString(" ") { ShellWords.shellQuote(it) }
        return exec(ctx, listOf("/system/bin/sh", "-c", cmd))
    }

    private fun findSu(): String? {
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/debug_ram/su",
            "/data/adb/magisk/su",
            "/data/adb/ksu/bin/su"
        )
        for (p in candidates) {
            val f = File(p)
            if (f.exists() && f.canExecute()) return p
        }
        return null
    }

    private fun exec(ctx: Context, command: List<String>): Result {
        return try {
            val pb = ProcessBuilder(command)
            pb.directory(Env.workspace(ctx))
            pb.redirectErrorStream(true)
            val env = pb.environment()
            val oldPath = env["PATH"] ?: "/system/bin"
            env["PATH"] = oldPath +
                ":/system/xbin:/sbin:/vendor/bin:/product/bin:/data/adb/magisk:/data/adb/ksu/bin"
            env["HOME"] = ctx.filesDir.absolutePath
            val p = pb.start()
            val bytes = p.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = try {
                        input.read(buf)
                    } catch (_: Exception) {
                        -1
                    }
                    if (n < 0) break
                    if (out.size() < MAX_OUTPUT) {
                        out.write(buf, 0, minOf(n, MAX_OUTPUT - out.size()))
                    }
                }
                out.toByteArray()
            }
            val code = p.waitFor()
            Result(code, String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            Result(127, "sbuff: cannot run command: ${e.message ?: e.javaClass.simpleName}\n")
        }
    }
}
