package dev.brl.sbuff

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.Executors

/**
 * The server. "Server on" means the official Freebuff CLI runs inside Ubuntu Linux on this
 * phone, with the Android bridge up so the android command works. "Server off" stops both.
 */
object ServerCore {
    enum class Status { OFF, STARTING, ON, STOPPING }

    @Volatile
    var status: Status = Status.OFF
        private set

    private const val MAX_LINES = 1200
    private val lines = ArrayDeque<String>()
    private val logLock = Any()
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "sbuff-server").apply { isDaemon = true }
    }

    @Volatile
    private var generation = 0

    @Volatile
    private var setupProcess: Process? = null

    @Volatile
    private var cliProcess: Process? = null

    @Volatile
    private var cliInput: OutputStream? = null

    /** Called when the status changes. May run on any thread. */
    var listener: (() -> Unit)? = null

    fun snapshot(): Pair<Status, List<String>> {
        val copy: List<String>
        synchronized(logLock) { copy = lines.toList() }
        return status to copy
    }

    fun log(raw: String) {
        val clean = Ansi.strip(raw).trimEnd()
        if (clean.isEmpty()) return
        synchronized(logLock) {
            lines.addLast(clean)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
    }

    fun clearLog() {
        synchronized(logLock) { lines.clear() }
    }

    private fun setStatus(s: Status) {
        status = s
        listener?.invoke()
    }

    private fun cliInstalled(ctx: Context): Boolean =
        File(Env.rootfs(ctx), "usr/local/bin/freebuff").exists()

    fun start(ctx: Context) {
        if (status != Status.OFF) return
        val app = ctx.applicationContext
        setStatus(Status.STARTING)
        val gen = ++generation
        worker.execute {
            try {
                log("sbuff: starting server")
                Env.ensure(app) { log(it) }
                if (gen != generation) return@execute

                if (!AndroidBridge.start(app) { log(it) }) {
                    throw IllegalStateException("cannot listen on 127.0.0.1:${Env.BRIDGE_PORT}")
                }
                if (gen != generation) {
                    AndroidBridge.stop()
                    return@execute
                }

                if (!cliInstalled(app)) {
                    log("sbuff: installing the Freebuff CLI in Ubuntu (first run, this takes a few minutes)")
                    val code = runSetup(
                        app, gen,
                        listOf(
                            "/bin/bash", "-c",
                            "export DEBIAN_FRONTEND=noninteractive; " +
                                "apt-get update -qq && " +
                                "apt-get install -y -qq --no-install-recommends " +
                                "nodejs npm ca-certificates netcat-openbsd && " +
                                // /bin/sh as bash: bash reads BASH_ENV, so commands run with "sh -c"
                                // get the unknown-command mini help too.
                                "ln -sf /bin/bash /bin/sh && " +
                                "npm install -g freebuff --no-fund --no-audit && " +
                                "/usr/local/bin/freebuff --version"
                        )
                    )
                    if (gen != generation) return@execute
                    if (code != 0 || !cliInstalled(app)) {
                        throw IllegalStateException(
                            "could not install the Freebuff CLI (exit code $code). Check the network connection and try again."
                        )
                    }
                    log("sbuff: Freebuff CLI installed")
                }

                if (gen != generation) return@execute
                launchCli(app, gen)
            } catch (e: Throwable) {
                if (gen == generation) {
                    log("sbuff: ${e.message ?: e.javaClass.simpleName}")
                    setupProcess = null
                    cliProcess = null
                    cliInput = null
                    Proc.killProotChildren()
                    AndroidBridge.stop()
                    setStatus(Status.OFF)
                }
            }
        }
    }

    /** Run an install step inside Ubuntu and stream its output to the terminal log. */
    private fun runSetup(app: Context, gen: Int, argv: List<String>): Int {
        if (gen != generation) return -1
        val p = Env.newProotProcess(app, argv)
        setupProcess = p
        if (gen != generation) {
            p.destroyForcibly()
            return -1
        }
        pump(p) { line -> if (gen == generation) log(line) else Unit }
        val code = try {
            p.waitFor()
        } catch (_: Exception) {
            -1
        }
        setupProcess = null
        return code
    }

    private fun launchCli(app: Context, gen: Int) {
        val p = Env.newProotProcess(app, listOf("/usr/local/bin/freebuff"))
        if (gen != generation) {
            p.destroyForcibly()
            return
        }
        cliProcess = p
        cliInput = p.outputStream
        log("sbuff: Freebuff CLI started in /root/sbuff (Ubuntu)")
        setStatus(Status.ON)

        Thread({
            pump(p) { line -> if (gen == generation) log(line) else Unit }
            val code = try {
                p.waitFor()
            } catch (_: Exception) {
                -1
            }
            if (gen == generation) {
                log("sbuff: Freebuff CLI exited (code $code)")
                cliProcess = null
                cliInput = null
                Proc.killProotChildren()
                AndroidBridge.stop()
                setStatus(Status.OFF)
            }
        }, "sbuff-cli").apply { isDaemon = true }.start()
    }

    private fun pump(p: Process, sink: (String) -> Unit) {
        try {
            BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    sink(line)
                }
            }
        } catch (_: Exception) {
        }
    }

    /** Stop the server: kill the Freebuff CLI tree and close the Android bridge. */
    fun stop() {
        if (status == Status.OFF) return
        generation++
        setStatus(Status.STOPPING)
        try {
            setupProcess?.destroyForcibly()
        } catch (_: Exception) {
        }
        try {
            cliProcess?.destroyForcibly()
        } catch (_: Exception) {
        }
        setupProcess = null
        cliProcess = null
        cliInput = null
        Proc.killProotChildren()
        AndroidBridge.stop()
        log("sbuff: server stopped")
        setStatus(Status.OFF)
    }

    /** Send one line to the Freebuff CLI's input. Returns false when the CLI is not running. */
    fun sendInput(line: String): Boolean {
        val out = cliInput ?: return false
        return try {
            out.write((line + "\n").toByteArray(Charsets.UTF_8))
            out.flush()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Run "linux <args>" (or its alias "alpine") from the sbuff app terminal. */
    fun runLinuxFromApp(ctx: Context, args: List<String>) {
        val app = ctx.applicationContext
        try {
            Env.ensure(app) { log(it) }
            val p = Env.newProotProcess(app, listOf("/usr/local/bin/linux") + args)
            pump(p) { log(it) }
            val code = p.waitFor()
            if (code != 0) log("[exit code $code]")
        } catch (e: Exception) {
            log("sbuff: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Run "android <args>" from the sbuff app terminal. Works even when the server is off. */
    fun runAndroidFromApp(ctx: Context, args: List<String>) {
        val result = AndroidBridge.runOnPhone(ctx.applicationContext, args)
        for (line in result.output.split('\n')) {
            log(line)
        }
        if (result.exit != 0) log("[exit code ${result.exit}]")
    }
}
