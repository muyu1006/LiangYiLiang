package com.example.liangyiliang.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.liangyiliang.data.RecordEntity
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {
    fun export(context: Context, records: List<RecordEntity>): Result<String> =
        writeCsv(context, "liangyiliang_") {
            require(records.isNotEmpty())
            appendRows(it, records)
        }

    fun writeCsv(context: Context, prefix: String, rows: (Appendable) -> Unit): Result<String> = runCatching {
        val name = prefix + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.CHINA).format(Date()) + ".csv"
        fun write(output: OutputStream) = output.bufferedWriter().use {
            it.write("\uFEFF")
            rows(it)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建文件")
            try {
                write(resolver.openOutputStream(uri) ?: error("无法写入文件"))
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) > 0)
            } catch (failure: Exception) {
                resolver.delete(uri, null, null)
                throw failure
            }
            "Download/$name"
        } else {
            val file = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, name)
            try {
                write(file.outputStream())
            } catch (failure: Exception) {
                file.delete()
                throw failure
            }
            file.absolutePath
        }
    }

    internal fun encode(records: List<RecordEntity>) = buildString { appendRows(this, records) }

    private fun appendRows(out: Appendable, records: List<RecordEntity>) {
        out.append("id,type,value,unit,extra,note,created_at,time,favorite\r\n")
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
        records.forEach { record ->
            out.append(record.id.toString()).append(',')
                .append(escape(record.type)).append(',')
                .append(record.value.toString()).append(',')
                .append(escape(record.unit)).append(',')
                .append(escape(record.extra)).append(',')
                .append(escape(record.note)).append(',')
                .append(record.createdAt.toString()).append(',')
                .append(formatter.format(Date(record.createdAt))).append(',')
                .append(if (record.favorite) "1" else "0").append("\r\n")
        }
    }

    // 保护表格软件中的文本列，数值列（包括负数）仍为数字。JSON 备份保留原文。
    internal fun escape(raw: String): String {
        val value = if (raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$raw" else raw
        if (value.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
