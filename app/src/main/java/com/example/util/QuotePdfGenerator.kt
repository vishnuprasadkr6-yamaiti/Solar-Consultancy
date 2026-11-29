package com.example.util

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.CustomerEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.SettingsEntity
import java.io.File
import java.io.FileOutputStream

data class ExtraWorkItem(
    val description: String,
    val amount: Double
)

data class QuoteInputData(
    val systemPrice: Double,
    val ksebFeasibilityFee: Double,
    val ksebPlantRegistrationFee: Double,
    val ksebAgreementFee: Double,
    val ksebLtMeterFee: Double,
    val structureCost: Double,
    val additionalCableCost: Double,
    val extraWorks: List<ExtraWorkItem> = emptyList(),
    val consumerNumber: String = "",
    val deliveryPeriod: String,
    val installationPeriod: String,
    val netMeterPeriod: String,
    val notes: String = ""
) {
    val totalKsebFees: Double
        get() = ksebFeasibilityFee + ksebPlantRegistrationFee + ksebAgreementFee + ksebLtMeterFee

    val totalExtraWorks: Double
        get() = extraWorks.sumOf { it.amount }

    val grandTotal: Double
        get() = systemPrice + totalKsebFees + structureCost + additionalCableCost + totalExtraWorks
}

data class GeneratedQuoteResult(
    val file: File,
    val contentUri: Uri,
    val grandTotal: Double
)

object QuotePdfGenerator {

    private const val PAGE_WIDTH = 595 // A4 width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN = 40f
    private const val TAGLINE = "Consultations/Installations/Services"

