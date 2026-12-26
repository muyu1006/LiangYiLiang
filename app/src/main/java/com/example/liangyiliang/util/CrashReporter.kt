package com.example.liangyiliang.util

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 轻量崩溃记录：把最近一次未捕获异常写入应用私有文件，
 * 下次启动时由首页弹窗展示并可复制，方便在没有连接 adb 时定位真机闪退。
 */
object CrashReporter {

    private const val FILE_NAME = "last_crash.log"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val stack = StringWriter()
                PrintWriter(stack).use { error.printStackTrace(it) }

                @Suppress("DEPRECATION")
                val version = runCatching {
                    val info = appContext.packageManager
                        .getPackageInfo(appContext.packageName, 0)
                    "${info.versionName} (${info.versionCode})"
                }.getOrDefault("unknown")

                val report = buildString {
                    append("版本: ").append(version).append('\n')
                    append("机型: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                    append("系统: Android ").append(Build.VERSION.RELEASE)
                    append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                    append("线程: ").append(thread.name).append('\n')
                    append('\n').append(stack.toString())
                }

                File(appContext.filesDir, FILE_NAME).writeText(report)
            }
            defaultHandler?.uncaughtException(thread, error)
        }
    }

    fun lastCrash(context: Context): String? = runCatching {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (file.exists() && file.length() > 0L) file.readText() else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching {
            File(context.applicationContext.filesDir, FILE_NAME).delete()
        }
    }
}
