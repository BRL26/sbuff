package dev.brl.sbuff

import android.content.Context
import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

/**
 * The sbuff environment: an Ubuntu Linux root filesystem (glibc) unpacked from the APK and
 * run under proot, plus the helper scripts (linux, alpine alias, android, help) and AGENTS.md.
 */
object Env {
    const val BRIDGE_PORT = 47321
    private const val ROOTFS_ASSET = "rootfs.tgz"

    // Bump this whenever the bundled root filesystem changes. An old unpacked rootfs is then
    // replaced on the next server start (AGENTS.md and the workspace are kept).
    private const val ROOTFS_VERSION = "ubuntu-24.04.5"

    fun rootfs(ctx: Context): File = File(ctx.filesDir, "linux")
    fun workspace(ctx: Context): File = File(ctx.filesDir, "workspace")
    fun tmpDir(ctx: Context): File = File(ctx.cacheDir, "tmp").also { it.mkdirs() }
    fun agentsFile(ctx: Context): File = File(workspace(ctx), "AGENTS.md")

    private fun prootPath(ctx: Context): String =
        File(ctx.applicationInfo.nativeLibraryDir, "libproot.so").absolutePath

    private fun loaderPath(ctx: Context): String =
        File(ctx.applicationInfo.nativeLibraryDir, "libproot-loader.so").absolutePath

    private fun assetText(ctx: Context, name: String): String =
        ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun helpText(ctx: Context): String = assetText(ctx, "sbuff/help.txt")

    /**
     * Make sure the root filesystem, the helper scripts and AGENTS.md exist.
     * Safe to call from any thread; only the first call does the hard work.
     */
    @Synchronized
    fun ensure(ctx: Context, log: (String) -> Unit) {
        val ws = workspace(ctx)
        ws.mkdirs()
        val agents = agentsFile(ctx)
        if (!agents.exists() || agents.length() == 0L) {
            agents.writeText(assetText(ctx, "sbuff/AGENTS.md"))
        }

        // Remove the old Alpine rootfs from older app versions.
        val legacy = File(ctx.filesDir, "alpine")
        if (legacy.exists()) {
            try {
                legacy.deleteRecursively()
            } catch (_: Exception) {
            }
        }

        val root = rootfs(ctx)
        val marker = File(root, ".sbuff-ready")
        val ready = marker.exists() && try {
            marker.readText().trim() == ROOTFS_VERSION
        } catch (_: Exception) {
            false
        }
        if (!ready) {
            log("sbuff: unpacking Ubuntu Linux $ROOTFS_VERSION...")
            root.deleteRecursively()
            root.mkdirs()
            try {
                GZIPInputStream(BufferedInputStream(ctx.assets.open(ROOTFS_ASSET))).use { gz ->
                    Tar.extract(gz, root)
                }
            } catch (e: Exception) {
                root.deleteRecursively()
                throw e
            }
            marker.writeText("$ROOTFS_VERSION\n")
            log("sbuff: Ubuntu Linux $ROOTFS_VERSION is ready")
        }

        writeConfig(ctx, root)
        tmpDir(ctx)
    }

