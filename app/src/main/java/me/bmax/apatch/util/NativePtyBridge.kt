package me.bmax.apatch.util

import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.reflect.Constructor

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
        val ctor: Constructor<FileDescriptor> = FileDescriptor::class.java.getDeclaredConstructor(Int::class.javaPrimitiveType)
        ctor.isAccessible = true
        return ctor.newInstance(fdInt)
    }

    fun createInputStream(fdInt: Int): FileInputStream = FileInputStream(wrapFileDescriptor(fdInt))
    fun createOutputStream(fdInt: Int): FileOutputStream = FileOutputStream(wrapFileDescriptor(fdInt))
}
