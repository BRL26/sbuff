package dev.brl.sbuff

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.Executors

/**
 * The server. "Server on" runs Freebuff Desktop headless in Ubuntu on this phone, with the
 * Android bridge up so the android command works. The normal Freebuff app can then use this
 * phone as a host when Freebuff Desktop is signed in to the same account. "Server off" stops both.
 * This is experimental.
 */
object ServerCore {
    enum class Status { OFF, STARTING, ON, STOPPING }

    @Volatile
    var status: Status = Status.OFF
        private set

    /** The Freebuff sign-in link that Freebuff Desktop asked the browser to open. */
    @Volatile
    var signInUrl: String? = null
        private set

    /** True when Freebuff Desktop has a saved Freebuff session in Ubuntu. */
    @Volatile
    var signedIn: Boolean = false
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
    private var appContext: Context? = null

    @Volatile
    private var setupProcess: Process? = null

    @Volatile
    private var desktopProcess: Process? = null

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

    private fun desktopInstalled(ctx: Context): Boolean =
        File(Env.rootfs(ctx), "opt/Freebuff/freebuff").exists()

    private fun authFile(ctx: Context): File =
        File(Env.rootfs(ctx), "root/.config/freebuff-desktop/state.json.auth-secrets.json")

    private fun isSignedIn(ctx: Context): Boolean =
        authFile(ctx).let { it.isFile && it.length() > 0 }

    fun start(ctx: Context) {
        if (status != Status.OFF) return
        val app = ctx.applicationContext
        appContext = app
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

                if (!desktopInstalled(app)) {
                    log("sbuff: installing Freebuff Desktop in Ubuntu (experimental, first run)")
                    log("sbuff: this needs about 1 GB of free space and a fast network. It can take several minutes.")
                    val code = runSetup(app, gen, listOf("/usr/local/bin/sbuff-setup-desktop"))
                    if (gen != generation) return@execute
                    if (code != 0 || !desktopInstalled(app)) {
                        throw IllegalStateException(
                            "could not install Freebuff Desktop (exit code $code). Check the network connection and free storage, then try again."
                        )
                    }
                    log("sbuff: Freebuff Desktop installed")
                }

                if (gen != generation) return@execute
                launchDesktop(app, gen)
            } catch (e: Throwable) {
                if (gen == generation) {
                    log("sbuff: ${e.message ?: e.javaClass.simpleName}")
                    setupProcess = null
                    desktopProcess = null
                    signInUrl = null
                    signedIn = false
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

    private fun launchDesktop(app: Context, gen: Int) {
        val root = Env.rootfs(app)
        val urlFile = File(root, "root/.config/sbuff-signin-url")
        try {
            urlFile.delete()
        } catch (_: Exception) {
        }
        signInUrl = null
        signedIn = isSignedIn(app)

        val p = Env.newProotProcess(
            app,
            listOf(
                "/usr/bin/xvfb-run", "-a", "-s", "-screen 0 1280x800x24",
                "/usr/local/bin/sbuff-desktop"
            )
        )
        if (gen != generation) {
            p.destroyForcibly()
            return
        }
        desktopProcess = p
        log("sbuff: Freebuff Desktop started in a virtual display (experimental)")
        if (signedIn) {
            log("sbuff: Freebuff Desktop is signed in")
        } else {
            log("sbuff: waiting for sign-in. sbuff will open the Freebuff sign-in page in the browser.")
            log("sbuff: if the browser does not open, tap \"Open sign-in page\".")
        }
        setStatus(Status.ON)

        Thread({ watchDesktop(app, gen, urlFile) }, "sbuff-desktop-watch").apply {
            isDaemon = true
        }.start()

        Thread({
            pump(p) { line ->
                if (gen == generation && !isNoise(line)) log(line)
            }
            val code = try {
                p.waitFor()
            } catch (_: Exception) {
                -1
            }
            if (gen == generation) {
                log("sbuff: Freebuff Desktop exited (code $code)")
                desktopProcess = null
                signInUrl = null
                signedIn = false
                Proc.killProotChildren()
                AndroidBridge.stop()
                setStatus(Status.OFF)
            }
        }, "sbuff-desktop").apply { isDaemon = true }.start()
    }

    /** Watch for the Desktop sign-in link and for the saved session, once per second. */
    private fun watchDesktop(app: Context, gen: Int, urlFile: File) {
        val state = authFile(app)
        var wasSignedIn = signedIn
        var lastOpened: String? = null
        while (gen == generation && status != Status.OFF) {
            try {
                if (!wasSignedIn && state.isFile && state.length() > 0) {
                    wasSignedIn = true
                    signedIn = true
                    signInUrl = null
                    log("sbuff: Freebuff Desktop is signed in. This phone is now a host for the normal Freebuff app.")
                    listener?.invoke()
                }
                if (!wasSignedIn && urlFile.isFile) {
                    val url = urlFile.readLines().firstOrNull { it.isNotBlank() }?.trim()
                    if (url != null && url.startsWith("http") && url != lastOpened) {
                        lastOpened = url
                        signInUrl = url
                        log("sbuff: opening the Freebuff sign-in page in the phone browser")
                        log("sbuff: if the browser does not open, tap \"Open sign-in page\".")
                        openInBrowser(app, url)
                        listener?.invoke()
                    }
                }
            } catch (_: Exception) {
            }
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun isNoise(line: String): Boolean {
        val l = line.trim()
        return l.contains("Failed to connect to the bus") ||
            l.contains("[ERROR:dbus/") ||
            l.contains("Floss manager service not available") ||
            l.contains("Failed to connect to PrepareForShutdown") ||
            l.contains("Failed to connect to PrepareForSleep") ||
            l.contains("org.freedesktop.login1 not available") ||
            l.contains("None of the known D-Bus ScreenSaver services")
    }

    private fun openInBrowser(ctx: Context, url: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            true
        } catch (e: Exception) {
            log("sbuff: could not open the browser: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    /** Open the saved Freebuff sign-in link in the phone browser. Called by the app button. */
    fun openSignIn(): Boolean {
        val url = signInUrl ?: return false
        val ctx = appContext ?: return false
        return openInBrowser(ctx, url)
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

    /** Stop the server: kill the Freebuff Desktop tree and close the Android bridge. */
    fun stop() {
        if (status == Status.OFF) return
        generation++
        setStatus(Status.STOPPING)
        try {
            setupProcess?.destroyForcibly()
        } catch (_: Exception) {
        }
        try {
            desktopProcess?.destroyForcibly()
        } catch (_: Exception) {
        }
        setupProcess = null
        desktopProcess = null
        signInUrl = null
        signedIn = false
        Proc.killProotChildren()
        AndroidBridge.stop()
        log("sbuff: server stopped")
        setStatus(Status.OFF)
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