    private fun writeConfig(ctx: Context, root: File) {
        val resolv = File(root, "etc/resolv.conf")
        if (!resolv.isFile || resolv.length() == 0L) {
            try {
                resolv.delete()
                resolv.parentFile?.mkdirs()
                resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\nnameserver 9.9.9.9\n")
            } catch (_: Exception) {
            }
        }
        File(root, "root/sbuff").mkdirs()
        val etc = File(root, "etc/sbuff")
        etc.mkdirs()

        val linuxScript = assetText(ctx, "sbuff/linux.sh")
        writeFile(File(root, "usr/local/bin/linux"), linuxScript, true)
        // Compatibility alias for the old command name.
        writeFile(File(root, "usr/local/bin/alpine"), linuxScript, true)
        writeFile(File(root, "usr/local/bin/android"), assetText(ctx, "sbuff/android.sh"), true)
        writeFile(File(root, "usr/local/bin/help"), assetText(ctx, "sbuff/help.sh"), true)
        writeFile(File(etc, "help.txt"), helpText(ctx), false)

        // Experimental Freebuff Desktop host: setup, headless launcher and sign-in link helper.
        writeFile(File(root, "usr/local/bin/sbuff-setup-desktop"), assetText(ctx, "sbuff/desktop-setup.sh"), true)
        writeFile(File(root, "usr/local/bin/sbuff-desktop"), assetText(ctx, "sbuff/desktop-start.sh"), true)
        writeFile(File(root, "usr/local/bin/xdg-open"), assetText(ctx, "sbuff/xdg-open.sh"), true)
        File(root, "root/.config").mkdirs()

        // Unknown-command mini help: loaded by bash (BASH_ENV, profile, .bashrc).
        writeFile(File(etc, "sbuff/shell.sh"), assetText(ctx, "sbuff/shell.sh"), false)
        writeFile(File(root, "etc/profile.d/sbuff.sh"), ". /etc/sbuff/shell.sh\n", false)
        appendLineIfMissing(File(root, "root/.bashrc"), ". /etc/sbuff/shell.sh")

        // Use bash as /bin/sh. Bash reads BASH_ENV for non-interactive "sh -c" commands,
        // so the command_not_found_handle hook also runs there.
        if (File(root, "bin/bash").exists()) {
            val sh = File(root, "bin/sh")
            try {
                if (Os.readlink(sh.absolutePath) != "/bin/bash") {
                    sh.delete()
                    Os.symlink("/bin/bash", sh.absolutePath)
                }
            } catch (_: Exception) {
                try {
                    sh.delete()
                    Os.symlink("/bin/bash", sh.absolutePath)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun appendLineIfMissing(file: File, line: String) {
        file.parentFile?.mkdirs()
        val current = if (file.exists()) file.readText() else ""
        if (current.lineSequence().any { it.trim() == line }) return
        val prefix = if (current.isEmpty() || current.endsWith("\n")) "" else "\n"
        file.writeText(current + prefix + line + "\n")
    }

    private fun writeFile(file: File, text: String, executable: Boolean) {
        file.parentFile?.mkdirs()
        file.writeText(text)
        try {
            Os.chmod(file.absolutePath, if (executable) 493 else 420)
        } catch (_: Exception) {
            if (executable) file.setExecutable(true, false)
        }
    }

    /** Append a note to the end of AGENTS.md (the file the Freebuff CLI reads in /root/sbuff). */
    fun appendAgents(ctx: Context, text: String) {
        val ws = workspace(ctx)
        ws.mkdirs()
        val agents = agentsFile(ctx)
        if (!agents.exists()) agents.writeText(assetText(ctx, "sbuff/AGENTS.md"))
        val needsNewline = agents.length() > 0 && !agents.readText().endsWith("\n")
        FileOutputStream(agents, true).use { out ->
            val prefix = (if (needsNewline) "\n" else "") + "\n"
            out.write((prefix + text.trim() + "\n").toByteArray(Charsets.UTF_8))
        }
    }

    /** Build a process that runs a command inside the Ubuntu environment through proot. */
    fun newProotProcess(ctx: Context, argv: List<String>): Process {
        val root = rootfs(ctx).absolutePath
        val ws = workspace(ctx).absolutePath
        val cmd = ArrayList<String>()
        cmd.add(prootPath(ctx))
        cmd.add("--link2symlink")
        cmd.add("-0")
        cmd.add("-r")
        cmd.add(root)
        cmd.add("-b")
        cmd.add("/dev")
        cmd.add("-b")
        cmd.add("/proc")
        cmd.add("-b")
        cmd.add("/sys")
        cmd.add("-b")
        cmd.add("$ws:/root/sbuff")
        cmd.add("-w")
        cmd.add("/root/sbuff")
        cmd.addAll(argv)

        val pb = ProcessBuilder(cmd)
        pb.directory(ctx.filesDir)
        pb.redirectErrorStream(true)
        val env = pb.environment()
        // proot itself needs a writable temp dir and an executable loader. The loader ships in
        // nativeLibraryDir (libproot-loader.so), which is the only place Android allows exec on.
        env["PROOT_TMP_DIR"] = tmpDir(ctx).absolutePath
        env["PROOT_LOADER"] = loaderPath(ctx)
        env["HOME"] = "/root"
        env["XDG_CONFIG_HOME"] = "/root/.config"
        env["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        env["TERM"] = "xterm-256color"
        env["LANG"] = "C.UTF-8"
        env["PWD"] = "/root/sbuff"
        env["SBUFF_PORT"] = BRIDGE_PORT.toString()
        env["SBUFF_TOKEN"] = AndroidBridge.token
        // Load the unknown-command mini help in non-interactive bash/sh commands.
        env["BASH_ENV"] = "/etc/sbuff/shell.sh"
        env["ENV"] = "/etc/sbuff/shell.sh"
        return pb.start()
    }
}
