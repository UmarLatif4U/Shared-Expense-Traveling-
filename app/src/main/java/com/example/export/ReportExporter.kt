package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.domain.CategorySummary
import com.example.domain.DailyExpenseSummary
import com.example.domain.ExpenseCategory
import com.example.domain.LedgerEntry
import com.example.domain.MemberReport
import com.example.domain.MoneyUtils
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletSummary
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US)
    private val fileTimestampFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    private fun exportsDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun xmlEscape(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    fun buildWhatsAppSummary(
        group: TripGroup,
        summary: WalletSummary,
        memberReports: List<MemberReport>,
        categorySummaries: List<CategorySummary>
    ): String = buildString {
        val cur = group.baseCurrency
        appendLine("*${group.name} — Friends Wallet Summary*")
        appendLine("Base Currency: $cur | Active Members: ${summary.activeMemberCount}")
        appendLine()
        appendLine("Wallet Balance: ${MoneyUtils.formatCents(summary.walletBalanceCents, cur)}")
        appendLine("Total Collected: ${MoneyUtils.formatCents(summary.totalContributionsCents, cur)}")
        appendLine("Total Spent: ${MoneyUtils.formatCents(summary.totalExpensesCents, cur)}")
        if (summary.pendingExpensesCents > 0L) {
            appendLine("Pending Approval: ${MoneyUtils.formatCents(summary.pendingExpensesCents, cur)}")
        }
        appendLine()
        if (memberReports.isNotEmpty()) {
            appendLine("*Member Summary (Contributions / Allocated):*")
            memberReports.forEach { report ->
                val contributed = MoneyUtils.formatCents(report.totalContributedCents, cur)
                val allocated = MoneyUtils.formatCents(report.totalAllocatedExpensesCents, cur)
                appendLine("• ${report.member.name}: Contributed $contributed | Allocated $allocated")
            }
            appendLine()
        }
        if (categorySummaries.isNotEmpty()) {
            appendLine("*Category Breakdown:*")
            categorySummaries.forEach { cat ->
                val amount = MoneyUtils.formatCents(cat.totalCents, cur)
                appendLine("• ${cat.category.label}: $amount (${cat.sharePercent.toPlainString()}%)")
            }
        }
    }

    fun exportCsv(
        context: Context,
        group: TripGroup,
        summary: WalletSummary,
        ledger: List<LedgerEntry>,
        memberReports: List<MemberReport>,
        categorySummaries: List<CategorySummary>,
        dailySummaries: List<DailyExpenseSummary>
    ): File {
        val stamp = fileTimestampFormat.format(Date())
        val file = File(exportsDir(context), "FriendsWallet_${stamp}.csv")
        val cur = group.baseCurrency

        file.bufferedWriter().use { out ->
            out.appendLine("FRIENDS WALLET FINANCIAL REPORT")
            out.appendLine("Trip,${csvEscape(group.name)}")
            out.appendLine("Currency,${csvEscape(cur)}")
            out.appendLine("Wallet Balance,${csvEscape(MoneyUtils.formatCents(summary.walletBalanceCents, cur))}")
            out.appendLine("Total Contributions,${csvEscape(MoneyUtils.formatCents(summary.totalContributionsCents, cur))}")
            out.appendLine("Total Expenses,${csvEscape(MoneyUtils.formatCents(summary.totalExpensesCents, cur))}")
            out.appendLine("Active Members,${summary.activeMemberCount}")
            out.appendLine()

            out.appendLine("CHRONOLOGICAL TRANSACTION LEDGER")
            out.appendLine("Date,Transaction ID,Description,Type,Category,Member,Status,Money In,Money Out,Running Balance")
            for (entry in ledger) {
                val tx = entry.transaction
                val dt = dateFormat.format(Date(tx.transactionTimeMillis))
                out.appendLine(
                    listOf(
                        csvEscape(dt),
                        csvEscape(tx.id),
                        csvEscape(tx.title),
                        csvEscape(TransactionType.fromRaw(tx.type).label),
                        csvEscape(ExpenseCategory.fromRaw(tx.category).label),
                        csvEscape(tx.memberName),
                        csvEscape(TransactionStatus.fromRaw(tx.status).label),
                        csvEscape(if (entry.moneyInCents > 0) MoneyUtils.centsToDecimalString(entry.moneyInCents) else "0.00"),
                        csvEscape(if (entry.moneyOutCents > 0) MoneyUtils.centsToDecimalString(entry.moneyOutCents) else "0.00"),
                        csvEscape(MoneyUtils.centsToDecimalString(entry.runningBalanceCents))
                    ).joinToString(",")
                )
            }
            out.appendLine()

            out.appendLine("MEMBER-WISE REPORT")
            out.appendLine("Member,Role,Active,Total Contributed,Contributions Count,Allocated Expenses,Expenses Participated")
            for (rep in memberReports) {
                out.appendLine(
                    listOf(
                        csvEscape(rep.member.name),
                        csvEscape(rep.member.role),
                        csvEscape(rep.member.active.toString()),
                        csvEscape(MoneyUtils.centsToDecimalString(rep.totalContributedCents)),
                        rep.contributionCount.toString(),
                        csvEscape(MoneyUtils.centsToDecimalString(rep.totalAllocatedExpensesCents)),
                        rep.expenseParticipationCount.toString()
                    ).joinToString(",")
                )
            }
            out.appendLine()

            out.appendLine("CATEGORY-WISE EXPENSES")
            out.appendLine("Category,Total Amount,Count,Share Percent")
            for (cat in categorySummaries) {
                out.appendLine(
                    listOf(
                        csvEscape(cat.category.label),
                        csvEscape(MoneyUtils.centsToDecimalString(cat.totalCents)),
                        cat.transactionCount.toString(),
                        csvEscape("${cat.sharePercent.toPlainString()}%")
                    ).joinToString(",")
                )
            }
            out.appendLine()

            out.appendLine("DAILY EXPENSES")
            out.appendLine("Date,Total Amount,Transactions")
            for (day in dailySummaries) {
                out.appendLine(
                    listOf(
                        csvEscape(day.dateKey),
                        csvEscape(MoneyUtils.centsToDecimalString(day.totalCents)),
                        day.transactionCount.toString()
                    ).joinToString(",")
                )
            }
        }
        return file
    }

    /**
     * Generates an Excel-compatible SpreadsheetML (.xls) workbook with dedicated tabs for
     * Summary, Ledger, Members, Categories, and Daily Expenses.
     */
    fun exportExcel(
        context: Context,
        group: TripGroup,
        summary: WalletSummary,
        ledger: List<LedgerEntry>,
        memberReports: List<MemberReport>,
        categorySummaries: List<CategorySummary>,
        dailySummaries: List<DailyExpenseSummary>
    ): File {
        val stamp = fileTimestampFormat.format(Date())
        val file = File(exportsDir(context), "FriendsWallet_${stamp}.xls")
        val cur = group.baseCurrency

        fun cell(value: String, type: String = "String"): String =
            "<Cell><Data ss:Type=\"$type\">${xmlEscape(value)}</Data></Cell>"

        fun row(vararg cells: String): String =
            "<Row>${cells.joinToString("")}</Row>"

        val xml = buildString {
            appendLine("<?xml version=\"1.0\"?>")
            appendLine("<?mso-application progid=\"Excel.Sheet\"?>")
            appendLine("<Workbook xmlns=\"urn:schemas-microsoft-com:office:spreadsheet\"")
            appendLine(" xmlns:ss=\"urn:schemas-microsoft-com:office:spreadsheet\">")

            // Worksheet 1: Summary
            appendLine("<Worksheet ss:Name=\"Summary\"><Table>")
            appendLine(row(cell("Metric"), cell("Value")))
            appendLine(row(cell("Trip Name"), cell(group.name)))
            appendLine(row(cell("Base Currency"), cell(cur)))
            appendLine(row(cell("Wallet Balance"), cell(MoneyUtils.formatCents(summary.walletBalanceCents, cur))))
            appendLine(row(cell("Total Contributions"), cell(MoneyUtils.formatCents(summary.totalContributionsCents, cur))))
            appendLine(row(cell("Total Expenses"), cell(MoneyUtils.formatCents(summary.totalExpensesCents, cur))))
            appendLine(row(cell("Active Members"), cell(summary.activeMemberCount.toString(), "Number")))
            appendLine("</Table></Worksheet>")

            // Worksheet 2: Ledger
            appendLine("<Worksheet ss:Name=\"Transaction Ledger\"><Table>")
            appendLine(row(cell("Date"), cell("Tx ID"), cell("Description"), cell("Type"), cell("Category"), cell("Member"), cell("Money In"), cell("Money Out"), cell("Running Balance")))
            for (entry in ledger) {
                val tx = entry.transaction
                appendLine(
                    row(
                        cell(dateFormat.format(Date(tx.transactionTimeMillis))),
                        cell(tx.id),
                        cell(tx.title),
                        cell(TransactionType.fromRaw(tx.type).label),
                        cell(ExpenseCategory.fromRaw(tx.category).label),
                        cell(tx.memberName),
                        cell(MoneyUtils.centsToDecimalString(entry.moneyInCents), "Number"),
                        cell(MoneyUtils.centsToDecimalString(entry.moneyOutCents), "Number"),
                        cell(MoneyUtils.centsToDecimalString(entry.runningBalanceCents), "Number")
                    )
                )
            }
            appendLine("</Table></Worksheet>")

            // Worksheet 3: Members
            appendLine("<Worksheet ss:Name=\"Members\"><Table>")
            appendLine(row(cell("Name"), cell("Role"), cell("Active"), cell("Contributed"), cell("Contributions Count"), cell("Allocated Expenses"), cell("Expenses Count")))
            for (rep in memberReports) {
                appendLine(
                    row(
                        cell(rep.member.name),
                        cell(rep.member.role),
                        cell(rep.member.active.toString()),
                        cell(MoneyUtils.centsToDecimalString(rep.totalContributedCents), "Number"),
                        cell(rep.contributionCount.toString(), "Number"),
                        cell(MoneyUtils.centsToDecimalString(rep.totalAllocatedExpensesCents), "Number"),
                        cell(rep.expenseParticipationCount.toString(), "Number")
                    )
                )
            }
            appendLine("</Table></Worksheet>")

            // Worksheet 4: Categories & Daily
            appendLine("<Worksheet ss:Name=\"Categories &amp; Daily\"><Table>")
            appendLine(row(cell("Category"), cell("Total"), cell("Count"), cell("Share %")))
            for (cat in categorySummaries) {
                appendLine(
                    row(
                        cell(cat.category.label),
                        cell(MoneyUtils.centsToDecimalString(cat.totalCents), "Number"),
                        cell(cat.transactionCount.toString(), "Number"),
                        cell(cat.sharePercent.toPlainString(), "Number")
                    )
                )
            }
            appendLine(row(cell("")))
            appendLine(row(cell("Date"), cell("Total Spent"), cell("Expense Count")))
            for (day in dailySummaries) {
                appendLine(
                    row(
                        cell(day.dateKey),
                        cell(MoneyUtils.centsToDecimalString(day.totalCents), "Number"),
                        cell(day.transactionCount.toString(), "Number")
                    )
                )
            }
            appendLine("</Table></Worksheet>")
            appendLine("</Workbook>")
        }

        file.writeText(xml, Charsets.UTF_8)
        return file
    }

    fun exportPdf(
        context: Context,
        group: TripGroup,
        summary: WalletSummary,
        ledger: List<LedgerEntry>,
        memberReports: List<MemberReport>,
        categorySummaries: List<CategorySummary>
    ): File {
        val stamp = fileTimestampFormat.format(Date())
        val file = File(exportsDir(context), "FriendsWallet_${stamp}.pdf")
        val cur = group.baseCurrency

        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0B5D4B")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint().apply {
            color = Color.parseColor("#111D19")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#222222")
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val mutedPaint = Paint().apply {
            color = Color.parseColor("#555555")
            textSize = 9.5f
        }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 46f

        fun newPageIfNeeded(requiredHeight: Float = 24f) {
            if (y + requiredHeight > pageHeight - margin) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 46f
            }
        }

        canvas.drawText("${group.name} — Wallet Statement", margin, y, titlePaint)
        y += 18f
        canvas.drawText("Generated: ${dateFormat.format(Date())} | Base Currency: $cur | Members: ${summary.activeMemberCount}", margin, y, mutedPaint)
        y += 24f

        canvas.drawText("OVERALL FINANCIAL SUMMARY", margin, y, sectionPaint)
        y += 16f
        canvas.drawText("Wallet Balance:      ${MoneyUtils.formatCents(summary.walletBalanceCents, cur)}", margin, y, bodyPaint)
        y += 14f
        canvas.drawText("Total Contributions: ${MoneyUtils.formatCents(summary.totalContributionsCents, cur)}", margin, y, bodyPaint)
        y += 14f
        canvas.drawText("Total Expenses:      ${MoneyUtils.formatCents(summary.totalExpensesCents, cur)}", margin, y, bodyPaint)
        y += 22f

        newPageIfNeeded(40f)
        canvas.drawText("MEMBER-WISE SUMMARY", margin, y, sectionPaint)
        y += 15f
        for (rep in memberReports) {
            newPageIfNeeded()
            val cStr = MoneyUtils.formatCents(rep.totalContributedCents, cur)
            val aStr = MoneyUtils.formatCents(rep.totalAllocatedExpensesCents, cur)
            canvas.drawText("${rep.member.name.take(20).padEnd(20)} | In: ${cStr.padStart(12)} | Alloc: ${aStr.padStart(12)}", margin, y, bodyPaint)
            y += 13f
        }
        y += 16f

        if (categorySummaries.isNotEmpty()) {
            newPageIfNeeded(40f)
            canvas.drawText("CATEGORY BREAKDOWN", margin, y, sectionPaint)
            y += 15f
            for (cat in categorySummaries) {
                newPageIfNeeded()
                val cStr = MoneyUtils.formatCents(cat.totalCents, cur)
                canvas.drawText("${cat.category.label.padEnd(18)} | ${cStr.padStart(12)} (${cat.sharePercent.toPlainString()}%)", margin, y, bodyPaint)
                y += 13f
            }
            y += 16f
        }

        newPageIfNeeded(40f)
        canvas.drawText("CHRONOLOGICAL TRANSACTION LEDGER", margin, y, sectionPaint)
        y += 15f
        canvas.drawText("Title                  In           Out          Balance", margin, y, bodyPaint)
        y += 13f
        for (entry in ledger) {
            newPageIfNeeded()
            val tx = entry.transaction
            val label = tx.title.take(20).padEnd(20)
            val inStr = MoneyUtils.centsToDecimalString(entry.moneyInCents).padStart(11)
            val outStr = MoneyUtils.centsToDecimalString(entry.moneyOutCents).padStart(11)
            val balStr = MoneyUtils.centsToDecimalString(entry.runningBalanceCents).padStart(12)
            canvas.drawText("$label $inStr $outStr $balStr", margin, y, bodyPaint)
            y += 13f
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun shareText(context: Context, text: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
