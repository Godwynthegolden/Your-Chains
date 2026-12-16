package com.example.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.QuotaEvaluationEngine

/**
 * Renders an immediate, opaque, full-screen TYPE_ACCESSIBILITY_OVERLAY hard-lock shield
 * directly from AppBlockerAccessibilityService, honoring Daylight Stone and Obsidian Dark palettes
 * as well as Fraunces, Manrope, and JetBrains Mono editorial typography.
 */
class AccessibilityLockOverlayController(
    private val context: Context,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager?
        get() = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var overlayView: View? = null
    private var countdownView: TextView? = null
    private var activeUnlockAtMs: Long = 0L
    private var countdownRunnable: Runnable? = null

    @Volatile
    var isShowing: Boolean = false
        private set

    @Volatile
    var currentBlockedPackage: String? = null
        private set

    fun show(
        packageName: String,
        appName: String,
        limitMinutes: Int,
        windowHours: Int,
        usedSeconds: Long,
        unlockAtEpochMs: Long,
        isDarkTheme: Boolean = false,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit
    ): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return showOnMainThread(
                packageName = packageName,
                appName = appName,
                limitMinutes = limitMinutes,
                windowHours = windowHours,
                usedSeconds = usedSeconds,
                unlockAtEpochMs = unlockAtEpochMs,
                isDarkTheme = isDarkTheme,
                onReturnHome = onReturnHome,
                onOpenDashboard = onOpenDashboard
            )
        } else {
            mainHandler.post {
                showOnMainThread(
                    packageName = packageName,
                    appName = appName,
                    limitMinutes = limitMinutes,
                    windowHours = windowHours,
                    usedSeconds = usedSeconds,
                    unlockAtEpochMs = unlockAtEpochMs,
                    isDarkTheme = isDarkTheme,
                    onReturnHome = onReturnHome,
                    onOpenDashboard = onOpenDashboard
                )
            }
            return true
        }
    }

    fun dismiss() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissOnMainThread()
        } else {
            mainHandler.post { dismissOnMainThread() }
        }
    }

    private fun showOnMainThread(
        packageName: String,
        appName: String,
        limitMinutes: Int,
        windowHours: Int,
        usedSeconds: Long,
        unlockAtEpochMs: Long,
        isDarkTheme: Boolean,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit
    ): Boolean {
        val wm = windowManager ?: return false
        activeUnlockAtMs = unlockAtEpochMs

        if (isShowing && currentBlockedPackage == packageName && overlayView != null) {
            updateCountdownText()
            return true
        }

        dismissOnMainThread()

        val rootView = buildOverlayView(
            packageName = packageName,
            appName = appName,
            limitMinutes = limitMinutes,
            windowHours = windowHours,
            usedSeconds = usedSeconds,
            unlockAtEpochMs = unlockAtEpochMs,
            isDarkTheme = isDarkTheme,
            onReturnHome = {
                dismissOnMainThread()
                onReturnHome()
            },
            onOpenDashboard = {
                dismissOnMainThread()
                onOpenDashboard()
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.CENTER
            title = "YourChainsHardLockShield"
        }

        return runCatching {
            wm.addView(rootView, params)
            overlayView = rootView
            currentBlockedPackage = packageName
            isShowing = true
            rootView.requestFocus()
            startCountdownUpdates()
            true
        }.getOrElse {
            overlayView = null
            currentBlockedPackage = null
            isShowing = false
            false
        }
    }

    private fun dismissOnMainThread() {
        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null
        val view = overlayView
        overlayView = null
        countdownView = null
        currentBlockedPackage = null
        isShowing = false
        if (view != null) {
            runCatching { windowManager?.removeViewImmediate(view) }
        }
    }

    private fun startCountdownUpdates() {
        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                if (!isShowing) return
                updateCountdownText()
                mainHandler.postDelayed(this, 1_000L)
            }
        }
        countdownRunnable = runnable
        updateCountdownText()
        mainHandler.postDelayed(runnable, 1_000L)
    }

    private fun updateCountdownText() {
        val remainingMs = (activeUnlockAtMs - clock()).coerceAtLeast(0L)
        countdownView?.text = if (remainingMs == 0L) {
            "Ready"
        } else {
            QuotaEvaluationEngine.formatCooldownCompact(remainingMs)
        }
    }

    private fun loadTypeface(fontResId: Int, fallback: Typeface): Typeface {
        return runCatching { ResourcesCompat.getFont(context, fontResId) }.getOrNull() ?: fallback
    }

    private fun buildOverlayView(
        packageName: String,
        appName: String,
        limitMinutes: Int,
        windowHours: Int,
        usedSeconds: Long,
        unlockAtEpochMs: Long,
        isDarkTheme: Boolean,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit
    ): View {
        val canvasBg = Color.parseColor(if (isDarkTheme) "#101210" else "#F4F2EC")
        val cardSurface = Color.parseColor(if (isDarkTheme) "#171A17" else "#FCFBF8")
        val hairlineColor = Color.parseColor(if (isDarkTheme) "#282E29" else "#DDD9CE")
        val primaryAccent = Color.parseColor(if (isDarkTheme) "#96C5AA" else "#27533E")
        val onPrimaryInk = Color.parseColor(if (isDarkTheme) "#0B1F15" else "#FFFFFF")
        val primaryInk = Color.parseColor(if (isDarkTheme) "#ECEAE3" else "#171D1A")
        val secondaryInk = Color.parseColor(if (isDarkTheme) "#9DA59F" else "#5E645F")
        val tertiaryInk = Color.parseColor(if (isDarkTheme) "#727A74" else "#8C8F88")
        val terracotta = Color.parseColor(if (isDarkTheme) "#E27C6D" else "#AE4334")
        val softSageBg = Color.parseColor(if (isDarkTheme) "#1F3B2D" else "#DCE7E0")

        val serifFont = loadTypeface(R.font.fraunces, Typeface.SERIF)
        val sansFont = loadTypeface(R.font.manrope, Typeface.SANS_SERIF)
        val monoFont = loadTypeface(R.font.jetbrains_mono, Typeface.MONOSPACE)

        val container = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
                if (event?.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    onReturnHome()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(canvasBg)
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            contentDescription = "Your Chains hard lock shield for $appName"
        }

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(62), dp(24), dp(40))
        }

        // Stoic editorial eyebrow
        val eyebrow = TextView(context).apply {
            text = "YOUR CHAINS · CYCLE COMPLETE"
            setTextColor(terracotta)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        }
        column.addView(eyebrow)

        column.addView(spacer(dp(10)))

        val hairlineBar = View(context).apply {
            setBackgroundColor(hairlineColor)
        }
        column.addView(hairlineBar, LinearLayout.LayoutParams(dp(24), dp(1)))

        column.addView(spacer(dp(10)))

        // Upright Fraunces motto (zero faux-oblique slanting)
        val mottoView = TextView(context).apply {
            text = "True freedom is choosing your own chains"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = serifFont
            gravity = Gravity.CENTER
        }
        column.addView(mottoView)

        column.addView(spacer(dp(30)))

        // Blocked app icon
        val appDrawable = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull()

        if (appDrawable != null) {
            val iconView = ImageView(context).apply {
                setImageDrawable(appDrawable)
                contentDescription = "$appName icon"
            }
            column.addView(iconView, LinearLayout.LayoutParams(dp(64), dp(64)))
        } else {
            val monogram = TextView(context).apply {
                text = appName.firstOrNull()?.uppercase() ?: "A"
                gravity = Gravity.CENTER
                setTextColor(primaryAccent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                typeface = Typeface.create(sansFont, Typeface.BOLD)
                background = GradientDrawable().apply {
                    setColor(softSageBg)
                    cornerRadius = dp(14).toFloat()
                }
            }
            column.addView(monogram, LinearLayout.LayoutParams(dp(64), dp(64)))
        }

        column.addView(spacer(dp(16)))

        val appTitle = TextView(context).apply {
            text = appName
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = serifFont
            gravity = Gravity.CENTER
        }
        column.addView(appTitle)

        column.addView(spacer(dp(8)))

        val subtitle = TextView(context).apply {
            text = "Take a breath and step back. Your fresh window unlocks automatically when the cooldown finishes."
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = sansFont
            gravity = Gravity.CENTER
        }
        column.addView(subtitle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        column.addView(spacer(dp(26)))

        // Editorial porcelain / basalt countdown sheet
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = GradientDrawable().apply {
                setColor(cardSurface)
                setStroke(dp(1), hairlineColor)
                cornerRadius = dp(18).toFloat()
            }
        }

        val unlocksLabel = TextView(context).apply {
            text = "UNLOCKS IN"
            setTextColor(tertiaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        card.addView(unlocksLabel)

        card.addView(spacer(dp(8)))

        val timerText = TextView(context).apply {
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = monoFont
            gravity = Gravity.CENTER
        }
        countdownView = timerText
        card.addView(timerText)

        card.addView(spacer(dp(16)))

        val cardDivider = View(context).apply {
            setBackgroundColor(hairlineColor)
        }
        card.addView(cardDivider, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(1)
        ))

        card.addView(spacer(dp(14)))

        val resetTimeText = TextView(context).apply {
            text = "Fresh ${limitMinutes}m unlocks at ${QuotaEvaluationEngine.formatTimeOfDay(unlockAtEpochMs)}"
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        card.addView(resetTimeText)

        card.addView(spacer(dp(4)))

        val usageSummary = TextView(context).apply {
            text = "${QuotaEvaluationEngine.formatReadableMinutes(usedSeconds)} used · ${limitMinutes}m per ${windowHours}h cycle"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = monoFont
            gravity = Gravity.CENTER
        }
        card.addView(usageSummary)

        column.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val flexSpacer = View(context)
        column.addView(flexSpacer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        val homeButton = TextView(context).apply {
            text = "Return to Home"
            gravity = Gravity.CENTER
            setTextColor(onPrimaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            minimumHeight = dp(52)
            background = GradientDrawable().apply {
                setColor(primaryAccent)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { onReturnHome() }
        }
        column.addView(homeButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(52)
        ))

        column.addView(spacer(dp(10)))

        val dashboardButton = TextView(context).apply {
            text = "Open Your Chains"
            gravity = Gravity.CENTER
            setTextColor(primaryAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(cardSurface)
                setStroke(dp(1), hairlineColor)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { onOpenDashboard() }
        }
        column.addView(dashboardButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(48)
        ))

        container.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        return container
    }

    private fun spacer(heightPx: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
