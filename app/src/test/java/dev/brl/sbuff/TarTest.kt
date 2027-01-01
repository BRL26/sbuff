package dev.brl.sbuff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.GZIPInputStream

class TarTest {
    private val jvmOps = object : Tar.Ops {
        override fun chmod(path: String, mode: Int) {
            if (mode and 0x40 != 0) File(path).setExecutable(true, false)
        }

        override fun symlink(target: String, link: String) {
            Files.createSymbolicLink(Paths.get(link), Paths.get(target))
        }

        override fun link(existing: String, link: String) {
            Files.createLink(Paths.get(link), Paths.get(existing))
        }
    }

    private fun asset(): File {
        val candidates = listOf(
            File("src/main/assets/rootfs.tgz"),
            File("app/src/main/assets/rootfs.tgz"),
        )
        return candidates.firstOrNull { it.exists() } ?: error("asset not found")
    }

    @Test
    fun extractsTheUbuntuRootfs() {
        val dest = Files.createTempDirectory("sbuff-tar-test").toFile()
        dest.deleteOnExit()
        val warnings = ArrayList<String>()
        GZIPInputStream(asset().inputStream().buffered()).use { gz ->
            Tar.extract(gz, dest, { warnings.add(it) }, jvmOps)
        }
        assertTrue("unexpected warnings: $warnings", warnings.isEmpty())

        val bash = File(dest, "bin/bash")
        assertTrue(bash.isFile)
        assertTrue(bash.canExecute())
        assertTrue(File(dest, "usr/bin/apt").exists())
        assertTrue(File(dest, "usr/bin/dpkg").exists())
        assertTrue(File(dest, "usr/lib/aarch64-linux-gnu/libc.so.6").exists())
        assertTrue(File(dest, "lib/ld-linux-aarch64.so.1").exists())

        val sh = File(dest, "bin/sh").toPath()
        assertTrue(Files.isSymbolicLink(sh))
        assertEquals("dash", Files.readSymbolicLink(sh).toString())

        val osRelease = File(dest, "etc/os-release").readText()
        assertTrue(osRelease, osRelease.contains("Ubuntu 24.04"))
        assertTrue(File(dest, "etc/apt/sources.list.d/ubuntu.sources").length() > 100)
        assertTrue(File(dest, "root").isDirectory)
        assertFalse(File(dest, "etc/sbuff").exists())
    }
}
