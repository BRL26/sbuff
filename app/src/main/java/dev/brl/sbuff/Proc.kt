package dev.brl.sbuff

import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * Process helpers. proot runs the guest as traced child processes, so the whole tree has to be
 * killed when the server stops; otherwise the Freebuff CLI keeps running in the background.
 */
object Proc {
    /** Kill every proot child process started by this app, with all of its descendants. */
    fun killProotChildren() {
        val me = android.os.Process.myPid()
        val parentOf = HashMap<Int, Int>()
        val proots = ArrayList<Int>()
        val procDir = File("/proc")
        val entries = procDir.listFiles() ?: return
        for (entry in entries) {
            val pid = entry.name.toIntOrNull() ?: continue
            try {
                val stat = File(entry, "stat").readText()
                val close = stat.lastIndexOf(')')
                if (close < 0) continue
                val rest = stat.substring(close + 2).trim().split(' ')
                val ppid = rest.getOrNull(1)?.toIntOrNull() ?: continue
                parentOf[pid] = ppid
                if (ppid == me) {
                    val cmd = File(entry, "cmdline").readBytes().toString(Charsets.UTF_8)
                    if (cmd.contains("libproot.so")) proots.add(pid)
                }
            } catch (_: Exception) {
            }
        }
        for (pid in proots) killTree(pid, parentOf)
    }

    private fun killTree(root: Int, parentOf: Map<Int, Int>) {
        val children = HashMap<Int, MutableList<Int>>()
        for ((pid, ppid) in parentOf) {
            children.getOrPut(ppid) { ArrayList() }.add(pid)
        }
        val order = ArrayList<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val p = stack.removeLast()
            order.add(p)
            children[p]?.forEach { stack.addLast(it) }
        }
        for (p in order.reversed()) {
            try {
                Os.kill(p, OsConstants.SIGKILL)
            } catch (_: Exception) {
            }
        }
    }
}
