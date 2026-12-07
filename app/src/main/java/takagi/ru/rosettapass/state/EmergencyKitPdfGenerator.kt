package takagi.ru.rosettapass.state

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.OtpType
import takagi.ru.rosettapass.model.VaultItem
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure offline printable A4 PDF generator for RosettaPass Emergency Recovery Kits.
 * Uses Android's built-in PdfDocument + ZXing QR rendering with zero network/storage dependencies.
 */
object EmergencyKitPdfGenerator {
    private const val PAGE_W = 595 // A4 width in PostScript points (72 dpi)
    private const val PAGE_H = 842 // A4 height
    private const val MARGIN = 40f

    fun generateQrBitmap(content: String, sizePx: Int = 360): Bitmap? = runCatching {
        val matrix = MultiFormatWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 1)
        )
        val pixels = IntArray(sizePx * sizePx) { idx ->
            val x = idx % sizePx
            val y = idx / sizePx
            if (matrix[x, y]) Color.BLACK else Color.WHITE
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()

    fun generatePdf(
        items: List<VaultItem>,
        includePasswords: Boolean,
        includeTotpQr: Boolean,
        zh: Boolean
    ): ByteArray {
        val doc = PdfDocument()
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 28, 45)
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 101, 192)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(26, 32, 44)
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 65, 81)
            textSize = 9.5f
            typeface = Typeface.SANS_SERIF
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 9f
            typeface = Typeface.MONOSPACE
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 8.5f
            typeface = Typeface.SANS_SERIF
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }

        var pageNum = 0
        lateinit var currentPage: PdfDocument.Page
        lateinit var canvas: Canvas
        var y = MARGIN

        fun startPage() {
            if (pageNum > 0) doc.finishPage(currentPage)
            pageNum++
            currentPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            canvas = currentPage.canvas
            canvas.drawColor(Color.WHITE)
            y = MARGIN
            // Subtle footer
            canvas.drawLine(MARGIN, PAGE_H - 30f, PAGE_W - MARGIN, PAGE_H - 30f, linePaint)
            val footer = if (zh) "RosettaPass 离线应急恢复卡 · 请妥善保管于安全实体位置 · 第 $pageNum 页"
            else "RosettaPass Offline Emergency Recovery Kit · Store in a secure physical location · Page $pageNum"
            canvas.drawText(footer, MARGIN, PAGE_H - 16f, mutedPaint)
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_H - 44f) startPage()
        }

        try {
            startPage()

            // Header
            canvas.drawText(
                if (zh) "RosettaPass 应急恢复卡" else "RosettaPass Emergency Recovery Kit",
                MARGIN, y + 16f, titlePaint
            )
            val meta = if (zh) "生成日期：$dateStr  ·  共 ${items.size} 条关键记录（纯离线生成）"
            else "Generated: $dateStr  ·  ${items.size} key records (generated offline)"
            canvas.drawText(meta, MARGIN, y + 34f, mutedPaint)
            y += 48f

            // Handwritten Master Password Box
            val boxRect = RectF(MARGIN, y, PAGE_W - MARGIN, y + 66f)
            canvas.drawRoundRect(boxRect, 8f, 8f, boxFillPaint)
            canvas.drawRoundRect(boxRect, 8f, 8f, linePaint)
            canvas.drawText(
                if (zh) "主密码手写区（打印后请用笔手写，勿明文存储电子版）"
                else "Master Password (write by hand after printing — never store digitally)",
                MARGIN + 12f, y + 18f, sectionPaint
            )
            canvas.drawLine(MARGIN + 12f, y + 48f, PAGE_W - MARGIN - 12f, y + 48f, linePaint)
            y += 84f

            // Accounts Section
            if (items.isNotEmpty()) {
                canvas.drawText(
                    if (zh) "关键账号清单" else "Key Accounts",
                    MARGIN, y + 12f, sectionPaint
                )
                y += 22f

                items.forEachIndexed { idx, item ->
                    val rowHeight = if (includePasswords && item.password.isNotEmpty()) 46f else 32f
                    ensureSpace(rowHeight + 8f)

                    val rowRect = RectF(MARGIN, y, PAGE_W - MARGIN, y + rowHeight)
                    canvas.drawRoundRect(rowRect, 6f, 6f, boxFillPaint)
                    canvas.drawRoundRect(rowRect, 6f, 6f, linePaint)

                    val title = "${idx + 1}. ${item.title.ifBlank { if (zh) "无标题" else "Untitled" }}"
                    val host = item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty()
                    canvas.drawText(truncate(title, 42), MARGIN + 10f, y + 14f, bodyBoldPaint)
                    if (host.isNotBlank()) {
                        canvas.drawText(truncate(host, 34), PAGE_W / 2f + 10f, y + 14f, mutedPaint)
                    }

                    val accountLine = buildList {
                        if (item.username.isNotBlank()) add((if (zh) "账号: " else "User: ") + truncate(item.username, 36))
                        if (item.totp != null) add("2FA")
                        if (item.passkey != null) add("Passkey")
                    }.joinToString("  ·  ")
                    if (accountLine.isNotBlank()) {
                        canvas.drawText(truncate(accountLine, 78), MARGIN + 10f, y + 27f, bodyPaint)
                    }

                    if (includePasswords && item.password.isNotEmpty()) {
                        val pwLabel = (if (zh) "密码: " else "Pass: ") + truncate(item.password, 64)
                        canvas.drawText(pwLabel, MARGIN + 10f, y + 40f, monoPaint)
                    }

                    y += rowHeight + 6f
                }
            }

            // 2FA QR Recovery Grid
            val otpItems = if (includeTotpQr) {
                items.filter { it.totp?.otpType in setOf(OtpType.TOTP, OtpType.HOTP) }
            } else emptyList()

            if (otpItems.isNotEmpty()) {
                ensureSpace(190f)
                y += 10f
                canvas.drawText(
                    if (zh) "2FA 验证器恢复二维码（${otpItems.size}）" else "2FA Recovery QR Codes (${otpItems.size})",
                    MARGIN, y + 12f, sectionPaint
                )
                y += 22f

                val cols = 3
                val cellW = (PAGE_W - MARGIN * 2 - 16f) / cols
                val qrSize = 112f
                val cellH = qrSize + 44f

                otpItems.chunked(cols).forEach { rowItems ->
                    ensureSpace(cellH + 10f)
                    rowItems.forEachIndexed { colIdx, item ->
                        val left = MARGIN + colIdx * (cellW + 8f)
                        val cardRect = RectF(left, y, left + cellW, y + cellH)
                        canvas.drawRoundRect(cardRect, 6f, 6f, linePaint)

                        val uri = KeePassTotpCodec.buildOtpAuthUri(item.totp!!, item.title)
                        val bmp = generateQrBitmap(uri, 240)
                        if (bmp != null) {
                            val qrLeft = left + (cellW - qrSize) / 2f
                            val dst = RectF(qrLeft, y + 8f, qrLeft + qrSize, y + 8f + qrSize)
                            canvas.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), dst, null)
                            bmp.recycle()
                        }

                        val label = truncate(item.totp.issuer.ifBlank { item.title }, 18)
                        val acct = truncate(item.totp.accountName.ifBlank { item.username }, 20)
                        canvas.drawText(label, left + 8f, y + qrSize + 22f, bodyBoldPaint)
                        if (acct.isNotBlank()) {
                            canvas.drawText(acct, left + 8f, y + qrSize + 35f, mutedPaint)
                        }
                    }
                    y += cellH + 10f
                }
            }

            doc.finishPage(currentPage)
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    private fun truncate(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max - 1) + "…"
}
