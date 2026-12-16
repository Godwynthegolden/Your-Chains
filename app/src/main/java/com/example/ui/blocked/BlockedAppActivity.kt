package com.example.ui.blocked

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.CadenceApplication
import com.example.MainActivity
import com.example.R
import com.example.data.local.EmergencyPassEntity
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.domain.StoicReflectionsLibrary
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.LivePulseBeacon
import com.example.ui.components.QuotaProgressRing
import com.example.ui.components.tactileClickable
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialMottoStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerDisplayLarge
import com.example.ui.theme.TimerReadoutSmall
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BlockedAppActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PACKAGE = "extra_package"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_BUNDLE_NAME = "extra_bundle_name"
        private const val EXTRA_WHY_NOTE = "extra_why_note"
        private const val EXTRA_LIMIT_MIN = "extra_limit_min"
        private const val EXTRA_WINDOW_HOURS = "extra_window_hours"
        private const val EXTRA_USED_SEC = "extra_used_sec"
        private const val EXTRA_UNLOCK_AT = "extra_unlock_at"
        private const val EXTRA_IS_PREVIEW = "extra_is_preview"

        fun createIntent(
            context: Context,
            packageName: String,
            appName: String,
            limitMinutes: Int,
            windowHours: Int,
            usedSeconds: Long,
            unlockAtEpochMs: Long,
            isPreview: Boolean = false,
            bundleName: String? = null,
            whyNote: String = ""
        ): Intent {
            return Intent(context, BlockedAppActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_APP_NAME, appName)
                putExtra(EXTRA_BUNDLE_NAME, bundleName)
                putExtra(EXTRA_WHY_NOTE, whyNote)
                putExtra(EXTRA_LIMIT_MIN, limitMinutes)
                putExtra(EXTRA_WINDOW_HOURS, windowHours)
                putExtra(EXTRA_USED_SEC, usedSeconds)
                putExtra(EXTRA_UNLOCK_AT, unlockAtEpochMs)
                putExtra(EXTRA_IS_PREVIEW, isPreview)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        renderFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderFromIntent(intent)
    }

    private fun renderFromIntent(currentIntent: Intent) {
        val pkg = currentIntent.getStringExtra(EXTRA_PACKAGE) ?: ""
        val appName = currentIntent.getStringExtra(EXTRA_APP_NAME) ?: "App"
        val bundleName = currentIntent.getStringExtra(EXTRA_BUNDLE_NAME)
        val whyNote = currentIntent.getStringExtra(EXTRA_WHY_NOTE) ?: ""
        val limitMinutes = currentIntent.getIntExtra(EXTRA_LIMIT_MIN, 15)
        val windowHours = currentIntent.getIntExtra(EXTRA_WINDOW_HOURS, 4)
        val usedSeconds = currentIntent.getLongExtra(EXTRA_USED_SEC, limitMinutes * 60L)
        val unlockAtEpochMs = currentIntent.getLongExtra(
            EXTRA_UNLOCK_AT,
            System.currentTimeMillis() + windowHours * 3_600_000L
        )
        val isPreview = currentIntent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        val repo = (application as? CadenceApplication)?.repository

        setContent {
            val settings by (repo?.userSettings?.collectAsStateWithLifecycle(initialValue = UserSettings())
                ?: remember { mutableStateOf(UserSettings()) })
            val allPasses by (repo?.allEmergencyPasses?.collectAsStateWithLifecycle(initialValue = emptyList())
                ?: remember { mutableStateOf(emptyList()) })
            val allOverrides by (repo?.allDisciplineOverrides?.collectAsStateWithLifecycle(initialValue = emptyList())
                ?: remember { mutableStateOf(emptyList()) })
            val allRules by (repo?.allRules?.collectAsStateWithLifecycle(initialValue = emptyList())
                ?: remember { mutableStateOf(emptyList()) })
            val allBundles by (repo?.allBundles?.collectAsStateWithLifecycle(initialValue = emptyList())
                ?: remember { mutableStateOf(emptyList()) })

            val redirectApps = remember(settings, pkg) {
                repo?.resolveHealthyRedirectApps(
                    settings = settings,
                    excludePackages = setOf(pkg)
                ).orEmpty()
            }

            val currentPass: EmergencyPassEntity? = remember(allPasses, pkg) {
                allPasses.firstOrNull { it.packageName == pkg }
            }

            val earliestChainMs = remember(allRules, allBundles) {
                listOfNotNull(
                    allRules.minOfOrNull { it.createdAtEpochMs },
                    allBundles.minOfOrNull { it.bundle.createdAtEpochMs }
                ).minOrNull()
            }

            val streakDays = remember(earliestChainMs, allOverrides) {
                ImpulseAnalyticsEngine.computeDisciplineStreak(
                    earliestChainEpochMs = earliestChainMs,
                    overrides = allOverrides,
                    nowEpochMs = System.currentTimeMillis()
                ).currentStreakDays
            }

            val coroutineScope = rememberCoroutineScope()

            CadenceTheme(themeMode = settings.themeMode) {
                BlockedAppShieldScreen(
                    packageName = pkg,
                    appName = appName,
                    bundleName = bundleName,
                    whyNote = whyNote,
                    limitMinutes = limitMinutes,
                    windowHours = windowHours,
                    usedSeconds = usedSeconds,
                    unlockAtEpochMs = unlockAtEpochMs,
                    isPreview = isPreview,
                    settings = settings,
                    redirectApps = redirectApps,
                    emergencyPassEntity = currentPass,
                    currentStreakDays = streakDays,
                    onGoHome = {
                        if (isPreview) finish() else navigateToHomeLauncher()
                    },
                    onOpenDashboard = {
                        if (isPreview) {
                            finish()
                        } else {
                            val dashboardIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                            startActivity(dashboardIntent)
                            finish()
                        }
                    },
                    onLaunchRedirect = { targetPkg ->
                        val launch = packageManager.getLaunchIntentForPackage(targetPkg)?.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                        }
                        if (launch != null) {
                            runCatching { startActivity(launch) }
                            finish()
                        }
                    },
                    onGrantEmergencyPass = {
                        if (isPreview) {
                            finish()
                        } else if (repo != null) {
                            coroutineScope.launch {
                                repo.grantEmergencyPass(
                                    packageName = pkg,
                                    appName = appName,
                                    bundleName = bundleName,
                                    durationMinutes = settings.emergencyDurationMinutes,
                                    cooldownHours = settings.emergencyCooldownHours
                                )
                                val launch = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                                }
                                if (launch != null) {
                                    runCatching { startActivity(launch) }
                                }
                                finish()
                            }
                        }
                    }
                )
            }
        }
    }

    private fun navigateToHomeLauncher() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }
}

