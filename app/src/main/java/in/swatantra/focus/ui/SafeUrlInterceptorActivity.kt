package `in`.swatantra.focus.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.swatantra.focus.dpc.AtomicDeprovisionManager
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.components.UrgeWaveCanvas
import `in`.swatantra.focus.ui.theme.SwatantraColors
import `in`.swatantra.focus.ui.theme.SwatantraTheme
import `in`.swatantra.focus.watchdog.SwatantraWatchdogService
import kotlinx.coroutines.delay

/**
 * Behavioral-Psychology Intervention Activity (Black & Yellow Sanctuary):
 * - Urge Surfing Wave (Dopamine Nation + Marlatt ACT)
 * - Internal Trigger Tagging & Thought Parking Lot (Indistractable)
 * - Strict Lockbox Countdown / Guardian PIN Gate
 * - Adult Content & DNS Bypass Shield Wall
 */
class SafeUrlInterceptorActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_TARGET_PKG = "extra_target_pkg"
        const val EXTRA_REASON = "extra_reason"

        const val MODE_URGE_SURF = "urge_surf"
        const val MODE_REELS_BLOCK = "reels_block"
        const val MODE_ADULT_SHIELD = "adult_shield"
        const val MODE_STRICT_GUARD = "strict_guard"
    }

    private val currentMode = mutableStateOf(MODE_URGE_SURF)
    private val currentTarget = mutableStateOf("")
    private val currentReason = mutableStateOf("Redirecting attention back to your goal.")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        val store = FocusSanctuaryStore(createDeviceProtectedStorageContext())

        setContent {
            SwatantraTheme {
                InterventionScreen(
                    mode = currentMode.value,
                    targetPkg = currentTarget.value,
                    reason = currentReason.value,
                    store = store,
                    onReturnHome = {
                        if (currentMode.value == MODE_URGE_SURF || currentMode.value == MODE_REELS_BLOCK) {
                            store.recordUrgeSurfed()
                        }
                        startActivity(
                            Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            },
                        )
                        finish()
                    },
                    onOpenSwatantra = {
                        if (currentMode.value == MODE_URGE_SURF || currentMode.value == MODE_REELS_BLOCK) {
                            store.recordUrgeSurfed()
                        }
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            },
                        )
                        finish()
                    },
                    onGuardianUnlocked = {
                        store.forceUnlockForGuardianVerified()
                        AtomicDeprovisionManager(this).emergencyLiftLockdownKeepDeviceOwner()
                        SwatantraWatchdogService.syncNow(this)
                        finish()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        currentMode.value = intent?.getStringExtra(EXTRA_MODE) ?: MODE_URGE_SURF
        currentTarget.value = intent?.getStringExtra(EXTRA_TARGET_PKG).orEmpty()
        currentReason.value = intent?.getStringExtra(EXTRA_REASON) ?: "Focus shield active."
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun InterventionScreen(
    mode: String,
    targetPkg: String,
    reason: String,
    store: FocusSanctuaryStore,
    onReturnHome: () -> Unit,
    onOpenSwatantra: () -> Unit,
    onGuardianUnlocked: () -> Unit,
) {
    var urgeSecondsLeft by remember(mode, targetPkg) { mutableIntStateOf(20) }
    var selectedTrigger by remember { mutableStateOf("Boredom") }
    var parkedNote by remember { mutableStateOf("") }
    var parkedSaved by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var totpInput by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf("") }
    var lockboxLeftMs by remember { mutableStateOf(store.syncAndGetFocusSession().lockboxRemainingMs) }

    LaunchedEffect(mode) {
        while (true) {
            delay(1000L)
            if (urgeSecondsLeft > 0) urgeSecondsLeft--
            lockboxLeftMs = store.syncAndGetFocusSession().lockboxRemainingMs
        }
    }

    val (habitTrigger, habitAction) = remember { store.getHabitContract() }
    val triggerTags = listOf("Boredom", "Anxiety", "Fatigue", "Autopilot", "Curiosity")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .background(SwatantraColors.TrueBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StatusBadgePill(
            label = when (mode) {
                SafeUrlInterceptorActivity.MODE_ADULT_SHIELD -> "ADULT & DNS SHIELD WALL"
                SafeUrlInterceptorActivity.MODE_STRICT_GUARD -> "STRICT LOCKBOX SETTINGS GUARD"
                SafeUrlInterceptorActivity.MODE_REELS_BLOCK -> "SHORT-FORM DOPAMINE INTERCEPT"
                else -> "URGE SURFING INTERVENTION"
            },
            accentColor = if (mode == SafeUrlInterceptorActivity.MODE_ADULT_SHIELD) SwatantraColors.AlertRed else SwatantraColors.SafetyYellow,
        )

        Text(
            text = when (mode) {
                SafeUrlInterceptorActivity.MODE_ADULT_SHIELD -> "Protected Against Explicit Content."
                SafeUrlInterceptorActivity.MODE_STRICT_GUARD -> "Strict Lockbox Holds Until Countdown Ends."
                SafeUrlInterceptorActivity.MODE_REELS_BLOCK -> "Short-Form Loop Closed."
                else -> "Ride the Wave. Don't Break Deep Work."
            },
            color = SwatantraColors.CrispWhite,
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
            lineHeight = 30.sp,
        )

        Text(reason, color = SwatantraColors.AshGray, fontSize = 13.sp)

        if (mode == SafeUrlInterceptorActivity.MODE_URGE_SURF || mode == SafeUrlInterceptorActivity.MODE_REELS_BLOCK) {
            UrgeWaveCanvas()

            val breathPhase = when ((20 - urgeSecondsLeft) % 14) {
                in 0..3 -> "INHALE SLOWLY (4s)"
                in 4..7 -> "HOLD STEADY (4s)"
                else -> "EXHALE URGE (6s)"
            }
            SanctuaryCard(highlighted = true) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(breathPhase, color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    Text("${urgeSecondsLeft}s", color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, fontSize = 16.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("YOUR CONTRACT: When $habitTrigger -> $habitAction", color = SwatantraColors.AshGray, fontSize = 12.sp)
            }

            // Internal Trigger Selector & Thought Parking Lot
            SanctuaryCard {
                Text("TAG THE INTERNAL TRIGGER (INDISTRACTABLE)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    triggerTags.forEach { tag ->
                        val active = selectedTrigger == tag
                        Surface(
                            modifier = Modifier.clickable { selectedTrigger = tag },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, if (active) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                        ) {
                            Text(
                                text = tag,
                                color = if (active) SwatantraColors.TrueBlack else SwatantraColors.CrispWhite,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = parkedNote,
                    onValueChange = {
                        parkedNote = it
                        parkedSaved = false
                    },
                    placeholder = { Text("Park what you wanted to search or check for later...", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth().testTag("input_interceptor_park"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (parkedNote.isNotBlank()) {
                            store.addParkedThought(selectedTrigger, parkedNote)
                            parkedNote = ""
                            parkedSaved = true
                        }
                    },
                    modifier = Modifier.testTag("btn_interceptor_park"),
                    border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
                ) {
                    Text(if (parkedSaved) "THOUGHT PARKED ✓" else "PARK THOUGHT & RELEASE URGE", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (mode == SafeUrlInterceptorActivity.MODE_STRICT_GUARD) {
            val mins = (lockboxLeftMs / 60_000L).toInt()
            val secs = ((lockboxLeftMs % 60_000L) / 1000L).toInt()
            SanctuaryCard(highlighted = true) {
                Text("LOCKBOX COUNTDOWN REMAINING", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (lockboxLeftMs > 0L) String.format(java.util.Locale.US, "%02d:%02d", mins, secs) else "GUARDIAN PIN ACTIVE",
                    color = SwatantraColors.CrispWhite,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                )
                if (store.hasGuardianPinConfigured()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it },
                        label = { Text("Guardian 6-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = totpInput,
                        onValueChange = { totpInput = it },
                        label = { Text("Google Authenticator Code (if configured)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { recoveryInput = it },
                        label = { Text("OR Offline Recovery Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_interceptor_recovery"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SwatantraColors.SafetyYellow,
                            unfocusedBorderColor = SwatantraColors.HairlineBorder,
                            focusedTextColor = SwatantraColors.CrispWhite,
                            unfocusedTextColor = SwatantraColors.CrispWhite,
                        ),
                    )
                    if (authError.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(authError, color = SwatantraColors.AlertRed, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (store.verifyGuardianPinAndTotp(pinInput, totpInput) || store.verifyRecoveryKey(recoveryInput)) {
                                onGuardianUnlocked()
                            } else {
                                authError = "Invalid Guardian PIN/TOTP or Recovery Key."
                            }
                        },
                        modifier = Modifier.testTag("btn_interceptor_unlock"),
                        border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
                    ) {
                        Text("VERIFY GUARDIAN UNLOCK", color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onOpenSwatantra,
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("btn_return_focus"),
            colors = ButtonDefaults.buttonColors(
                containerColor = SwatantraColors.SafetyYellow,
                contentColor = SwatantraColors.TrueBlack,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                text = if (mode == SafeUrlInterceptorActivity.MODE_URGE_SURF || mode == SafeUrlInterceptorActivity.MODE_REELS_BLOCK) {
                    "RETURN TO SWATANTRA FOCUS (+6M RECLAIMED)"
                } else {
                    "RETURN TO SWATANTRA FOCUS"
                },
                fontWeight = FontWeight.Black,
                fontSize = 13.sp,
            )
        }
        OutlinedButton(
            onClick = onReturnHome,
            modifier = Modifier.fillMaxWidth().height(46.dp).testTag("btn_go_home"),
            border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Go to Home Screen", color = SwatantraColors.AshGray, fontSize = 13.sp)
        }
    }
}
