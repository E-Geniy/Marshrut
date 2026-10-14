package com.example.locojournal.utils

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.locojournal.data.model.WorkEntry
import java.io.File

private const val OBSIDIAN_PATH = "Obsid/ObsidSky-Mobile/01 - Работа/Логи перемещений"

object MarkdownExporter {

    fun export(context: Context, date: String, entries: List<WorkEntry>): String? {
        val content  = buildMarkdown(date, entries)
        val fileName = toIsoDate(date) + ".md"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                saveViaMediaStore(context, fileName, content)
            else
                saveToLegacyStorage(fileName, content)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /** "02.06.2026" → "2026-06-02" */
    private fun toIsoDate(date: String): String {
        val p = date.split(".")
        return "${p[2]}-${p[1]}-${p[0]}"
    }

    private fun buildMarkdown(date: String, entries: List<WorkEntry>): String {
        val totalOff  = entries.sumOf { it.idleTimesOff.sumHours() }
        val totalOn   = entries.sumOf { it.idleTimesOn.sumHours() }
        val totalIdle = totalOff + totalOn
        val cleanWork = 12.0 - totalIdle

        val sb = StringBuilder()

        // YAML frontmatter — поля читаются Dataview в Obsidian
        sb.appendLine("---")
        sb.appendLine("date: ${toIsoDate(date)}")
        sb.appendLine("log_total_time: 12.0")
        sb.appendLine("log_idle_total: ${TimeUtils.formatHours(totalIdle)}")
        sb.appendLine("log_dvs_off: ${TimeUtils.formatHours(totalOff)}")
        sb.appendLine("log_dvs_on: ${TimeUtils.formatHours(totalOn)}")
        sb.appendLine("log_clean_work: ${TimeUtils.formatHours(cleanWork)}")
        sb.appendLine("---")
        sb.appendLine()

        sb.appendLine("# Дата смены: $date")
        sb.appendLine()
        sb.appendLine("| Место работы | Начало | Конец | Заглушён ДВС (ч) | Работает ДВС (ч) |")
        sb.appendLine("| --- | --- | --- | --- | --- |")

        entries.forEach { e ->
            val prefix = if (e.isSubPark) "↳ " else ""
            val start  = TimeUtils.formatTime(e.startTime)
            val end    = TimeUtils.formatTime(e.endTime)
            val off    = e.idleTimesOff.toDisplayText()
            val on     = e.idleTimesOn.toDisplayText()
            sb.appendLine("| $prefix${e.location} | $start | $end | $off | $on |")
        }

        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("Итоги смены:")
        sb.appendLine("| Общее время | Стоянки всего | Заглушен ДВС | Работает ДВС | Чистая работа |")
        sb.appendLine("| :--- | :--- | :--- | :--- | :--- |")
        sb.appendLine("| 12.0 | **${TimeUtils.formatHours(totalIdle)}** | **${TimeUtils.formatHours(totalOff)}** | **${TimeUtils.formatHours(totalOn)}** | **${TimeUtils.formatHours(cleanWork)}** |")
        sb.appendLine("---")

        return sb.toString()
    }

    private fun saveViaMediaStore(context: Context, fileName: String, content: String): String {
        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, fileName)
            put(MediaStore.Files.FileColumns.MIME_TYPE, "text/markdown")
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, OBSIDIAN_PATH)
        }
        val uri = context.contentResolver.insert(
            MediaStore.Files.getContentUri("external"), values
        ) ?: throw IllegalStateException("MediaStore insert failed")
        context.contentResolver.openOutputStream(uri)?.use { os ->
            os.write(content.toByteArray(Charsets.UTF_8))
        }
        return uri.toString()
    }

    private fun saveToLegacyStorage(fileName: String, content: String): String {
        val dir = File(Environment.getExternalStorageDirectory(), OBSIDIAN_PATH)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, fileName)
        file.writeText(content, Charsets.UTF_8)
        return file.absolutePath
    }
}
