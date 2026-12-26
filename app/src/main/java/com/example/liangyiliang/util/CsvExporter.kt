package com.example.liangyiliang.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.liangyiliang.data.RecordEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录导出：走 MediaStore 公共下载目录，不申请存储写权限。
 */
object CsvExporter {

    fun export(context: Context, records: List<RecordEntity>): Result<String> {
        if (records.isEmpty()) return Result.failure(IllegalStateException("empty"))
        val name = "liangyiliang_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date()) + ".csv"
        val bytes = encode(records).toByteArray(Charsets.UTF_8)

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri: Uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法创建文件")
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("无法写入文件")
                "Download/$name"
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val file = File(dir, name)
                file.writeBytes(bytes)
                file.absolutePath
            }
        }
    }

    internal fun encode(records: List<RecordEntity>): String {
        val builder = StringBuilder("id,type,value,unit,extra,note,created_at,time\n")
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
        records.forEach { record ->
            builder.append(record.id).append(',')
                .append(escape(record.type)).append(',')
                .append(record.value).append(',')
                .append(escape(record.unit)).append(',')
                .append(escape(record.extra)).append(',')
                .append(escape(record.note)).append(',')
                .append(record.createdAt).append(',')
                .append(escape(formatter.format(Date(record.createdAt))))
                .append('\n')
        }
        return builder.toString()
    }

    private fun escape(value: String): String {
        if (value.isEmpty()) return ""
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuote) "\"$escaped\"" else escaped
    }
}
