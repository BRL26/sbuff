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
            File("src/main/assets/alpine-minirootfs.tgz"),
            File("app/src/main/assets/alpine-minirootfs.tgz"),
        )
        return candidates.firstOrNull { it.exists() } ?: error("asset not found")
    }

    @Test
    fun extractsTheAlpineRootfs() {
        val dest = Files.createTempDirectory("sbuff-tar-test").toFile()
        dest.deleteOnExit()
        val warnings = ArrayList<String>()
        GZIPInputStream(asset().inputStream().buffered()).use { gz ->
            Tar.extract(gz, dest, { warnings.add(it) }, jvmOps)
        }
        assertTrue("unexpected warnings: $warnings", warnings.isEmpty())

        val busybox = File(dest, "bin/busybox")
        assertTrue(busybox.isFile)
        assertTrue(busybox.canExecute())
        assertEquals(919304L, busybox.length())

        val sh = File(dest, "bin/sh").toPath()
        assertTrue(Files.isSymbolicLink(sh))
        assertEquals("/bin/busybox", Files.readSymbolicLink(sh).toString())

        assertEquals("3.22.8", File(dest, "etc/alpine-release").readText().trim())
        assertTrue(File(dest, "lib/ld-musl-aarch64.so.1").canExecute())
        assertTrue(File(dest, "etc/ssl/certs/ca-certificates.crt").length() > 100)
        assertTrue(File(dest, "root").isDirectory)
        assertTrue(Files.isSymbolicLink(File(dest, "usr/bin/nc").toPath()))
        assertFalse(File(dest, "etc/sbuff").exists())
    }
}
