package me.bmax.apatch.util

import android.os.Handler
import android.os.Looper
import android.util.Log
import me.bmax.apatch.APApplication
import me.bmax.apatch.apApp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

enum class ShellMode(val label: String) {
    NORMAL("Normal Shell"),
    ROOT("Root Shell")
}

class ShellTerminalController(
    private val onOutputUpdate: (String) -> Unit,
    private val onSessionExit: (Int) -> Unit
) {
    companion object {
        private const val TAG = "ShellTerminalCtrl"
        private val ANSI_CSI_REGEX = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")
        private val ANSI_OSC_REGEX = Regex("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    private var ptyFd: Int = -1
    private var childPid: Int = -1
    private var inputStream: FileInputStream? = null
    private var outputStream: FileOutputStream? = null
    private var readerThread: Thread? = null
    private var waiterThread: Thread? = null

    private val buffer = StringBuilder()
    private val lock = Any()

    var currentMode: ShellMode = ShellMode.NORMAL
        private set

    fun start(mode: ShellMode, rows: Int = 28, cols: Int = 80) {
        stop()
        currentMode = mode

        synchronized(lock) {
            buffer.clear()
        }

        val envVars = arrayOf(
            "TERM=xterm-256color",
            "PATH=/sbin:/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/system_ext/bin:/system/bin:/system/xbin:/odm/bin:/vendor/bin:${APApplication.APATCH_FOLDER}bin",
            "HOME=${apApp.filesDir.absolutePath}",
            "TMPDIR=${apApp.cacheDir.absolutePath}",
            "LANG=C.UTF-8"
        )
        val cwd = apApp.filesDir.absolutePath

        val (cmd, args) = when (mode) {
            ShellMode.NORMAL -> "/system/bin/sh" to arrayOf("sh", "-i")
            ShellMode.ROOT -> {
                val superCmd = APApplication.SUPERCMD
                val superKey = APApplication.superKey
                if (!superCmd.isNullOrEmpty() && !superKey.isNullOrEmpty()) {
                    superCmd to arrayOf(
                        superCmd,
                        superKey,
                        "-Z",
                        APApplication.MAGISK_SCONTEXT,
                        "/system/bin/sh",
                        "-i"
                    )
                } else {
                    "/system/bin/sh" to arrayOf("sh", "-c", "su -i || su || exec /system/bin/sh -i")
                }
            }
        }

        val created = NativePtyBridge.createSubprocess(cmd, args, envVars, cwd, rows, cols)
        if (created == null || created.size < 2 || created[0] < 0) {
            appendText("[error] Failed to open PTY subprocess for ${mode.label}\n")
            onSessionExit(-1)
            return
        }

        ptyFd = created[0]
        childPid = created[1]
        inputStream = NativePtyBridge.createInputStream(ptyFd)
        outputStream = NativePtyBridge.createOutputStream(ptyFd)
        running.set(true)

        appendText("=== ${mode.label} started (pid=$childPid) ===\n")

        readerThread = Thread({
            val buf = ByteArray(4096)
            try {
                while (running.get()) {
                    val read = inputStream?.read(buf) ?: -1
                    if (read <= 0) break
                    val chunk = String(buf, 0, read, Charsets.UTF_8)
                    val cleaned = sanitizeAnsi(chunk)
                    appendText(cleaned)
                }
            } catch (e: Exception) {
                if (running.get()) {
                    Log.w(TAG, "PTY read stopped", e)
                }
            }
        }, "pty-reader").apply {
            isDaemon = true
            start()
        }

        waiterThread = Thread({
            val code = NativePtyBridge.waitFor(childPid)
            running.set(false)
            closeStreamsAndFd()
            mainHandler.post {
                appendText("\n[process exited with code $code]\n")
                onSessionExit(code)
            }
        }, "pty-waiter").apply {
            isDaemon = true
            start()
        }
    }

    fun resize(rows: Int, cols: Int) {
        if (ptyFd >= 0 && running.get()) {
            NativePtyBridge.setPtyWindowSize(ptyFd, rows, cols)
        }
    }

    fun writeRaw(data: String) {
        if (!running.get()) return
        try {
            outputStream?.write(data.toByteArray(Charsets.UTF_8))
            outputStream?.flush()
        } catch (e: Exception) {
            Log.e(TAG, "Failed writing to PTY", e)
        }
    }

    fun sendControlKey(charKey: Char) {
        val code = charKey.uppercaseChar().code - 64
        if (code in 1..31) {
            writeRaw(code.toChar().toString())
        }
    }

    fun sendArrow(direction: String) {
        val seq = when (direction) {
            "UP" -> "\u001B[A"
            "DOWN" -> "\u001B[B"
            "RIGHT" -> "\u001B[C"
            "LEFT" -> "\u001B[D"
            "HOME" -> "\u001B[H"
            "END" -> "\u001B[F"
            "PGUP" -> "\u001B[5~"
            "PGDN" -> "\u001B[6~"
            else -> ""
        }
        if (seq.isNotEmpty()) writeRaw(seq)
    }

    fun clearOutput() {
        synchronized(lock) {
            buffer.clear()
        }
        notifyOutput()
    }

    fun stop() {
        running.set(false)
        try {
            readerThread?.interrupt()
        } catch (_: Exception) {}
        if (childPid > 0) {
            NativePtyBridge.hangupProcessGroup(childPid)
            childPid = -1
        }
        closeStreamsAndFd()
    }

    private fun closeStreamsAndFd() {
        try { inputStream?.close() } catch (_: Exception) {}
        try { outputStream?.close() } catch (_: Exception) {}
        inputStream = null
        outputStream = null
        if (ptyFd >= 0) {
            NativePtyBridge.closeFd(ptyFd)
            ptyFd = -1
        }
    }

    private fun sanitizeAnsi(raw: String): String {
        val withoutOsc = ANSI_OSC_REGEX.replace(raw, "")
        val withoutCsi = ANSI_CSI_REGEX.replace(withoutOsc, "")
        return withoutCsi.replace("\r\n", "\n").replace("\r", "\n")
    }

    private fun appendText(text: String) {
        synchronized(lock) {
            buffer.append(text)
            if (buffer.length > 200_000) {
                buffer.delete(0, buffer.length - 150_000)
            }
        }
        notifyOutput()
    }

    private fun notifyOutput() {
        val snapshot = synchronized(lock) { buffer.toString() }
        mainHandler.post {
            onOutputUpdate(snapshot)
        }
    }
}