@Composable
private fun BlockedAppShieldScreen(
    packageName: String,
    appName: String,
    bundleName: String?,
    whyNote: String,
    limitMinutes: Int,
    windowHours: Int,
    usedSeconds: Long,
    unlockAtEpochMs: Long,
    isPreview: Boolean,
    settings: UserSettings,
    redirectApps: List<InstalledAppInfo>,
    emergencyPassEntity: EmergencyPassEntity?,
    currentStreakDays: Int,
    onGoHome: () -> Unit,
    onOpenDashboard: () -> Unit,
    onLaunchRedirect: (String) -> Unit,
    onGrantEmergencyPass: () -> Unit
) {
    BackHandler {
        onGoHome()
    }

    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var reflectionSeed by remember { mutableLongStateOf(System.currentTimeMillis() / 3_000L) }
    var isBreathingMode by remember { mutableStateOf(false) }

    LaunchedEffect(unlockAtEpochMs) {
        while (true) {
            nowEpochMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val remainingCooldownMs = (unlockAtEpochMs - nowEpochMs).coerceAtLeast(0L)
    val totalWindowMs = (windowHours.coerceAtLeast(1) * 3_600_000L).toFloat()
    val cooldownFraction = (1f - (remainingCooldownMs.toFloat() / totalWindowMs)).coerceIn(0f, 1f)
    val extended = LocalCadenceColors.current

    val reflection = remember(reflectionSeed) {
        StoicReflectionsLibrary.pickReflection(reflectionSeed)
    }

    val emergencyState = remember(emergencyPassEntity, settings.emergencyPassEnabled, nowEpochMs, isPreview) {
        if (isPreview) {
            if (settings.emergencyPassEnabled) EmergencyPassState.Available else EmergencyPassState.Disabled
        } else {
            ImpulseAnalyticsEngine.evaluateEmergencyPass(
                pass = emergencyPassEntity,
                enabled = settings.emergencyPassEnabled,
                nowEpochMs = nowEpochMs
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .align(Alignment.TopCenter)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_chains_editorial_1797383516978),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.18f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.80f),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
            )
        }

        AnimatedContent(
            targetState = isBreathingMode,
            label = "shield_or_breathing",
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) { breathing ->
            if (breathing) {
                BreathingResetPane(
                    onReturnHome = onGoHome,
                    onBackToShield = { isBreathingMode = false }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Stoic eyebrow + rotating reflection
                    Column(
                        modifier = Modifier.widthIn(max = 460.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LivePulseBeacon(
                                color = extended.locked,
                                isPulsing = true,
                                dotSize = 6.dp
                            )
                            Text(
                                text = when {
                                    isPreview && !bundleName.isNullOrBlank() ->
                                        "LOCK PREVIEW · ${bundleName.uppercase()} BUNDLE"
                                    isPreview -> "YOUR CHAINS · LOCK PREVIEW"
                                    !bundleName.isNullOrBlank() ->
                                        "YOUR CHAINS · ${bundleName.uppercase()} BUNDLE"
                                    else -> "YOUR CHAINS · CYCLE COMPLETE"
                                },
                                style = EditorialEyebrowStyle,
                                color = extended.locked
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(1.dp)
                                .background(extended.hairline)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .tactileClickable(pressedScale = 0.975f) { reflectionSeed += 1L }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("rotate_stoic_reflection_button")
                        ) {
                            AnimatedContent(
                                targetState = reflection,
                                transitionSpec = {
                                    (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                                        slideInVertically(tween(240)) { it / 5 }) togetherWith
                                        (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 5 })
                                },
                                label = "stoic_quote_rotate"
                            ) { currentReflection ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "“${currentReflection.quote}”",
                                        style = EditorialMottoStyle.copy(fontSize = 13.5.sp),
                                        color = extended.secondaryInk,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "— ${currentReflection.author}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extended.tertiaryInk
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Next Stoic reflection",
                                            tint = extended.tertiaryInk,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Blocked App + Cooldown Card
                    Column(
                        modifier = Modifier.widthIn(max = 460.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                AppIconBadge(
                                    packageName = packageName,
                                    appName = appName,
                                    size = 52.dp
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(extended.locked),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "Locked",
                                        tint = MaterialTheme.colorScheme.onError,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = appName,
                                    style = EditorialSectionHeading,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = if (!bundleName.isNullOrBlank()) {
                                        "$bundleName bundle · ${limitMinutes}m / ${windowHours}h"
                                    } else {
                                        "${limitMinutes}m per ${windowHours}h cycle"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        CalmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                QuotaProgressRing(
                                    progress = cooldownFraction,
                                    status = QuotaStatus.LOCKED,
                                    size = 128.dp,
                                    strokeWidth = 4.5.dp
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "UNLOCKS IN",
                                            style = EditorialEyebrowStyle,
                                            color = extended.tertiaryInk
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = if (remainingCooldownMs == 0L) {
                                                "Ready"
                                            } else {
                                                QuotaEvaluationEngine.formatCooldownCompact(remainingCooldownMs)
                                            },
                                            style = TimerDisplayLarge.copy(fontSize = 22.sp),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))
                                EditorialHairline()
                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Fresh ${limitMinutes}m unlocks at ${QuotaEvaluationEngine.formatTimeOfDay(unlockAtEpochMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${QuotaEvaluationEngine.formatReadableMinutes(usedSeconds)} used in this window",
                                    style = TimerReadoutSmall,
                                    color = extended.secondaryInk
                                )
                            }
                        }
                    }

                    // Personal "Why I Chained This" Note Card
                    val cleanedWhy = whyNote.trim().ifEmpty {
                        if (isPreview) "Protect my evenings for reading and real rest instead of mindless scrolling."
                        else ""
                    }
                    if (cleanedWhy.isNotEmpty()) {
                        CalmCard(
                            modifier = Modifier
                                .widthIn(max = 460.dp)
                                .fillMaxWidth()
                                .testTag("lock_why_note_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "WHY YOU CHAINED THIS",
                                        style = EditorialEyebrowStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "“$cleanedWhy”",
                                        style = EditorialMottoStyle.copy(fontSize = 14.5.sp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // "Instead of This" Healthy Redirects Section
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "INSTEAD OF THIS",
                            style = EditorialEyebrowStyle,
                            color = extended.tertiaryInk
                        )

                        // Always-available 60-Second Breathing Reset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .tactileClickable(pressedScale = 0.98f) { isBreathingMode = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("lock_breathe_60s_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Air,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "60-Second Breathing Reset",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Pause and let the scroll impulse dissolve",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                            Text(
                                text = "60s",
                                style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (redirectApps.isNotEmpty()) {
                            redirectApps.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { redirect ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(
                                                    width = 0.75.dp,
                                                    color = extended.hairline,
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                .tactileClickable(pressedScale = 0.975f) { onLaunchRedirect(redirect.packageName) }
                                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                                .testTag("lock_redirect_${redirect.packageName}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            AppIconBadge(
                                                packageName = redirect.packageName,
                                                appName = redirect.appName,
                                                size = 28.dp
                                            )
                                            Text(
                                                text = redirect.appName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // Primary Actions & Emergency Pass
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onGoHome,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("blocked_return_home_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = if (isPreview) "Close Preview" else stringResource(R.string.blocked_return_home),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        if (!isPreview) {
                            OutlinedButton(
                                onClick = onOpenDashboard,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("blocked_open_dashboard_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.blocked_open_dashboard),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        when (emergencyState) {
                            EmergencyPassState.Available -> {
                                Spacer(modifier = Modifier.height(2.dp))
                                EmergencyHoldButton(
                                    durationMinutes = settings.emergencyDurationMinutes,
                                    cooldownHours = settings.emergencyCooldownHours,
                                    currentStreakDays = currentStreakDays,
                                    appName = appName,
                                    onConfirmed = onGrantEmergencyPass
                                )
                            }

                            is EmergencyPassState.OnCooldown -> {
                                Text(
                                    text = "Emergency pass available in ${
                                        QuotaEvaluationEngine.formatCooldownCompact(emergencyState.remainingCooldownMs)
                                    }",
                                    style = TimerReadoutSmall,
                                    color = extended.tertiaryInk,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                )
                            }

                            EmergencyPassState.Disabled, is EmergencyPassState.Active -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmergencyHoldButton(
    durationMinutes: Int,
    cooldownHours: Int,
    currentStreakDays: Int,
    appName: String,
    onConfirmed: () -> Unit
) {
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current
    var isHolding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isHolding) {
        if (!isHolding) {
            progress = 0f
            return@LaunchedEffect
        }
        val totalMs = 5_000L
        val start = System.currentTimeMillis()
        var lastSecondPulsed = 0
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        while (isHolding) {
            val elapsed = System.currentTimeMillis() - start
            val frac = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            progress = frac
            val secPassed = (elapsed / 1_000L).toInt()
            if (secPassed > lastSecondPulsed && secPassed < 5) {
                lastSecondPulsed = secPassed
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            if (elapsed >= totalMs) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                isHolding = false
                onConfirmed()
                break
            }
            delay(16L)
        }
    }

    val secondsLeft = ((1f - progress) * 5f).toInt().coerceIn(1, 5)
    val holdScale by animateFloatAsState(
        targetValue = if (isHolding) 0.985f else 1f,
        animationSpec = tween(160),
        label = "emergency_hold_scale"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .graphicsLayer {
                    scaleX = holdScale
                    scaleY = holdScale
                }
                .clip(RoundedCornerShape(13.dp))
                .background(extended.warmStoneContainer)
                .border(0.75.dp, extended.hairline, RoundedCornerShape(13.dp))
                .pointerInput(Unit) {
                    while (true) {
                        awaitPointerEventScope {
                            awaitFirstDown(requireUnconsumed = false)
                            isHolding = true
                            waitForUpOrCancellation()
                            isHolding = false
                        }
                    }
                }
                .testTag("emergency_pass_hold_button"),
            contentAlignment = Alignment.Center
        ) {
            // GPU-only horizontal scale fill (zero layout passes during 60fps hold progress!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        scaleX = progress
                    }
                    .background(extended.warningContainer)
            )
            Text(
                text = if (isHolding) {
                    "Keep holding… ${secondsLeft}s"
                } else {
                    "Hold 5s for ${durationMinutes}m Emergency Pass"
                },
                style = MaterialTheme.typography.labelLarge,
                color = extended.warning
            )
        }
        Text(
            text = if (currentStreakDays > 0) {
                "1 use per ${cooldownHours}h · Resets your ${currentStreakDays}-day Discipline Streak"
            } else {
                "1 emergency use per ${cooldownHours}h for $appName"
            },
            style = MaterialTheme.typography.bodySmall,
            color = extended.tertiaryInk,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BreathingResetPane(
    onReturnHome: () -> Unit,
    onBackToShield: () -> Unit
) {
    val extended = LocalCadenceColors.current
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    val totalSeconds = 60

    LaunchedEffect(Unit) {
        while (elapsedSeconds < totalSeconds) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }

    val remaining = (totalSeconds - elapsedSeconds).coerceAtLeast(0)
    val isDone = remaining == 0
    val phase = remember(elapsedSeconds) {
        StoicReflectionsLibrary.breathingPhaseForElapsed(elapsedSeconds)
    }
    val targetScale = if (isDone) 0.92f else phase.targetScale
    val orbScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "breathing_orb_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "60-SECOND BREATHING RESET",
            style = EditorialEyebrowStyle,
            color = MaterialTheme.colorScheme.primary
        )

        val auraTransition = rememberInfiniteTransition(label = "breathing_aura")
        val auraWave by auraTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "aura_wave"
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            Box(
                modifier = Modifier.size(236.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isDone) {
                    // Concentric rippling botanical breath rings (GPU graphicsLayer only)
                    Box(
                        modifier = Modifier
                            .size(188.dp)
                            .graphicsLayer {
                                val s = orbScale * (1f + auraWave * 0.34f)
                                scaleX = s
                                scaleY = s
                                alpha = (1f - auraWave) * 0.35f
                            }
                            .clip(CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(188.dp)
                            .graphicsLayer {
                                val phase2 = (auraWave + 0.5f) % 1f
                                val s = orbScale * (1f + phase2 * 0.34f)
                                scaleX = s
                                scaleY = s
                                alpha = (1f - phase2) * 0.28f
                            }
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(188.dp)
                        .graphicsLayer {
                            scaleX = orbScale
                            scaleY = orbScale
                        }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isDone) "Done" else "${remaining}s",
                        style = TimerDisplayLarge.copy(fontSize = 30.sp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            AnimatedContent(
                targetState = if (isDone) "Centered" to "The impulse has passed. Return to what matters."
                else phase.label to phase.guidance,
                transitionSpec = {
                    fadeIn(tween(300, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(220))
                },
                label = "breathing_phase_copy"
            ) { (phaseTitle, phaseGuidance) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = phaseTitle,
                        style = EditorialSectionHeading,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = phaseGuidance,
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryInk,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onReturnHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("breathing_return_home_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (isDone) "Return to Home" else "Finish & Go Home",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            OutlinedButton(
                onClick = onBackToShield,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("breathing_back_to_shield_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Back to Shield",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
