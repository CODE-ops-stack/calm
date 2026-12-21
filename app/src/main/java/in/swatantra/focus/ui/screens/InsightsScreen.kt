package `in`.swatantra.focus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ledger.ParkedThought
import `in`.swatantra.focus.stats.ManagedAppInfo
import `in`.swatantra.focus.ui.components.GoalProgressBar
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.components.WeeklyFocusChart
import `in`.swatantra.focus.ui.theme.SwatantraColors

@Composable
fun InsightsScreen(
    minutesReclaimedTotal: Long,
    urgesSurfed: Int,
    urgesBypassed: Int,
    dnsAdultBlocks: Long,
    reelsIntercepted: Int,
    sessionsCompleted: Int,
    weeklyFocusMinutes: List<Pair<String, Int>>,
    usageStatsEnabled: Boolean,
    topUsedAppsToday: List<ManagedAppInfo>,
    parkedThoughts: List<ParkedThought>,
    todayFocusMinutes: Int = 0,
    dailyGoalMinutes: Int = 120,
    subjectFocusMinutes: Map<String, Int> = emptyMap(),
    onCycleDailyGoal: () -> Unit = {},
    onRequestUsageStats: () -> Unit,
    onAddThought: (String) -> Unit,
    onResolveThought: (Long) -> Unit,
) {
    var thoughtInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Attention Reclaimed Hero Grid
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "TIME RECLAIMED",
                value = if (minutesReclaimedTotal >= 60) "${minutesReclaimedTotal / 60}h ${minutesReclaimedTotal % 60}m" else "${minutesReclaimedTotal}m",
                sublabel = "$sessionsCompleted sessions won",
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "URGES SURFED",
                value = "$urgesSurfed",
                sublabel = "$urgesBypassed given in",
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "DNS SHIELD HITS",
                value = "$dnsAdultBlocks",
                sublabel = "Adult & DoH blocked",
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "REELS / SHORTS KILLED",
                value = "$reelsIntercepted",
                sublabel = "Dopamine loops stopped",
            )
        }

        // 1b. Daily Focus Goal Progress (Regain Parity)
        SanctuaryCard(highlighted = todayFocusMinutes >= dailyGoalMinutes) {
            val goalProgress = FocusSanctuaryStore.computeDailyGoalProgress(todayFocusMinutes, dailyGoalMinutes)
            val pct = (goalProgress * 100f).toInt()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("DAILY FOCUS GOAL", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("${todayFocusMinutes}m / ${dailyGoalMinutes}m  ($pct%)", color = SwatantraColors.CrispWhite, fontSize = 18.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                }
                Button(
                    onClick = onCycleDailyGoal,
                    modifier = Modifier.testTag("btn_cycle_daily_goal"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.ElevatedTile,
                        contentColor = SwatantraColors.SafetyYellow,
                    ),
                    border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("${dailyGoalMinutes}m", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            GoalProgressBar(
                progress = goalProgress,
                fillColor = if (todayFocusMinutes >= dailyGoalMinutes) SwatantraColors.SafeMint else SwatantraColors.SafetyYellow,
            )
        }

        // 2. 7-Day Focus Trend Chart
        SanctuaryCard {
            Text("7-DAY DEEP WORK MOMENTUM", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(10.dp))
            WeeklyFocusChart(days = weeklyFocusMinutes)
        }

        // 2b. Subject-Wise Focus Breakdown (Regain Parity)
        SanctuaryCard {
            Text("SUBJECT-WISE FOCUS BREAKDOWN", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(8.dp))
            if (subjectFocusMinutes.isEmpty()) {
                Text("Complete focus minutes to see subject-wise analytics here.", color = SwatantraColors.AshGray, fontSize = 12.sp)
            } else {
                val maxSubMins = (subjectFocusMinutes.values.maxOrNull() ?: 1).coerceAtLeast(1)
                subjectFocusMinutes.entries.sortedByDescending { it.value }.take(6).forEach { (sub, mins) ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(sub, color = SwatantraColors.CrispWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${mins}m", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        GoalProgressBar(progress = mins.toFloat() / maxSubMins.toFloat(), heightDp = 6)
                    }
                }
            }
        }

        // 3. Real Screen-Time Breakdown
        SanctuaryCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TODAY'S SCREEN TIME", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                if (!usageStatsEnabled) {
                    StatusBadgePill("PERMISSION NEEDED")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (!usageStatsEnabled) {
                Text("Grant Usage Access (with Prominent Disclosure) to view real daily screen time across apps.", color = SwatantraColors.AshGray, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRequestUsageStats,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("ENABLE SCREEN-TIME INSIGHTS", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            } else {
                val activeApps = topUsedAppsToday.filter { it.todayForegroundMs >= 30_000L }.take(8)
                if (activeApps.isEmpty()) {
                    Text("No significant app foreground activity recorded yet today.", color = SwatantraColors.AshGray, fontSize = 12.sp)
                } else {
                    activeApps.forEach { app ->
                        val mins = (app.todayForegroundMs / 60_000L).toInt().coerceAtLeast(1)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(app.label, color = SwatantraColors.CrispWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("${mins}m • ${app.bucket.label}", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        // 4. Indistractable Thought Parking Lot
        SanctuaryCard(highlighted = true) {
            Text("THOUGHT PARKING LOT (INDISTRACTABLE)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Park random thoughts or lookup urges here so you finish your session before chasing them.", color = SwatantraColors.AshGray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = thoughtInput,
                    onValueChange = { thoughtInput = it },
                    placeholder = { Text("Park an urge/task for later...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("input_park_thought"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Button(
                    onClick = {
                        onAddThought(thoughtInput)
                        thoughtInput = ""
                    },
                    modifier = Modifier.testTag("btn_park_thought"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("PARK", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }

            if (parkedThoughts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                parkedThoughts.forEach { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = SwatantraColors.TrueBlack,
                        border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(item.triggerTag.uppercase(), color = SwatantraColors.SafetyYellow, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                Text(item.note, color = SwatantraColors.CrispWhite, fontSize = 13.sp)
                            }
                            Text(
                                text = "RESOLVE",
                                color = SwatantraColors.SafeMint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onResolveThought(item.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    modifier: Modifier,
    label: String,
    value: String,
    sublabel: String,
) {
    SanctuaryCard(modifier = modifier) {
        Text(label, color = SwatantraColors.SafetyYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Spacer(modifier = Modifier.height(6.dp))
        Text(value, color = SwatantraColors.CrispWhite, fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
        Spacer(modifier = Modifier.height(2.dp))
        Text(sublabel, color = SwatantraColors.AshGray, fontSize = 11.sp)
    }
}
