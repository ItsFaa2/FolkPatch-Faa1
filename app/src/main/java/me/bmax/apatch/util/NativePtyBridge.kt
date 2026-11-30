package me.bmax.apatch.util

import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream

object NativePtyBridge {
    init {
        System.loadLibrary("apjni")
    }

    external fun createSubprocess(
        cmd: String,
        args: Array<String>,
        envVars: Array<String>,
        cwd: String?,
        rows: Int,
        cols: Int
    ): IntArray?

    external fun setPtyWindowSize(fd: Int, rows: Int, cols: Int)
    external fun waitFor(pid: Int): Int
    external fun hangupProcessGroup(pid: Int)
    external fun closeFd(fd: Int)

    fun wrapFileDescriptor(fdInt: Int): FileDescriptor {
        val fd = FileDescriptor()
        try {
            val setIntMethod = FileDescriptor::class.java.getDeclaredMethod("setInt$", Int::class.javaPrimitiveType)
            setIntMethod.isAccessible = true
            setIntMethod.invoke(fd, fdInt)
            return fd
        } catch (_: NoSuchMethodException) {
            val field = FileDescriptor::class.java.getDeclaredField("descriptor")
            field.isAccessible = true
            field.setInt(fd, fdInt)
            return fd
        }
    }

    fun createInputStream(fdInt: Int): FileInputStream = FileInputStream(wrapFileDescriptor(fdInt))
    fun createOutputStream(fdInt: Int): FileOutputStream = FileOutputStream(wrapFileDescriptor(fdInt))
}
