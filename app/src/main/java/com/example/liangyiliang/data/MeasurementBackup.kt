package com.example.liangyiliang.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.InputStream
import java.io.OutputStream

/** 只接受测量库格式。保留未知工具、备注和未经解析的旧 extra。 */
object MeasurementBackup {
    private const val FORMAT = "liangyiliang.measurements"
    private const val VERSION = 1
    const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAX_ROWS = 100_000

    fun write(output: OutputStream, rows: List<RecordEntity>) {
        JsonWriter(output.bufferedWriter()).use { json ->
            require(rows.size <= MAX_ROWS)
            json.beginObject().name("format").value(FORMAT).name("version").value(VERSION.toLong())
                .name("count").value(rows.size.toLong()).name("records").beginArray()
            for (row in rows) {
                validate(row)
                json.beginObject().name("id").value(row.id).name("type").value(row.type)
                    .name("value").value(row.value).name("unit").value(row.unit)
                    .name("extra").value(row.extra).name("note").value(row.note)
                    .name("createdAt").value(row.createdAt).name("favorite").value(row.favorite)
                    .endObject()
            }
            json.endArray().endObject()
        }
    }

    fun read(input: InputStream): List<RecordEntity> {
        val decoder = Charsets.UTF_8.newDecoder()
        return JsonReader(java.io.InputStreamReader(input, decoder).buffered()).use { json ->
            val rows = ArrayList<RecordEntity>()
            val ids = hashSetOf<Long>()
            var count = -1L
            val seen = hashSetOf<String>()
            json.beginObject()
            while (json.hasNext()) {
                val key = json.nextName()
                require(seen.add(key))
                when (key) {
                    "format" -> require(json.string() == FORMAT)
                    "version" -> require(json.integer() == VERSION.toLong())
                    "count" -> count = json.integer()
                    "records" -> {
                        json.beginArray()
                        while (json.hasNext()) {
                            require(rows.size < MAX_ROWS)
                            val row = json.record()
                            require(ids.add(row.id))
                            rows.add(row)
                        }
                        json.endArray()
                    }
                    else -> error("未知备份字段")
                }
            }
            json.endObject()
            require(json.peek() == JsonToken.END_DOCUMENT && seen.size == 4 && count == rows.size.toLong())
            rows
        }
    }

    private fun JsonReader.string(): String {
        require(peek() == JsonToken.STRING)
        return nextString()
    }

    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER)
        return nextString().toLong()
    }

    private fun JsonReader.record(): RecordEntity {
        var id = 0L
        var type = ""
        var value = Double.NaN
        var unit = ""
        var extra = ""
        var note = ""
        var created = 0L
        var favorite = false
        val seen = hashSetOf<String>()
        beginObject()
        while (hasNext()) {
            val key = nextName()
            require(seen.add(key))
            when (key) {
                "id" -> id = integer()
                "type" -> type = string()
                "value" -> {
                    require(peek() == JsonToken.NUMBER)
                    value = nextDouble()
                }
                "unit" -> unit = string()
                "extra" -> extra = string()
                "note" -> note = string()
                "createdAt" -> created = integer()
                "favorite" -> {
                    require(peek() == JsonToken.BOOLEAN)
                    favorite = nextBoolean()
                }
                else -> error("未知记录字段")
            }
        }
        endObject()
        require(seen.size == 8)
        return RecordEntity(id, type, value, unit, extra, note, created, favorite).also(::validate)
    }

    private fun validate(row: RecordEntity) {
        require(row.id in 1 until Long.MAX_VALUE && row.value.isFinite())
        require(row.createdAt in 0L..253402300799999L)
        require(row.type.length + row.extra.length + row.unit.length + row.note.length <= 256 * 1024)
    }
}
