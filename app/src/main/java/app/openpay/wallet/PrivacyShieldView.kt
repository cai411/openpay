package app.openpay.wallet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View

/**
 * A plain Android overlay view shown from Activity.onPause. Unlike a Compose-only overlay it is
 * guaranteed to be visible immediately for the recent-tasks thumbnail even when the composition
 * frame clock is paused. It contains no user data and obscures everything beneath it.
 */
class PrivacyShieldView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(16, 27, 45)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(102, 122, 146)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "OpenPay 内容已隐藏"
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        backgroundPaint.shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            Color.rgb(241, 246, 251),
            Color.rgb(225, 237, 248),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)
        val centerX = width / 2f
        val centerY = height / 2f
        titlePaint.textSize = 23f * density
        subtitlePaint.textSize = 13.5f * density

        val iconCenterY = centerY - 68f * density
        fillPaint.color = Color.argb(26, 16, 27, 45)
        canvas.drawCircle(centerX, iconCenterY, 42f * density, fillPaint)
        strokePaint.color = Color.argb(60, 16, 27, 45)
        strokePaint.strokeWidth = 1f * density
        canvas.drawCircle(centerX, iconCenterY, 42f * density, strokePaint)

        // A simple lock glyph: rounded shackle + body.
        strokePaint.color = Color.rgb(16, 27, 45)
        strokePaint.strokeWidth = 3f * density
        val shackle = RectF(
            centerX - 10f * density,
            iconCenterY - 21f * density,
            centerX + 10f * density,
            iconCenterY + 5f * density,
        )
        canvas.drawArc(shackle, 180f, 180f, false, strokePaint)
        fillPaint.color = Color.rgb(16, 27, 45)
        val body = RectF(
            centerX - 15f * density,
            iconCenterY - 6f * density,
            centerX + 15f * density,
            iconCenterY + 18f * density,
        )
        canvas.drawRoundRect(body, 5f * density, 5f * density, fillPaint)
        fillPaint.color = Color.argb(255, 241, 246, 251)
        canvas.drawCircle(centerX, iconCenterY + 5f * density, 2.4f * density, fillPaint)
        canvas.drawRoundRect(
            RectF(
                centerX - 1.1f * density,
                iconCenterY + 6f * density,
                centerX + 1.1f * density,
                iconCenterY + 12f * density,
            ),
            1.1f * density,
            1.1f * density,
            fillPaint,
        )

        canvas.drawText("OpenPay", centerX, centerY + 22f * density, titlePaint)
        canvas.drawText("内容已隐藏 · 验证身份后恢复", centerX, centerY + 54f * density, subtitlePaint)
    }
}
