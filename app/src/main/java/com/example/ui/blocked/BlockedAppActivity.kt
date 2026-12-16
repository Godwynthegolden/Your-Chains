package com.example.ui.blocked

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.CadenceApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.UserSettings
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.QuotaProgressRing
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialMottoStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerDisplayLarge
import com.example.ui.theme.TimerReadoutSmall
import kotlinx.coroutines.delay

class BlockedAppActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PACKAGE = "extra_package"
        private const val EXTRA_APP_NAME = "extra_app_name"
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
            isPreview: Boolean = false
        ): Intent {
            return Intent(context, BlockedAppActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_APP_NAME, appName)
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
        val limitMinutes = currentIntent.getIntExtra(EXTRA_LIMIT_MIN, 15)
        val windowHours = currentIntent.getIntExtra(EXTRA_WINDOW_HOURS, 4)
        val usedSeconds = currentIntent.getLongExtra(EXTRA_USED_SEC, limitMinutes * 60L)
        val unlockAtEpochMs = currentIntent.getLongExtra(
            EXTRA_UNLOCK_AT,
            System.currentTimeMillis() + windowHours * 3_600_000L
        )
        val isPreview = currentIntent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        val settingsFlow = (application as? CadenceApplication)?.repository?.userSettings

        setContent {
            val settings by (settingsFlow?.collectAsStateWithLifecycle(initialValue = UserSettings())
                ?: remember { androidx.compose.runtime.mutableStateOf(UserSettings()) })

            CadenceTheme(themeMode = settings.themeMode) {
                BlockedAppShieldScreen(
                    packageName = pkg,
                    appName = appName,
                    limitMinutes = limitMinutes,
                    windowHours = windowHours,
                    usedSeconds = usedSeconds,
                    unlockAtEpochMs = unlockAtEpochMs,
                    isPreview = isPreview,
                    onGoHome = {
                        if (isPreview) {
                            finish()
                        } else {
                            navigateToHomeLauncher()
                        }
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
    limitMinutes: Int,
    windowHours: Int,
    usedSeconds: Long,
    unlockAtEpochMs: Long,
    isPreview: Boolean,
    onGoHome: () -> Unit,
    onOpenDashboard: () -> Unit
) {
    // Hardware/gesture Back NEVER returns into the locked app
    BackHandler {
        onGoHome()
    }

    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .align(Alignment.TopCenter)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_chains_editorial_1797383516978),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.20f)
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Stoic architectural eyebrow + delicate hairline + upright Fraunces motto
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(extended.locked)
                    )
                    Text(
                        text = if (isPreview) "YOUR CHAINS · LOCK PREVIEW" else "YOUR CHAINS · CYCLE COMPLETE",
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
                Text(
                    text = stringResource(R.string.app_motto),
                    style = EditorialMottoStyle.copy(fontSize = 13.5.sp),
                    color = extended.secondaryInk,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    AppIconBadge(
                        packageName = packageName,
                        appName = appName,
                        size = 64.dp
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(extended.locked),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = appName,
                    style = EditorialSectionHeading,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.blocked_subheadline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.secondaryInk,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                CalmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QuotaProgressRing(
                            progress = cooldownFraction,
                            status = QuotaStatus.LOCKED,
                            size = 152.dp,
                            strokeWidth = 5.dp
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "UNLOCKS IN",
                                    style = EditorialEyebrowStyle,
                                    color = extended.tertiaryInk
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (remainingCooldownMs == 0L) {
                                        "Ready"
                                    } else {
                                        QuotaEvaluationEngine.formatCooldownCompact(remainingCooldownMs)
                                    },
                                    style = TimerDisplayLarge.copy(fontSize = 25.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        EditorialHairline()
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Fresh ${limitMinutes}m unlocks at ${QuotaEvaluationEngine.formatTimeOfDay(unlockAtEpochMs)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "${QuotaEvaluationEngine.formatReadableMinutes(usedSeconds)} used · ${limitMinutes}m per ${windowHours}h cycle",
                            style = TimerReadoutSmall,
                            color = extended.secondaryInk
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
            }
        }
    }
}
