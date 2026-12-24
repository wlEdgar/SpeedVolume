package com.example.speedvolume

import java.io.OutputStream
import java.util.concurrent.Executors

object RootShell {
    private var proc: Process? = null
    private var out: OutputStream? = null
    private val exec = Executors.newSingleThreadExecutor()

    @Synchronized
    private fun write(cmd: String): Boolean = try {
        if (proc == null) { proc = Runtime.getRuntime().exec("su"); out = proc!!.outputStream }
        out!!.write((cmd + "\n").toByteArray()); out!!.flush(); true
    } catch (e: Exception) { proc = null; out = null; false }

    /** 在背景送出 n 次音量鍵。code: 24=音量+, 25=音量- */
    fun keys(code: Int, n: Int, onDone: ((Boolean) -> Unit)? = null) {
        if (n <= 0) return
        exec.execute {
            val ok = write("input keyevent " + List(n) { code }.joinToString(" "))
            onDone?.invoke(ok)
        }
    }
}
