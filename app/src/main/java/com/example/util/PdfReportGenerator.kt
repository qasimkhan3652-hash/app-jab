package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.model.PayslipRecord
import com.example.data.model.ShiftRecord
import com.example.data.remote.UaeTimeUtils
import java.io.File
import java.io.FileOutputStream

object PdfReportGenerator {

    fun generatePayslipPdf(context: Context, payslip: PayslipRecord): File {
        val dir = File(context.filesDir, "payslips").apply { mkdirs() }
        val safeCode = payslip.employeeCode.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val safePeriod = payslip.periodKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val file = File(dir, "JAB_Payslip_${safeCode}_$safePeriod.pdf")

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 72dpi
        val page = doc.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val tealColor = Color.rgb(0, 107, 94)
        val darkInk = Color.rgb(18, 28, 26)
        val mutedInk = Color.rgb(85, 98, 95)
        val lightSurface = Color.rgb(242, 248, 247)
        val goldAccent = Color.rgb(181, 110, 0)
        val borderColor = Color.rgb(210, 224, 221)

        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, 595f, 842f, bgPaint)

        // Header banner
        val headerPaint = Paint().apply { color = tealColor }
        canvas.drawRect(0f, 0f, 595f, 128f, headerPaint)

        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = Color.rgb(207, 245, 238)
            textSize = 11f
            isAntiAlias = true
        }
        val badgePaint = Paint().apply { color = Color.rgb(245, 166, 35) }
        canvas.drawText("JAB CLEANING SERVICE LLC", 40f, 48f, titlePaint)
        canvas.drawText("United Arab Emirates  |  Workforce & Payroll Statement", 40f, 70f, subtitlePaint)
        canvas.drawText("OFFICIAL MONTHLY SALARY SLIP  (CURRENCY: AED)", 40f, 94f, subtitlePaint)

        canvas.drawRoundRect(420f, 36f, 555f, 68f, 8f, 8f, badgePaint)
        val badgeTextPaint = Paint().apply {
            color = Color.rgb(40, 24, 0)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        canvas.drawText(payslip.paymentStatus.replace("_", " "), 487.5f, 56f, badgeTextPaint)

        // Employee info box
        val cardPaint = Paint().apply { color = lightSurface }
        val strokePaint = Paint().apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(40f, 152f, 555f, 268f, 10f, 10f, cardPaint)
        canvas.drawRoundRect(40f, 152f, 555f, 268f, 10f, 10f, strokePaint)

        val labelPaint = Paint().apply {
            color = mutedInk
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val valuePaint = Paint().apply {
            color = darkInk
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = darkInk
            textSize = 11.5f
            isAntiAlias = true
        }

        canvas.drawText("EMPLOYEE NAME", 58f, 178f, labelPaint)
        canvas.drawText(payslip.employeeName, 58f, 196f, valuePaint)
        canvas.drawText("EMPLOYEE ID", 320f, 178f, labelPaint)
        canvas.drawText(payslip.employeeCode, 320f, 196f, valuePaint)

        canvas.drawText("DESIGNATION", 58f, 226f, labelPaint)
        canvas.drawText(payslip.designation, 58f, 244f, bodyPaint)
        canvas.drawText("PAY PERIOD", 320f, 226f, labelPaint)
        canvas.drawText(payslip.periodLabel, 320f, 244f, bodyPaint)

        // Breakdown table
        var y = 304f
        canvas.drawText("EARNINGS & DEDUCTIONS BREAKDOWN", 40f, y, labelPaint)
        y += 14f

        val tblHeaderPaint = Paint().apply { color = Color.rgb(26, 54, 93) }
        canvas.drawRoundRect(40f, y, 555f, y + 32f, 6f, 6f, tblHeaderPaint)
        val tblHeaderText = Paint().apply {
            color = Color.WHITE
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText("Description", 56f, y + 20f, tblHeaderText)
        canvas.drawText("Details", 300f, y + 20f, tblHeaderText)
        tblHeaderText.textAlign = Paint.Align.RIGHT
        canvas.drawText("Amount (AED)", 538f, y + 20f, tblHeaderText)
        y += 42f

        val rightBodyPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }
        fun drawRow(desc: String, detail: String, amount: String, highlightColor: Int = darkInk) {
            val amtPaint = Paint(rightBodyPaint).apply { color = highlightColor }
            canvas.drawText(desc, 56f, y + 14f, bodyPaint)
            canvas.drawText(detail, 300f, y + 14f, Paint(labelPaint).apply { textSize = 10.5f })
            canvas.drawText(amount, 538f, y + 14f, amtPaint)
            canvas.drawLine(40f, y + 24f, 555f, y + 24f, strokePaint)
            y += 34f
        }

        drawRow(
            "Fixed Monthly Basic Salary",
            "${payslip.workingDays} working days",
            UaeTimeUtils.formatAed(payslip.basicSalaryAed)
        )
        drawRow(
            "Approved Overtime Pay",
            "${String.format("%.1f", payslip.approvedOvertimeHours)} hrs @ AED ${String.format("%.0f", payslip.overtimeRateAed)}/hr",
            UaeTimeUtils.formatAed(payslip.overtimeAmountAed),
            tealColor
        )
        drawRow(
            "Approved Bonuses & Incentives",
            payslip.overtimeRuleName,
            UaeTimeUtils.formatAed(payslip.bonusAed),
            goldAccent
        )
        drawRow(
            "Deductions / Adjustments",
            "Authorized payroll deductions",
            "- ${UaeTimeUtils.formatAed(payslip.deductionsAed)}",
            Color.rgb(197, 34, 31)
        )

        // Total Payable Box
        y += 14f
        val totalBg = Paint().apply { color = Color.rgb(207, 245, 238) }
        canvas.drawRoundRect(40f, y, 555f, y + 58f, 10f, 10f, totalBg)
        val totalLabelPaint = Paint().apply {
            color = tealColor
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val totalAmtPaint = Paint().apply {
            color = Color.rgb(0, 55, 48)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
            isAntiAlias = true
        }
        canvas.drawText("TOTAL NET PAYABLE SALARY", 58f, y + 35f, totalLabelPaint)
        canvas.drawText(UaeTimeUtils.formatAed(payslip.totalPayableAed), 538f, y + 36f, totalAmtPaint)

        // Footer & Lock status
        y += 90f
        canvas.drawText("Payroll Lock Status: ${if (payslip.locked) "LOCKED & FINALIZED" else "OPEN FOR REVIEW"}", 40f, y, bodyPaint)
        canvas.drawText("Overtime Policy: ${payslip.overtimeRuleName}", 40f, y + 20f, bodyPaint)
        canvas.drawText("Generated via JAB Staff Operations Platform (UAE) — ${UaeTimeUtils.todayIso()}", 40f, y + 50f, labelPaint)
        canvas.drawLine(40f, 750f, 220f, 750f, strokePaint)
        canvas.drawText("Authorized HR / Accounts Signatory", 40f, 766f, labelPaint)

        doc.finishPage(page)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun generateAttendanceReportPdf(context: Context, shifts: List<ShiftRecord>, periodTitle: String): File {
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, "JAB_Attendance_Report_${System.currentTimeMillis()}.pdf")
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val teal = Color.rgb(0, 107, 94)
        val darkInk = Color.rgb(18, 28, 26)
        canvas.drawRect(0f, 0f, 595f, 842f, Paint().apply { color = Color.WHITE })
        canvas.drawRect(0f, 0f, 595f, 92f, Paint().apply { color = teal })

        val hPaint = Paint().apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        canvas.drawText("JAB CLEANING SERVICE LLC — ATTENDANCE REPORT", 36f, 44f, hPaint)
        canvas.drawText(periodTitle, 36f, 68f, Paint().apply { color = Color.rgb(207, 245, 238); textSize = 11f; isAntiAlias = true })

        var y = 124f
        val rowPaint = Paint().apply { color = darkInk; textSize = 10f; isAntiAlias = true }
        val boldPaint = Paint(rowPaint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

        canvas.drawText("Date", 36f, y, boldPaint)
        canvas.drawText("Employee", 108f, y, boldPaint)
        canvas.drawText("Client / Property", 230f, y, boldPaint)
        canvas.drawText("Hours", 420f, y, boldPaint)
        canvas.drawText("OT", 475f, y, boldPaint)
        canvas.drawText("Status", 520f, y, boldPaint)
        y += 18f

        shifts.take(28).forEach { s ->
            canvas.drawText(s.dutyDate, 36f, y, rowPaint)
            canvas.drawText("${s.employeeCode} ${s.employeeName.take(12)}", 108f, y, rowPaint)
            canvas.drawText("${s.clientName.take(18)} (${s.unitNumber})", 230f, y, rowPaint)
            canvas.drawText(UaeTimeUtils.formatDurationMinutes(s.totalMinutes), 420f, y, rowPaint)
            canvas.drawText("${s.overtimeMinutes}m", 475f, y, rowPaint)
            canvas.drawText(s.status.take(9), 520f, y, rowPaint)
            y += 22f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun generateAttendanceCsv(context: Context, shifts: List<ShiftRecord>): File {
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, "JAB_Attendance_Export_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.appendLine("TransactionID,EmployeeCode,EmployeeName,Date,Client,Property,Unit,StartTime,EndTime,TotalMinutes,OvertimeMinutes,OvertimeApproved,Status,StartLat,StartLng,CreatedOnline")
        shifts.forEach { s ->
            val start = UaeTimeUtils.formatTimeOnly(s.startTimeMillis)
            val end = s.endTimeMillis?.let { UaeTimeUtils.formatTimeOnly(it) } ?: ""
            sb.appendLine(
                listOf(
                    s.transactionId,
                    s.employeeCode,
                    "\"${s.employeeName.replace("\"", "\"\"")}\"",
                    s.dutyDate,
                    "\"${s.clientName.replace("\"", "\"\"")}\"",
                    "\"${s.propertyLocation.replace("\"", "\"\"")}\"",
                    "\"${s.unitNumber.replace("\"", "\"\"")}\"",
                    start,
                    end,
                    s.totalMinutes,
                    s.overtimeMinutes,
                    s.overtimeApproved,
                    s.status,
                    s.startLat,
                    s.startLng,
                    s.createdOnline
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString())
        return file
    }

    fun openOrShareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(viewIntent))
        }
        context.startActivity(chooser)
    }
}
