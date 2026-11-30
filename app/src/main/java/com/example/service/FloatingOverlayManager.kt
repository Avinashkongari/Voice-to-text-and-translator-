package com.example.service

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.domain.model.TranslationLanguage
import kotlin.math.abs

/**
 * Native Android WindowManager floating bubble & expandable translation panel.
 *
 * Capabilities:
 * - Draggable circular AXION bubble clamped to screen edges; remembers (x, y) locally via callback.
 * - Tap bubble -> captures screen on explicit user action & displays translated result panel.
 * - Floating panel -> Translate Again, toggle target HI/EN, Copy, Save as Note, Minimize, Close.
 * - Momentarily hides itself during frame capture so ML Kit OCR never reads AXION's own overlay.
 */
class FloatingOverlayManager(
    private val context: Context,
    private val callbacks: Callbacks
) {

    interface Callbacks {
        fun onTriggerScreenTranslation()
        fun onToggleTargetLanguage()
        fun onSaveTranslationAsNote(sourceText: String, translatedText: String)
        fun onCloseOverlayRequested()
        fun onBubblePositionChanged(x: Int, y: Int)
    }

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var headerLangView: TextView? = null
    private var statusBadgeView: TextView? = null
    private var translatedTextView: TextView? = null
    private var sourceTextView: TextView? = null
    private var targetToggleBtn: TextView? = null
    private var currentSourceText: String = ""
    private var currentTranslatedText: String = ""
    private var isPanelShowing = false

    @SuppressLint("ClickableViewAccessibility")
    fun showBubble(initialX: Int, initialY: Int) {
        if (bubbleView != null) return

        val bubbleSize = dp(58)
        val badge = TextView(context).apply {
            text = "अ/A"
            setTextColor(Color.parseColor("#04222B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            contentDescription = "AXION Screen Translator bubble. Tap to translate screen."
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#22D3EE"), Color.parseColor("#06B6D4"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.parseColor("#F59E0B"))
            }
            elevation = dp(8).toFloat()
        }

        val params = WindowManager.LayoutParams(
            bubbleSize,
            bubbleSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX.coerceAtLeast(0)
            y = initialY.coerceAtLeast(dp(64))
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false

        badge.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val metrics = context.resources.displayMetrics
                        params.x = (startX + dx).coerceIn(0, (metrics.widthPixels - bubbleSize).coerceAtLeast(0))
                        params.y = (startY + dy).coerceIn(dp(36), (metrics.heightPixels - bubbleSize - dp(36)).coerceAtLeast(dp(36)))
                        runCatching { windowManager.updateViewLayout(badge, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        callbacks.onBubblePositionChanged(params.x, params.y)
                    } else {
                        callbacks.onTriggerScreenTranslation()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = badge
        bubbleParams = params
        runCatching { windowManager.addView(badge, params) }
    }

    fun showOrUpdatePanel(
        statusText: String,
        sourceLangLabel: String,
        targetLanguage: TranslationLanguage,
        sourceText: String,
        translatedText: String,
        isError: Boolean = false
    ) {
        currentSourceText = sourceText
        currentTranslatedText = translatedText

        if (panelView == null) {
            createPanelView()
        }

        headerLangView?.text = "AXION  •  $sourceLangLabel → ${targetLanguage.displayName}"
        targetToggleBtn?.text = "To: ${targetLanguage.shortCode}"
        statusBadgeView?.apply {
            text = statusText
            setTextColor(
                if (isError) Color.parseColor("#FECDD3") else Color.parseColor("#A5F3FC")
            )
        }
        translatedTextView?.text = translatedText.ifBlank {
            if (isError) statusText else "Processing screen text…"
        }
        sourceTextView?.apply {
            if (sourceText.isBlank()) {
                visibility = View.GONE
            } else {
                visibility = View.VISIBLE
                text = "Detected: $sourceText"
            }
        }

        if (!isPanelShowing) {
            val view = panelView ?: return
            val params = panelParams ?: return
            runCatching {
                windowManager.addView(view, params)
                isPanelShowing = true
            }
        }
    }

    fun hideTemporarilyForCapture(hidden: Boolean) {
        val visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        bubbleView?.visibility = visibility
        if (isPanelShowing) {
            panelView?.visibility = visibility
        }
    }

    fun minimizePanel() {
        if (isPanelShowing && panelView != null) {
            runCatching { windowManager.removeView(panelView) }
            isPanelShowing = false
        }
    }

    fun removeAll() {
        minimizePanel()
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        bubbleParams = null
        panelView = null
        panelParams = null
    }

    private fun createPanelView() {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2111827"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#38BDF8"))
            }
            elevation = dp(12).toFloat()
        }

        // Top Header Row
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val headerText = TextView(context).apply {
            text = "AXION • Screen Translator"
            setTextColor(Color.parseColor("#22D3EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerLangView = headerText

        val targetChip = makeActionChip("To: HI", "#422006", "#FDE68A") {
            callbacks.onToggleTargetLanguage()
        }
        targetToggleBtn = targetChip

        val minimizeBtn = makeActionChip("–", "#1E293B", "#F1F5F9") {
            minimizePanel()
        }

        val closeBtn = makeActionChip("✕", "#4C0519", "#FECDD3") {
            callbacks.onCloseOverlayRequested()
        }

        topRow.addView(headerText)
        topRow.addView(targetChip)
        topRow.addView(space(dp(6)))
        topRow.addView(minimizeBtn)
        topRow.addView(space(dp(6)))
        topRow.addView(closeBtn)
        root.addView(topRow)

        val statusView = TextView(context).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#A5F3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dp(4), 0, dp(8))
        }
        statusBadgeView = statusView
        root.addView(statusView)

        // Scrollable translation body
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(210)
            )
        }
        val bodyContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val translatedView = TextView(context).apply {
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        translatedTextView = translatedView

        val detectedView = TextView(context).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(10), 0, 0)
        }
        sourceTextView = detectedView

        bodyContainer.addView(translatedView)
        bodyContainer.addView(detectedView)
        scroll.addView(bodyContainer)
        root.addView(scroll)

        // Bottom Actions Row
        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }

        val repeatBtn = makeActionChip("↻ Translate Again", "#083344", "#22D3EE") {
            callbacks.onTriggerScreenTranslation()
        }
        val copyBtn = makeActionChip("Copy", "#1E293B", "#E2E8F0") {
            if (currentTranslatedText.isNotBlank()) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("AXION Translation", currentTranslatedText))
                Toast.makeText(context, "Translation copied", Toast.LENGTH_SHORT).show()
            }
        }
        val saveBtn = makeActionChip("Save Note", "#064E3B", "#A7F3D0") {
            if (currentTranslatedText.isNotBlank()) {
                callbacks.onSaveTranslationAsNote(currentSourceText, currentTranslatedText)
                Toast.makeText(context, "Saved to Notes", Toast.LENGTH_SHORT).show()
            }
        }

        actionRow.addView(repeatBtn)
        actionRow.addView(space(dp(8)))
        actionRow.addView(copyBtn)
        actionRow.addView(space(dp(8)))
        actionRow.addView(saveBtn)
        root.addView(actionRow)

        val metrics = context.resources.displayMetrics
        val panelWidth = (metrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(440))

        panelView = root
        panelParams = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }
    }

    private fun makeActionChip(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor(fgHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun space(widthPx: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(widthPx, 1)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
}
