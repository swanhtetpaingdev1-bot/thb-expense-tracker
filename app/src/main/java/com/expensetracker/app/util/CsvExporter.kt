package com.expensetracker.app.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.expensetracker.app.data.ExpenseEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object CsvExporter {
    private const val UTF8_BOM = "\uFEFF"
    private const val CSV_HEADER = "id,date,time,category,amount_thb,currency,note"
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    fun defaultFileName(date: LocalDate = LocalDate.now()): String =
        "thb_expenses_${date.format(dateFormatter)}.csv"

    fun buildCsv(
        expenses: List<ExpenseEntity>,
        categoryNamesById: Map<Long, String>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val builder = StringBuilder()
        builder.append(CSV_HEADER).append('\n')
        for (expense in expenses) {
            val zoned = Instant.ofEpochMilli(expense.timestampMillis).atZone(zoneId)
            val date = zoned.toLocalDate().format(dateFormatter)
            val time = zoned.toLocalTime().format(timeFormatter)
            val amount = CurrencyFormatter.formatCsvAmount(expense.amountSatang)
            val categoryName = categoryNamesById[expense.categoryId] ?: "Other"
            builder
                .append(expense.id)
                .append(',')
                .append(escapeCsvField(date))
                .append(',')
                .append(escapeCsvField(time))
                .append(',')
                .append(escapeCsvField(categoryName))
                .append(',')
                .append(amount)
                .append(',')
                .append(CurrencyFormatter.CURRENCY_CODE)
                .append(',')
                .append(escapeCsvField(expense.note))
                .append('\n')
        }
        return builder.toString()
    }

    fun escapeCsvField(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    suspend fun writeCsvToUri(
        context: Context,
        uri: Uri,
        expenses: List<ExpenseEntity>,
        categoryNamesById: Map<Long, String>,
    ) {
        withContext(Dispatchers.IO) {
            val csvContent = UTF8_BOM + buildCsv(expenses, categoryNamesById)
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream for selected file")
            stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(csvContent)
            }
        }
    }

    suspend fun createShareIntent(
        context: Context,
        expenses: List<ExpenseEntity>,
        categoryNamesById: Map<Long, String>,
    ): Intent =
        withContext(Dispatchers.IO) {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, defaultFileName())
            val csvContent = UTF8_BOM + buildCsv(expenses, categoryNamesById)
            file.writeText(csvContent, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "THB Expenses Export")
                clipData = ClipData.newRawUri("THB Expenses CSV", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(sendIntent, "Share Expenses CSV").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
}