    fun generateQuotePdf(
        context: Context,
        settings: SettingsEntity,
        customer: CustomerEntity,
        project: ProjectEntity,
        quote: QuoteInputData
    ): GeneratedQuoteResult {
        val document = PdfDocument()
        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = page.canvas

        val greenColor = Color.rgb(27, 94, 63)
        val darkText = Color.rgb(25, 29, 26)
        val mutedText = Color.rgb(85, 94, 88)
        val borderColor = Color.rgb(216, 223, 217)
        val lightBg = Color.rgb(244, 247, 244)

        val headerBgPaint = Paint().apply {
            color = greenColor
            style = Paint.Style.FILL
        }
        val boxBgPaint = Paint().apply {
            color = lightBg
            style = Paint.Style.FILL
        }
        val linePaint = Paint().apply {
            color = borderColor
            strokeWidth = 1f
        }
        val titleWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val taglineWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(218, 240, 226)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val subWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(227, 241, 233)
            textSize = 9.5f
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = greenColor
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText
            textSize = 9.5f
        }
        val rightAmountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10.5f
            textAlign = Paint.Align.RIGHT
        }
        val totalAmountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = greenColor
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        val companyName = settings.businessName.trim().let { raw ->
            if (raw.isEmpty() || raw.equals("Solar Consultancy", ignoreCase = true)) {
                "Solar Consultations"
            } else {
                raw
            }
        }
        val rightX = PAGE_WIDTH - MARGIN
        val effectiveConsumerNumber = quote.consumerNumber.trim()
            .ifBlank { project.consumerNumber.trim() }

        fun drawFooter() {
            val footerY = PAGE_HEIGHT - 44f
            canvas.drawLine(MARGIN, footerY - 12f, rightX, footerY - 12f, linePaint)
            canvas.drawText(
                "Generated offline by $companyName • Valid subject to final site inspection.",
                MARGIN,
                footerY + 4f,
                mutedPaint
            )
        }

        fun ensureSpace(neededHeight: Float, currentY: Float): Float {
            if (currentY + neededHeight <= PAGE_HEIGHT - 68f) return currentY
            drawFooter()
            document.finishPage(page)
            pageNumber += 1
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            canvas = page.canvas
            return MARGIN + 8f
        }

        // 1. Header Banner
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 110f, headerBgPaint)
        canvas.drawText(companyName, MARGIN, 34f, titleWhitePaint)
        canvas.drawText(TAGLINE, MARGIN, 50f, taglineWhitePaint)
        val contactLine = listOf(settings.businessPhone, settings.businessEmail, settings.taxOrGstId)
            .filter { it.isNotBlank() }
            .joinToString("  •  ")
        if (contactLine.isNotBlank()) {
            canvas.drawText(contactLine.take(65), MARGIN, 70f, subWhitePaint)
        }
        if (settings.businessAddress.isNotBlank()) {
            canvas.drawText(settings.businessAddress.take(68), MARGIN, 86f, subWhitePaint)
        }

        val quoteBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val quoteSubRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(227, 241, 233)
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("SOLAR QUOTATION", rightX, 36f, quoteBadgePaint)
        canvas.drawText("Date: ${Formatters.formatDate(System.currentTimeMillis())}", rightX, 54f, quoteSubRightPaint)
        if (effectiveConsumerNumber.isNotBlank()) {
            canvas.drawText("Consumer No: $effectiveConsumerNumber", rightX, 70f, quoteSubRightPaint)
        }

        var y = 130f

        // 2. Customer & Project Summary Box
        val summaryHeight = if (effectiveConsumerNumber.isNotBlank()) 100f else 86f
        canvas.drawRect(MARGIN, y, rightX, y + summaryHeight, boxBgPaint)
        canvas.drawText("PREPARED FOR", MARGIN + 12f, y + 18f, sectionTitlePaint)
        canvas.drawText(customer.fullName, MARGIN + 12f, y + 36f, bodyBoldPaint)
        canvas.drawText("Phone: ${customer.primaryPhone}", MARGIN + 12f, y + 52f, bodyPaint)
        val custAddr = listOf(customer.address, customer.city, customer.postalCode)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        canvas.drawText(
            if (custAddr.isNotBlank()) custAddr.take(40) else "Location: ${project.installationLocation.take(32)}",
            MARGIN + 12f,
            y + 68f,
            mutedPaint
        )

        val midX = PAGE_WIDTH / 2f + 10f
        canvas.drawText("PROJECT DETAILS", midX, y + 18f, sectionTitlePaint)
        canvas.drawText(project.name, midX, y + 36f, bodyBoldPaint)
        canvas.drawText(
            "Capacity: ${Formatters.formatCapacityKw(project.capacityKw)}  •  ${project.projectType}",
            midX,
            y + 52f,
            bodyPaint
        )
        canvas.drawText("Site: ${project.installationLocation.take(36)}", midX, y + 68f, mutedPaint)
        if (effectiveConsumerNumber.isNotBlank()) {
            canvas.drawText("Consumer No: $effectiveConsumerNumber", midX, y + 84f, bodyBoldPaint)
        }

        y += summaryHeight + 22f

        // 3. Cost Breakdown Table
        y = ensureSpace(80f, y)
        canvas.drawText("COST BREAKDOWN (INR)", MARGIN, y, sectionTitlePaint)
        y += 10f
        canvas.drawRect(MARGIN, y, rightX, y + 26f, boxBgPaint)
        canvas.drawText("Description", MARGIN + 10f, y + 17f, bodyBoldPaint)
        val rightHeaderPaint = Paint(bodyBoldPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Amount", rightX - 10f, y + 17f, rightHeaderPaint)
        y += 26f

        val costRows = buildList {
            add("Solar System Price (${Formatters.formatCapacityKw(project.capacityKw)})" to quote.systemPrice)
            add("KSEB Feasibility Fee" to quote.ksebFeasibilityFee)
            add("KSEB Plant Registration Fee" to quote.ksebPlantRegistrationFee)
            add("KSEB Agreement Fee" to quote.ksebAgreementFee)
            add("KSEB LT Meter Fee" to quote.ksebLtMeterFee)
            add("Mounting Structure Cost" to quote.structureCost)
            add("Additional Cable Cost" to quote.additionalCableCost)
            quote.extraWorks.forEach { extra ->
                val title = extra.description.trim().ifBlank { "Extra Work" }
                add("Extra Work: ${title.take(48)}" to extra.amount)
            }
        }

        costRows.forEach { (label, amount) ->
            y = ensureSpace(28f, y)
            canvas.drawLine(MARGIN, y, rightX, y, linePaint)
            canvas.drawText(label, MARGIN + 10f, y + 18f, bodyPaint)
            canvas.drawText(Formatters.formatCurrency(amount, "₹", "INR"), rightX - 10f, y + 18f, rightAmountPaint)
            y += 26f
        }

        // Grand Total Row
        y = ensureSpace(40f, y)
        canvas.drawLine(MARGIN, y, rightX, y, linePaint)
        canvas.drawRect(MARGIN, y, rightX, y + 34f, boxBgPaint)
        val totalLabelPaint = Paint(sectionTitlePaint).apply { textSize = 12.5f }
        canvas.drawText("TOTAL QUOTATION AMOUNT", MARGIN + 10f, y + 22f, totalLabelPaint)
        canvas.drawText(
            Formatters.formatCurrency(quote.grandTotal, "₹", "INR"),
            rightX - 10f,
            y + 22f,
            totalAmountPaint
        )
        y += 34f
        canvas.drawLine(MARGIN, y, rightX, y, linePaint)

        y += 26f

        // 4. Execution Timeline Table
        y = ensureSpace(100f, y)
        canvas.drawText("ESTIMATED TIMELINE", MARGIN, y, sectionTitlePaint)
        y += 10f
        val timelineRows = listOf(
            "Delivery Period" to quote.deliveryPeriod,
            "Installation Period" to quote.installationPeriod,
            "Net Meter Period" to quote.netMeterPeriod
        )
        timelineRows.forEach { (label, value) ->
            canvas.drawLine(MARGIN, y, rightX, y, linePaint)
            canvas.drawText(label, MARGIN + 10f, y + 18f, bodyBoldPaint)
            canvas.drawText(value.ifBlank { "As scheduled" }, rightX - 10f, y + 18f, rightAmountPaint)
            y += 26f
        }
        canvas.drawLine(MARGIN, y, rightX, y, linePaint)

        if (quote.notes.isNotBlank()) {
            val noteLines = quote.notes.lines().take(5)
            y = ensureSpace(26f + (noteLines.size * 15f), y + 24f)
            canvas.drawText("TERMS & NOTES", MARGIN, y, sectionTitlePaint)
            y += 16f
            noteLines.forEach { noteLine ->
                canvas.drawText(noteLine.take(90), MARGIN, y, bodyPaint)
                y += 15f
            }
        }

        drawFooter()
        document.finishPage(page)

        val quotesDir = File(context.filesDir, "quotes").apply { mkdirs() }
        val safeName = project.name
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .trim('_')
            .ifEmpty { "Solar_Project" }
        val file = File(quotesDir, "Solar_Quotation_${safeName}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { out ->
            document.writeTo(out)
        }
        document.close()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return GeneratedQuoteResult(
            file = file,
            contentUri = uri,
            grandTotal = quote.grandTotal
        )
    }
}
