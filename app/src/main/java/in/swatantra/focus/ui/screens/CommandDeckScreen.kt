package `in`.swatantra.focus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.swatantra.focus.ledger.AmbientSoundMode
import `in`.swatantra.focus.ledger.FocusSessionState
import `in`.swatantra.focus.ledger.TimerMode
import `in`.swatantra.focus.ui.components.FocusCountdownRing
import `in`.swatantra.focus.ui.components.HoldToCommitButton
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.theme.SwatantraColors

@Composable
fun CommandDeckScreen(
    session: FocusSessionState,
    adultShieldActive: Boolean,
    entertainmentCapMinutes: Int,
    entertainmentUsedMs: Long,
    streakDays: Int,
    audioMode: AmbientSoundMode,
    habitTrigger: String,
    habitAction: String,
    activeScheduleLabel: String? = null,
    onStartSession: (durationMins: Int, strictLockbox: Boolean, modeLabel: String, subject: String, audio: AmbientSoundMode, timerMode: TimerMode) -> Unit,
    onStopNonStrictSession: () -> Unit,
    onCycleEntertainmentCap: () -> Unit,
    onSelectAudioMode: (AmbientSoundMode) -> Unit,
    onSaveHabitContract: (String, String) -> Unit,
    onOpenGuardianUnlock: () -> Unit,
) {
    var chosenDurationMins by rememberSaveable { mutableIntStateOf(50) }
    var chosenTimerModeName by rememberSaveable { mutableStateOf(TimerMode.POMODORO.name) }
    val chosenTimerMode = TimerMode.entries.firstOrNull { it.name == chosenTimerModeName } ?: TimerMode.POMODORO
    var strictLockbox by rememberSaveable { mutableStateOf(true) }
    var subjectText by remember(session.active) { mutableStateOf(if (session.active) session.subject else "Deep Study") }
    var editingHabit by remember { mutableStateOf(false) }
    var draftTrigger by remember(habitTrigger) { mutableStateOf(habitTrigger) }
    var draftAction by remember(habitAction) { mutableStateOf(habitAction) }
    var habitError by remember { mutableStateOf("") }

    val presets = listOf(
        25 to "Pomodoro",
        50 to "Deep Work",
        90 to "Flow Block",
        120 to "Mock Exam",
    )
    val chosenModeLabel = presets.firstOrNull { it.first == chosenDurationMins }?.second ?: "Custom Block"

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusBadgePill(
                label = if (adultShieldActive) "ADULT DNS SHIELD ON" else "ADULT SHIELD PAUSED",
                accentColor = if (adultShieldActive) SwatantraColors.SafeMint else SwatantraColors.AlertRed,
            )
            StatusBadgePill(
                label = "STREAK ${streakDays}D • NEVER MISS 2x",
                accentColor = SwatantraColors.SafetyYellow,
            )
        }

        // Focus Sanctuary Countdown Card
        if (activeScheduleLabel != null) {
            StatusBadgePill(
                label = "SCHEDULE ACTIVE: ${activeScheduleLabel.uppercase()}",
                accentColor = SwatantraColors.SafetyYellow,
            )
        }
        SanctuaryCard(highlighted = session.active || session.strictLockbox) {
            val isStopwatchActive = session.active && session.timerMode == TimerMode.STOPWATCH
            val isStopwatchSelected = !session.active && chosenTimerMode == TimerMode.STOPWATCH
            val totalMs = if (session.active) session.totalMs.coerceAtLeast(1L) else chosenDurationMins * 60_000L
            val displayMs = when {
                isStopwatchActive -> session.stopwatchElapsedMs
                session.active -> session.remainingMs
                isStopwatchSelected -> 0L
                else -> chosenDurationMins * 60_000L
            }
            val mins = (displayMs / 60_000L).toInt()
            val secs = ((displayMs % 60_000L) / 1000L).toInt()
            val timeLabel = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
            val progress = when {
                isStopwatchActive -> ((session.stopwatchElapsedMs % 3_600_000L).toFloat() / 3_600_000f).coerceIn(0.03f, 1f)
                session.active -> (session.remainingMs.toFloat() / totalMs.toFloat())
                else -> 1f
            }

            FocusCountdownRing(
                progress = progress,
                timeLabel = timeLabel,
                modeTag = when {
                    session.active && session.isBreakPhase -> "RECOVERY BREAK"
                    session.active -> session.timerMode.label.uppercase()
                    else -> chosenTimerMode.label.uppercase()
                },
                subtitle = when {
                    session.active && session.isBreakPhase -> "Short recovery • Stretch & hydrate"
                    isStopwatchActive -> "Stopwatch • ${session.subject}"
                    session.active && session.strictLockbox -> "Strict Lockbox Active • Cannot Bypass"
                    session.active -> "Active Session • ${session.subject}"
                    strictLockbox -> "Strict Lockbox Armed • Tamper Guard ON"
                    else -> "Flexible Session • Urge Surf Active"
                },
                strictLocked = session.strictLockbox || strictLockbox,
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (!session.active) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TimerMode.entries.forEach { mode ->
                        val selected = chosenTimerMode == mode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_${mode.name.lowercase()}")
                                .clickable { chosenTimerModeName = mode.name },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, if (selected) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                        ) {
                            Text(
                                text = mode.label.uppercase(),
                                color = if (selected) SwatantraColors.TrueBlack else SwatantraColors.AshGray,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (chosenTimerMode != TimerMode.STOPWATCH) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.testTag("btn_dur_minus").clickable { chosenDurationMins = (chosenDurationMins - 5).coerceAtLeast(5) },
                            shape = RoundedCornerShape(10.dp),
                            color = SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                        ) {
                            Text("-5m", color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp))
                        }
                        presets.forEach { (minsOption, title) ->
                            val selected = chosenDurationMins == minsOption
                            Surface(
                                modifier = Modifier.clickable { chosenDurationMins = minsOption },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
                                border = BorderStroke(1.dp, if (selected) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = "${minsOption}m",
                                        color = if (selected) SwatantraColors.TrueBlack else SwatantraColors.CrispWhite,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Text(
                                        text = title,
                                        color = if (selected) SwatantraColors.TrueBlack.copy(alpha = 0.78f) else SwatantraColors.AshGray,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                        Surface(
                            modifier = Modifier.testTag("btn_dur_plus").clickable { chosenDurationMins = (chosenDurationMins + 5).coerceAtMost(240) },
                            shape = RoundedCornerShape(10.dp),
                            color = SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                        ) {
                            Text("+5m", color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp))
                        }
                    }
                } else {
                    Text(
                        text = "Stopwatch counts up continuously and logs every focused minute to your daily goal & subject stats.",
                        color = SwatantraColors.AshGray,
                        fontSize = 12.sp,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = subjectText,
                    onValueChange = { if (it.length <= 42) subjectText = it },
                    label = { Text("CURRENT MISSION / SUBJECT", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_mission_subject"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedLabelColor = SwatantraColors.SafetyYellow,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Strict Mode Lockbox", color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Blocks early exit, Settings uninstall & weakens limits until timer ends.", color = SwatantraColors.AshGray, fontSize = 11.sp)
                    }
                    Switch(
                        checked = strictLockbox,
                        onCheckedChange = { strictLockbox = it },
                        modifier = Modifier.testTag("switch_strict_lockbox"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SwatantraColors.TrueBlack,
                            checkedTrackColor = SwatantraColors.SafetyYellow,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HoldToCommitButton(
                    label = when {
                        chosenTimerMode == TimerMode.STOPWATCH && strictLockbox -> "ENGAGE LOCKBOX STOPWATCH (${chosenDurationMins}M)"
                        chosenTimerMode == TimerMode.STOPWATCH -> "START STOPWATCH SESSION"
                        strictLockbox -> "ENGAGE STRICT LOCKBOX (${chosenDurationMins}M)"
                        else -> "START FOCUS SESSION (${chosenDurationMins}M)"
                    },
                    modifier = Modifier.testTag("btn_engage_lockbox"),
                    sublabel = "HOLD 1.3s TO COMMIT INTENTIONALLY",
                    onCommit = {
                        onStartSession(chosenDurationMins, strictLockbox, chosenModeLabel, subjectText.trim(), audioMode, chosenTimerMode)
                    },
                )
                if (session.strictLockbox) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenGuardianUnlock,
                        modifier = Modifier.fillMaxWidth().testTag("btn_guardian_emergency_release"),
                        border = BorderStroke(1.dp, SwatantraColors.SafetyYellow.copy(alpha = 0.7f)),
                    ) {
                        Text("Guardian PIN / TOTP Emergency Release", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                if (session.strictLockbox) {
                    val lockMins = (session.lockboxRemainingMs / 60_000L).toInt()
                    val lockSecs = ((session.lockboxRemainingMs % 60_000L) / 1000L).toInt()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SwatantraColors.TrueBlack,
                        border = BorderStroke(1.dp, SwatantraColors.SafetyYellow.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "LOCKBOX COMMITTED: ${String.format(java.util.Locale.US, "%02d:%02d", lockMins, lockSecs)} LEFT",
                                color = SwatantraColors.SafetyYellow,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Distracting apps, Shorts/Reels, and Settings bypass remain locked until your monotonic timer finishes.",
                                color = SwatantraColors.AshGray,
                                fontSize = 11.sp,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenGuardianUnlock,
                                modifier = Modifier.fillMaxWidth().testTag("btn_guardian_emergency_release"),
                                border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                            ) {
                                Text("Guardian PIN / TOTP Emergency Release", color = SwatantraColors.CrispWhite, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    HoldToCommitButton(
                        label = "END SESSION EARLY",
                        modifier = Modifier.testTag("btn_end_session"),
                        sublabel = "HOLD 1.3s TO CONFIRM",
                        fillColor = SwatantraColors.AlertRed,
                        textColor = SwatantraColors.AlertRed,
                        onCommit = onStopNonStrictSession,
                    )
                }
            }
        }

        // Strict < 1 Hour Entertainment Cap Tile
        SanctuaryCard {
            val usedMins = (entertainmentUsedMs / 60_000L).toInt()
            val lockHeld = session.strictLockbox
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ENTERTAINMENT CAP (<1 HOUR)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (entertainmentCapMinutes == 0) "0 min • Hard Blocked" else "$entertainmentCapMinutes min / day ($usedMins min used)",
                        color = SwatantraColors.CrispWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = if (lockHeld) "Cap locked until Strict Lockbox ends." else "Tap to cycle 0 -> 15 -> 30 -> 45 min (strictly <60m).",
                        color = SwatantraColors.AshGray,
                        fontSize = 11.sp,
                    )
                }
                Button(
                    onClick = onCycleEntertainmentCap,
                    enabled = !lockHeld,
                    modifier = Modifier.testTag("btn_ent_cap"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.ElevatedTile,
                        contentColor = SwatantraColors.SafetyYellow,
                    ),
                    border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(if (lockHeld) "LOCKED" else "${entertainmentCapMinutes}m", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                }
            }
        }

        // Deep Work Offline Audio Card
        SanctuaryCard {
            Text("DEEP WORK ACOUSTIC MASKING (OFFLINE)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(6.dp))
            Text("Scientifically smooths environmental distractions during study sessions.", color = SwatantraColors.AshGray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AmbientSoundMode.entries.forEach { mode ->
                    val selected = audioMode == mode
                    Surface(
                        modifier = Modifier.clickable { onSelectAudioMode(mode) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
                        border = BorderStroke(1.dp, if (selected) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = mode.title,
                                color = if (selected) SwatantraColors.TrueBlack else SwatantraColors.CrispWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                            Text(
                                text = mode.subtitle,
                                color = if (selected) SwatantraColors.TrueBlack.copy(alpha = 0.72f) else SwatantraColors.AshGray,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
        }

        // Atomic Habits Implementation Intention Card
        SanctuaryCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("IF-THEN HABIT CONTRACT (ATOMIC HABITS)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(
                    text = if (editingHabit) "DONE" else "EDIT",
                    color = SwatantraColors.SafetyYellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .testTag("btn_habit_edit")
                        .clickable {
                            if (editingHabit) {
                                if (draftTrigger.isBlank() || draftAction.isBlank()) {
                                    habitError = "Both IF trigger and THEN action are required."
                                } else {
                                    habitError = ""
                                    onSaveHabitContract(draftTrigger, draftAction)
                                    editingHabit = false
                                }
                            } else {
                                habitError = ""
                                editingHabit = true
                            }
                        },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (!editingHabit) {
                Text("IF $habitTrigger,", color = SwatantraColors.CrispWhite, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(2.dp))
                Text("THEN $habitAction.", color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            } else {
                OutlinedTextField(
                    value = draftTrigger,
                    onValueChange = { draftTrigger = it; habitError = "" },
                    label = { Text("IF TRIGGER...") },
                    modifier = Modifier.fillMaxWidth().testTag("input_habit_if"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = draftAction,
                    onValueChange = { draftAction = it; habitError = "" },
                    label = { Text("THEN ACTION...") },
                    modifier = Modifier.fillMaxWidth().testTag("input_habit_then"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                if (habitError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(habitError, color = SwatantraColors.AlertRed, fontSize = 11.sp)
                }
            }
        }
    }
}
