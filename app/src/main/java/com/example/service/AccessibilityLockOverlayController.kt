package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.repository.InstalledAppInfo
import com.example.domain.EmergencyPassState
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.StoicReflectionsLibrary

data class LockShieldPayload(
    val packageName: String,
    val appName: String,
    val bundleName: String? = null,
    val whyNote: String = "",
    val limitMinutes: Int,
    val windowHours: Int,
    val usedSeconds: Long,
    val unlockAtEpochMs: Long,
    val redirectApps: List<InstalledAppInfo> = emptyList(),
    val emergencyPassState: EmergencyPassState = EmergencyPassState.Disabled,
    val emergencyDurationMinutes: Int = 5,
    val emergencyCooldownHours: Int = 6,
    val currentDisciplineStreakDays: Int = 0
)

/**
 * Renders an immediate, opaque, full-screen TYPE_ACCESSIBILITY_OVERLAY hard-lock shield
 * directly from AppBlockerAccessibilityService, honoring Daylight Stone and Obsidian Dark palettes,
 * personal "Why I chained this" reminders, rotating Stoic reflections, one-tap healthy redirects,
 * an inline 60-second breathing guide, and a 5-second hold-to-confirm Emergency Pass.
 */
class AccessibilityLockOverlayController(
    private val context: Context,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val EMERGENCY_HOLD_MS = 5_000L
        private const val BREATHING_TOTAL_SECONDS = 60
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager?
        get() = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var overlayView: View? = null
    private var countdownView: TextView? = null
    private var activeUnlockAtMs: Long = 0L
    private var countdownRunnable: Runnable? = null

    private var breathingRunnable: Runnable? = null
    private var holdRunnable: Runnable? = null

    @Volatile
    var isShowing: Boolean = false
        private set

    @Volatile
    var currentBlockedPackage: String? = null
        private set

    internal var forceAddViewFailureForTest: Boolean = false

    fun show(
        payload: LockShieldPayload,
        isDarkTheme: Boolean = false,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit,
        onLaunchRedirectApp: (String) -> Unit = {},
        onGrantEmergencyPass: () -> Unit = {},
        onResult: ((Boolean) -> Unit)? = null
    ): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val attached = showOnMainThread(
                payload = payload,
                isDarkTheme = isDarkTheme,
                onReturnHome = onReturnHome,
                onOpenDashboard = onOpenDashboard,
                onLaunchRedirectApp = onLaunchRedirectApp,
                onGrantEmergencyPass = onGrantEmergencyPass
            )
            onResult?.invoke(attached)
            return attached
        } else {
            mainHandler.post {
                val attached = showOnMainThread(
                    payload = payload,
                    isDarkTheme = isDarkTheme,
                    onReturnHome = onReturnHome,
                    onOpenDashboard = onOpenDashboard,
                    onLaunchRedirectApp = onLaunchRedirectApp,
                    onGrantEmergencyPass = onGrantEmergencyPass
                )
                onResult?.invoke(attached)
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
        payload: LockShieldPayload,
        isDarkTheme: Boolean,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit,
        onLaunchRedirectApp: (String) -> Unit,
        onGrantEmergencyPass: () -> Unit
    ): Boolean {
        if (forceAddViewFailureForTest) {
            dismissOnMainThread()
            return false
        }
        val wm = windowManager ?: return false
        activeUnlockAtMs = payload.unlockAtEpochMs

        if (isShowing && currentBlockedPackage == payload.packageName && overlayView != null) {
            updateCountdownText()
            return true
        }

        dismissOnMainThread()

        val rootView = buildOverlayView(
            payload = payload,
            isDarkTheme = isDarkTheme,
            onReturnHome = {
                dismissOnMainThread()
                onReturnHome()
            },
            onOpenDashboard = {
                dismissOnMainThread()
                onOpenDashboard()
            },
            onLaunchRedirectApp = { targetPkg ->
                dismissOnMainThread()
                onLaunchRedirectApp(targetPkg)
            },
            onGrantEmergencyPass = {
                dismissOnMainThread()
                onGrantEmergencyPass()
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            title = "YourChainsHardLockShield"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return runCatching {
            wm.addView(rootView, params)
            overlayView = rootView
            currentBlockedPackage = payload.packageName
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
        breathingRunnable?.let { mainHandler.removeCallbacks(it) }
        breathingRunnable = null
        holdRunnable?.let { mainHandler.removeCallbacks(it) }
        holdRunnable = null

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

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView(
        payload: LockShieldPayload,
        isDarkTheme: Boolean,
        onReturnHome: () -> Unit,
        onOpenDashboard: () -> Unit,
        onLaunchRedirectApp: (String) -> Unit,
        onGrantEmergencyPass: () -> Unit
    ): View {
        val canvasBg = Color.parseColor(if (isDarkTheme) "#101210" else "#F4F2EC")
        val cardSurface = Color.parseColor(if (isDarkTheme) "#171A17" else "#FCFBF8")
        val wellSurface = Color.parseColor(if (isDarkTheme) "#212622" else "#EAE6DC")
        val hairlineColor = Color.parseColor(if (isDarkTheme) "#282E29" else "#DDD9CE")
        val primaryAccent = Color.parseColor(if (isDarkTheme) "#96C5AA" else "#27533E")
        val onPrimaryInk = Color.parseColor(if (isDarkTheme) "#0B1F15" else "#FFFFFF")
        val primaryInk = Color.parseColor(if (isDarkTheme) "#ECEAE3" else "#171D1A")
        val secondaryInk = Color.parseColor(if (isDarkTheme) "#9DA59F" else "#5E645F")
        val tertiaryInk = Color.parseColor(if (isDarkTheme) "#727A74" else "#8C8F88")
        val terracotta = Color.parseColor(if (isDarkTheme) "#E27C6D" else "#AE4334")
        val amber = Color.parseColor(if (isDarkTheme) "#E0A252" else "#B97121")
        val amberSoft = Color.parseColor(if (isDarkTheme) "#362815" else "#FAF0DE")
        val softSageBg = Color.parseColor(if (isDarkTheme) "#1F3B2D" else "#DCE7E0")

        val serifFont = loadTypeface(R.font.fraunces, Typeface.SERIF)
        val sansFont = loadTypeface(R.font.manrope, Typeface.SANS_SERIF)
        val monoFont = loadTypeface(R.font.jetbrains_mono, Typeface.MONOSPACE)

        val reflection = StoicReflectionsLibrary.pickReflection(
            clock() / 3_000L + payload.packageName.hashCode().toLong()
        )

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
            contentDescription = "Your Chains hard lock shield for ${payload.appName}"
        }

        // ── Main Scrollable Shield View ─────────────────────────────────────
        val scrollView = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(52), dp(22), dp(34))
        }

        val eyebrowText = if (!payload.bundleName.isNullOrBlank()) {
            "YOUR CHAINS · ${payload.bundleName.uppercase()} BUNDLE"
        } else {
            "YOUR CHAINS · CYCLE COMPLETE"
        }
        column.addView(TextView(context).apply {
            text = eyebrowText
            setTextColor(terracotta)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        })

        column.addView(spacer(dp(8)))
        column.addView(View(context).apply { setBackgroundColor(hairlineColor) }, LinearLayout.LayoutParams(dp(24), dp(1)))
        column.addView(spacer(dp(8)))

        // Rotating Stoic reflection
        column.addView(TextView(context).apply {
            text = "“${reflection.quote}”"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = serifFont
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        column.addView(spacer(dp(3)))
        column.addView(TextView(context).apply {
            text = "— ${reflection.author}"
            setTextColor(tertiaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = sansFont
            gravity = Gravity.CENTER
        })

        column.addView(spacer(dp(18)))

        // Compact App Header Row (icon + name + cycle info)
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appDrawable = runCatching {
            context.packageManager.getApplicationIcon(payload.packageName)
        }.getOrNull()
        if (appDrawable != null) {
            headerRow.addView(ImageView(context).apply {
                setImageDrawable(appDrawable)
                contentDescription = "${payload.appName} icon"
            }, LinearLayout.LayoutParams(dp(46), dp(46)))
        } else {
            headerRow.addView(TextView(context).apply {
                text = payload.appName.firstOrNull()?.uppercase() ?: "A"
                gravity = Gravity.CENTER
                setTextColor(primaryAccent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.create(sansFont, Typeface.BOLD)
                background = GradientDrawable().apply {
                    setColor(softSageBg)
                    cornerRadius = dp(12).toFloat()
                }
            }, LinearLayout.LayoutParams(dp(46), dp(46)))
        }

        headerRow.addView(View(context), LinearLayout.LayoutParams(dp(12), dp(1)))

        val titleStack = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleStack.addView(TextView(context).apply {
            text = payload.appName
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = serifFont
        })
        titleStack.addView(TextView(context).apply {
            val scopeLabel = if (!payload.bundleName.isNullOrBlank()) {
                "${payload.bundleName} pool · ${payload.limitMinutes}m / ${payload.windowHours}h"
            } else {
                "${payload.limitMinutes}m per ${payload.windowHours}h cycle"
            }
            text = scopeLabel
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = sansFont
        })
        headerRow.addView(titleStack)
        column.addView(headerRow)

        column.addView(spacer(dp(16)))

        // Cooldown Countdown Card
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(cardSurface)
                setStroke(dp(1), hairlineColor)
                cornerRadius = dp(16).toFloat()
            }
        }
        card.addView(TextView(context).apply {
            text = "UNLOCKS IN"
            setTextColor(tertiaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
        })
        card.addView(spacer(dp(4)))
        val timerText = TextView(context).apply {
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f)
            typeface = monoFont
            gravity = Gravity.CENTER
        }
        countdownView = timerText
        card.addView(timerText)
        card.addView(spacer(dp(4)))
        card.addView(TextView(context).apply {
            text = "Fresh ${payload.limitMinutes}m unlocks at ${QuotaEvaluationEngine.formatTimeOfDay(payload.unlockAtEpochMs)}"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = sansFont
            gravity = Gravity.CENTER
        })
        column.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Personal "Why I chained this" note card
        val cleanedWhy = payload.whyNote.trim()
        if (cleanedWhy.isNotEmpty()) {
            column.addView(spacer(dp(12)))
            val whyCard = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(14), dp(12), dp(16), dp(12))
                background = GradientDrawable().apply {
                    setColor(cardSurface)
                    setStroke(dp(1), hairlineColor)
                    cornerRadius = dp(14).toFloat()
                }
            }
            whyCard.addView(View(context).apply {
                background = GradientDrawable().apply {
                    setColor(primaryAccent)
                    cornerRadius = dp(2).toFloat()
                }
            }, LinearLayout.LayoutParams(dp(3), LinearLayout.LayoutParams.MATCH_PARENT))
            whyCard.addView(View(context), LinearLayout.LayoutParams(dp(12), dp(1)))

            val whyContent = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            whyContent.addView(TextView(context).apply {
                text = "WHY YOU CHAINED THIS"
                setTextColor(primaryAccent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.create(sansFont, Typeface.BOLD)
                letterSpacing = 0.11f
            })
            whyContent.addView(spacer(dp(4)))
            whyContent.addView(TextView(context).apply {
                text = "“$cleanedWhy”"
                setTextColor(primaryInk)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = serifFont
                setLineSpacing(dp(2).toFloat(), 1f)
            })
            whyCard.addView(whyContent, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            column.addView(whyCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        // ── Inline 60-Second Breathing Container (initially GONE) ───────────
        val breathingContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(52), dp(24), dp(36))
            visibility = View.GONE
        }

        // "Instead of This" Redirects Section
        column.addView(spacer(dp(16)))
        column.addView(TextView(context).apply {
            text = "INSTEAD OF THIS"
            setTextColor(tertiaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        column.addView(spacer(dp(8)))

        val redirectRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Built-in 60-Second Breathing Timer button
        val breatheBtn = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(softSageBg)
                setStroke(dp(1), primaryAccent)
                cornerRadius = dp(14).toFloat()
            }
        }
        breatheBtn.addView(TextView(context).apply {
            text = "60s"
            gravity = Gravity.CENTER
            setTextColor(onPrimaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = monoFont
            background = GradientDrawable().apply {
                setColor(primaryAccent)
                cornerRadius = dp(8).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(34), dp(26)))
        breatheBtn.addView(View(context), LinearLayout.LayoutParams(dp(12), dp(1)))
        val breatheTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        breatheTextCol.addView(TextView(context).apply {
            text = "60-Second Breathing Reset"
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
        })
        breatheTextCol.addView(TextView(context).apply {
            text = "Let the craving pass in one calm minute"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = sansFont
        })
        breatheBtn.addView(breatheTextCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        redirectRow.addView(breatheBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Healthy alternative apps (2-column compact chips)
        val filteredRedirects = payload.redirectApps
            .filter { it.packageName != payload.packageName }
            .take(4)

        if (filteredRedirects.isNotEmpty()) {
            redirectRow.addView(spacer(dp(8)))
            filteredRedirects.chunked(2).forEachIndexed { rowIdx, pair ->
                if (rowIdx > 0) redirectRow.addView(spacer(dp(8)))
                val pairRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                pair.forEachIndexed { idx, appInfo ->
                    if (idx > 0) pairRow.addView(View(context), LinearLayout.LayoutParams(dp(8), dp(1)))
                    val chip = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        minimumHeight = dp(48)
                        background = GradientDrawable().apply {
                            setColor(cardSurface)
                            setStroke(dp(1), hairlineColor)
                            cornerRadius = dp(13).toFloat()
                        }
                        setOnClickListener { onLaunchRedirectApp(appInfo.packageName) }
                    }
                    val iconDrawable = runCatching {
                        context.packageManager.getApplicationIcon(appInfo.packageName)
                    }.getOrNull()
                    if (iconDrawable != null) {
                        chip.addView(ImageView(context).apply {
                            setImageDrawable(iconDrawable)
                            contentDescription = "${appInfo.appName} icon"
                        }, LinearLayout.LayoutParams(dp(24), dp(24)))
                        chip.addView(View(context), LinearLayout.LayoutParams(dp(8), dp(1)))
                    }
                    chip.addView(TextView(context).apply {
                        text = appInfo.appName
                        setTextColor(primaryInk)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        typeface = Typeface.create(sansFont, Typeface.BOLD)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    pairRow.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
                if (pair.size == 1) {
                    pairRow.addView(View(context), LinearLayout.LayoutParams(dp(8), dp(1)))
                    pairRow.addView(View(context), LinearLayout.LayoutParams(0, dp(1), 1f))
                }
                redirectRow.addView(pairRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }
        column.addView(redirectRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        column.addView(spacer(dp(18)))

        // Primary Exit Action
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
        column.addView(homeButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))

        column.addView(spacer(dp(8)))

        val dashboardButton = TextView(context).apply {
            text = "Open Your Chains"
            gravity = Gravity.CENTER
            setTextColor(primaryAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            minimumHeight = dp(46)
            background = GradientDrawable().apply {
                setColor(cardSurface)
                setStroke(dp(1), hairlineColor)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { onOpenDashboard() }
        }
        column.addView(dashboardButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))

        // ── Emergency Usage Pass Footer ─────────────────────────────────────
        when (val epState = payload.emergencyPassState) {
            EmergencyPassState.Available -> {
                column.addView(spacer(dp(14)))
                val holdBg = GradientDrawable().apply {
                    setColor(wellSurface)
                    setStroke(dp(1), hairlineColor)
                    cornerRadius = dp(12).toFloat()
                }
                val holdFill = GradientDrawable().apply {
                    setColor(amberSoft)
                    cornerRadius = dp(12).toFloat()
                }
                val clipFill = ClipDrawable(holdFill, Gravity.START, ClipDrawable.HORIZONTAL).apply {
                    level = 0
                }
                val layered = LayerDrawable(arrayOf(holdBg, clipFill))

                val defaultHoldText =
                    "Hold 5s for ${payload.emergencyDurationMinutes}m Emergency Pass"
                val emergencyHoldButton = TextView(context).apply {
                    text = defaultHoldText
                    gravity = Gravity.CENTER
                    setTextColor(amber)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create(sansFont, Typeface.BOLD)
                    minimumHeight = dp(48)
                    background = layered
                }

                var holdStartedAtMs = 0L
                var isHolding = false

                fun cancelHold() {
                    isHolding = false
                    holdRunnable?.let { mainHandler.removeCallbacks(it) }
                    holdRunnable = null
                    clipFill.level = 0
                    emergencyHoldButton.text = defaultHoldText
                }

                emergencyHoldButton.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            isHolding = true
                            holdStartedAtMs = System.currentTimeMillis()
                            val tick = object : Runnable {
                                override fun run() {
                                    if (!isHolding || !isShowing) return
                                    val elapsed = System.currentTimeMillis() - holdStartedAtMs
                                    val fraction = (elapsed.toFloat() / EMERGENCY_HOLD_MS.toFloat()).coerceIn(0f, 1f)
                                    clipFill.level = (fraction * 10_000f).toInt()
                                    val secsLeft = ((EMERGENCY_HOLD_MS - elapsed + 999L) / 1_000L).coerceAtLeast(1L)
                                    if (elapsed >= EMERGENCY_HOLD_MS) {
                                        isHolding = false
                                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        onGrantEmergencyPass()
                                    } else {
                                        emergencyHoldButton.text = "Keep holding… ${secsLeft}s"
                                        mainHandler.postDelayed(this, 40L)
                                    }
                                }
                            }
                            holdRunnable = tick
                            mainHandler.post(tick)
                            true
                        }

                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            cancelHold()
                            true
                        }

                        else -> false
                    }
                }

                column.addView(
                    emergencyHoldButton,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
                )
                column.addView(spacer(dp(4)))
                val streakNote = if (payload.currentDisciplineStreakDays > 0) {
                    val d = payload.currentDisciplineStreakDays
                    "1 use per ${payload.emergencyCooldownHours}h · Resets your ${d}-day Discipline Streak"
                } else {
                    "1 emergency use per ${payload.emergencyCooldownHours}h for ${payload.appName}"
                }
                column.addView(TextView(context).apply {
                    text = streakNote
                    setTextColor(tertiaryInk)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = sansFont
                    gravity = Gravity.CENTER
                })
            }

            is EmergencyPassState.OnCooldown -> {
                column.addView(spacer(dp(12)))
                column.addView(TextView(context).apply {
                    text = "Emergency pass available in ${QuotaEvaluationEngine.formatCooldownCompact(epState.remainingCooldownMs)}"
                    setTextColor(tertiaryInk)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = monoFont
                    gravity = Gravity.CENTER
                })
            }

            EmergencyPassState.Disabled, is EmergencyPassState.Active -> Unit
        }

        scrollView.addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        // ── Build Inline 60-Second Breathing Guide ──────────────────────────
        breathingContainer.addView(TextView(context).apply {
            text = "60-SECOND BREATHING RESET"
            setTextColor(primaryAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        })
        breathingContainer.addView(spacer(dp(28)))

        val breatheOrb = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(softSageBg)
                setStroke(dp(2), primaryAccent)
            }
        }
        val breatheCountdownText = TextView(context).apply {
            text = "60s"
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = monoFont
            gravity = Gravity.CENTER
        }
        breatheOrb.addView(
            breatheCountdownText,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        breathingContainer.addView(breatheOrb, LinearLayout.LayoutParams(dp(168), dp(168)))

        breathingContainer.addView(spacer(dp(28)))
        val breathePhaseTitle = TextView(context).apply {
            text = "Inhale"
            setTextColor(primaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = serifFont
            gravity = Gravity.CENTER
        }
        breathingContainer.addView(breathePhaseTitle)
        breathingContainer.addView(spacer(dp(6)))
        val breathePhaseGuide = TextView(context).apply {
            text = "Breathe in slowly through your nose"
            setTextColor(secondaryInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = sansFont
            gravity = Gravity.CENTER
        }
        breathingContainer.addView(breathePhaseGuide)
        breathingContainer.addView(spacer(dp(34)))

        val breatheDoneHome = TextView(context).apply {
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
        breathingContainer.addView(breatheDoneHome, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))
        breathingContainer.addView(spacer(dp(10)))

        val backToShieldBtn = TextView(context).apply {
            text = "Back to Shield"
            gravity = Gravity.CENTER
            setTextColor(primaryAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(sansFont, Typeface.BOLD)
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(cardSurface)
                setStroke(dp(1), hairlineColor)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener {
                breathingRunnable?.let { mainHandler.removeCallbacks(it) }
                breathingRunnable = null
                breathingContainer.visibility = View.GONE
                scrollView.visibility = View.VISIBLE
            }
        }
        breathingContainer.addView(backToShieldBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))

        breatheBtn.setOnClickListener {
            scrollView.visibility = View.GONE
            breathingContainer.visibility = View.VISIBLE
            var elapsed = 0
            breathingRunnable?.let { mainHandler.removeCallbacks(it) }
            val step = object : Runnable {
                override fun run() {
                    if (!isShowing || breathingContainer.visibility != View.VISIBLE) return
                    val remaining = (BREATHING_TOTAL_SECONDS - elapsed).coerceAtLeast(0)
                    if (remaining == 0) {
                        breatheCountdownText.text = "Done"
                        breathePhaseTitle.text = "Centered"
                        breathePhaseGuide.text = "The impulse has passed. Return to your day."
                        breatheOrb.animate().scaleX(0.95f).scaleY(0.95f).setDuration(600L).start()
                        return
                    }
                    val phase = StoicReflectionsLibrary.breathingPhaseForElapsed(elapsed)
                    breatheCountdownText.text = "${remaining}s"
                    breathePhaseTitle.text = phase.label
                    breathePhaseGuide.text = phase.guidance
                    breatheOrb.animate()
                        .scaleX(phase.targetScale)
                        .scaleY(phase.targetScale)
                        .setDuration(950L)
                        .start()
                    elapsed += 1
                    mainHandler.postDelayed(this, 1_000L)
                }
            }
            breathingRunnable = step
            mainHandler.post(step)
        }

        container.addView(scrollView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        container.addView(breathingContainer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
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
