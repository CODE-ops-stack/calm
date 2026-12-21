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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import `in`.swatantra.focus.classifier.AppBucket
import `in`.swatantra.focus.ledger.FocusSchedule
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.stats.ManagedAppInfo
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.theme.SwatantraColors

@Composable
fun ShieldsScreen(
    strictLocked: Boolean,
    adultShieldOn: Boolean,
    vpnActive: Boolean,
    dnsBlocksCount: Long,
    accessibilityActive: Boolean,
    usageStatsActive: Boolean,
    ytShortsBlocked: Boolean,
    igReelsBlocked: Boolean,
    fbReelsBlocked: Boolean,
    snapSpotlightBlocked: Boolean,
    lectureImmunityOn: Boolean,
    strictUninstallGuardOn: Boolean,
    customDomains: Set<String>,
    apps: List<ManagedAppInfo>,
    blockedPackages: Set<String>,
    perAppLimits: Map<String, Int>,
    focusSchedules: List<FocusSchedule> = emptyList(),
    ytStudyModeOn: Boolean = false,
    ytAllowedChannels: Set<String> = emptySet(),
    onToggleAdultShield: (Boolean) -> Unit,
    onRequestVpn: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestUsageStats: () -> Unit,
    onToggleYtShorts: (Boolean) -> Unit,
    onToggleIgReels: (Boolean) -> Unit,
    onToggleFbReels: (Boolean) -> Unit,
    onToggleSnapSpotlight: (Boolean) -> Unit,
    onToggleLectureImmunity: (Boolean) -> Unit,
    onToggleUninstallGuard: (Boolean) -> Unit,
    onAddCustomDomain: (String) -> Unit,
    onRemoveCustomDomain: (String) -> Unit,
    onTogglePackageBlocked: (String, Boolean) -> Unit,
    onCyclePerAppLimit: (String, Int) -> Unit,
    onToggleFocusSchedule: (Long, Boolean) -> Unit = { _, _ -> },
    onAddFocusSchedule: (String, Int, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onRemoveFocusSchedule: (Long) -> Unit = {},
    onToggleYtStudyMode: (Boolean) -> Unit = {},
    onAddYtChannel: (String) -> Unit = {},
    onRemoveYtChannel: (String) -> Unit = {},
) {
    var domainInput by remember { mutableStateOf("") }
    var channelInput by remember { mutableStateOf("") }
    var schedLabel by remember { mutableStateOf("") }
    var schedStartHour by remember { mutableStateOf("20") }
    var schedEndHour by remember { mutableStateOf("22") }
    var searchApp by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf<AppBucket?>(null) }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. 24x7 Adult Content DNS Firewall
        SanctuaryCard(highlighted = adultShieldOn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("24x7 ADULT CONTENT FIREWALL", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Strict Adult Domain & DoH Guard", color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = if (vpnActive) "VPN Running ($dnsBlocksCount blocked) • family.adguard-dns.com" else "Enable local DNS VPN for full network protection.",
                        color = SwatantraColors.AshGray,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = adultShieldOn,
                    enabled = !strictLocked,
                    onCheckedChange = onToggleAdultShield,
                    modifier = Modifier.testTag("switch_adult_shield"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SwatantraColors.TrueBlack,
                        checkedTrackColor = SwatantraColors.SafetyYellow,
                    ),
                )
            }

            if (adultShieldOn && !vpnActive) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRequestVpn,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("ACTIVATE ON-DEVICE FAMILY DNS VPN", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    placeholder = { Text("Block website (e.g. reddit.com)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("input_block_domain"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Button(
                    onClick = {
                        onAddCustomDomain(domainInput)
                        domainInput = ""
                    },
                    modifier = Modifier.testTag("btn_block_domain"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("BLOCK", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }
            if (customDomains.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    customDomains.forEach { dom ->
                        Surface(
                            modifier = Modifier.clickable(enabled = !strictLocked) { onRemoveCustomDomain(dom) },
                            shape = RoundedCornerShape(999.dp),
                            color = SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                        ) {
                            Text(
                                text = if (strictLocked) dom else "$dom  ✕",
                                color = SwatantraColors.CrispWhite,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. Permission Health Matrix
        SanctuaryCard {
            Text("PLAY-COMPLIANT GUARD SERVICES", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(8.dp))
            ShieldStatusRow("Accessibility Guard", accessibilityActive, "ARM", onRequestAccessibility)
            Spacer(modifier = Modifier.height(6.dp))
            ShieldStatusRow("Usage Access Stats", usageStatsActive, "GRANT", onRequestUsageStats)
            Spacer(modifier = Modifier.height(6.dp))
            ShieldStatusRow("Local DNS Firewall", vpnActive, "START", onRequestVpn)
        }

        // 3. Surgical Short-Form Blocker + Lecture Immunity (Beat Regain)
        SanctuaryCard {
            Text("SHORT-FORM DOPAMINE CUTOFF", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(6.dp))
            ToggleRow("Block YouTube Shorts", "Kills vertical reels while preserving study lectures", ytShortsBlocked, !strictLocked, onToggleYtShorts)
            ToggleRow("Block Instagram Reels", "Kills Reels viewer while keeping Direct Messages", igReelsBlocked, !strictLocked, onToggleIgReels)
            ToggleRow("Block Facebook Reels", "Stops Facebook short video scrolling", fbReelsBlocked, !strictLocked, onToggleFbReels)
            ToggleRow("Block Snapchat Spotlight", "Blocks Spotlight feed loop", snapSpotlightBlocked, !strictLocked, onToggleSnapSpotlight)
            ToggleRow("Lecture-Mode Immunity", "Auto-detects >=35% player or study keywords", lectureImmunityOn, true, onToggleLectureImmunity)
            ToggleRow("Strict Uninstall & Settings Guard", "Protects active Lockboxes in Android Settings", strictUninstallGuardOn, !strictLocked, onToggleUninstallGuard)
        }

        // 3b. YouTube Study Mode (Regain-Parity Channel Whitelist)
        SanctuaryCard(highlighted = ytStudyModeOn) {
            Text("YOUTUBE STUDY MODE (CHANNEL WHITELIST)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(4.dp))
            ToggleRow(
                "Focus-Only YouTube Feed",
                "Allows whitelisted study channels & lectures; blocks distracting home/trending feed",
                ytStudyModeOn,
                !strictLocked,
                onToggleYtStudyMode,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = channelInput,
                    onValueChange = { channelInput = it },
                    placeholder = { Text("Allow channel (e.g. Physics Wallah)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("input_yt_channel"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Button(
                    onClick = {
                        onAddYtChannel(channelInput)
                        channelInput = ""
                    },
                    modifier = Modifier.testTag("btn_add_yt_channel"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("ALLOW", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }
            if (ytAllowedChannels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ytAllowedChannels.sorted().forEach { ch ->
                        Surface(
                            modifier = Modifier.clickable(enabled = !strictLocked) { onRemoveYtChannel(ch) },
                            shape = RoundedCornerShape(999.dp),
                            color = SwatantraColors.ElevatedTile,
                            border = BorderStroke(1.dp, SwatantraColors.SafetyYellow.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = if (strictLocked) ch else "$ch  ✕",
                                color = SwatantraColors.CrispWhite,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // 3c. Automated Focus Schedules (Morning / Evening / Bedtime)
        SanctuaryCard {
            Text("SMART FOCUS SCHEDULES (DAILY)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Automatically locks distracting apps during your chosen daily routines (supports overnight bedtime blocks).", color = SwatantraColors.AshGray, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))
            focusSchedules.forEach { sched ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(sched.label, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "${FocusSanctuaryStore.formatScheduleTime(sched.startHour, sched.startMinute)} – ${FocusSanctuaryStore.formatScheduleTime(sched.endHour, sched.endMinute)} • Every day",
                            color = SwatantraColors.SafetyYellow,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!strictLocked && sched.id > 3L) {
                            Text(
                                "✕",
                                color = SwatantraColors.AshGray,
                                fontSize = 14.sp,
                                modifier = Modifier.clickable { onRemoveFocusSchedule(sched.id) }.padding(horizontal = 4.dp),
                            )
                        }
                        Switch(
                            checked = sched.enabled,
                            enabled = !strictLocked || !sched.enabled,
                            onCheckedChange = { onToggleFocusSchedule(sched.id, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SwatantraColors.TrueBlack,
                                checkedTrackColor = SwatantraColors.SafetyYellow,
                            ),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = schedLabel,
                    onValueChange = { if (it.length <= 24) schedLabel = it },
                    placeholder = { Text("Label", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                OutlinedTextField(
                    value = schedStartHour,
                    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) schedStartHour = it },
                    placeholder = { Text("HH", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(0.65f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                OutlinedTextField(
                    value = schedEndHour,
                    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) schedEndHour = it },
                    placeholder = { Text("HH", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(0.65f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwatantraColors.SafetyYellow,
                        unfocusedBorderColor = SwatantraColors.HairlineBorder,
                        focusedTextColor = SwatantraColors.CrispWhite,
                        unfocusedTextColor = SwatantraColors.CrispWhite,
                    ),
                )
                Button(
                    onClick = {
                        val sH = schedStartHour.toIntOrNull()?.coerceIn(0, 23) ?: 20
                        val eH = schedEndHour.toIntOrNull()?.coerceIn(0, 23) ?: 22
                        onAddFocusSchedule(schedLabel.ifBlank { "Study Block" }, sH, 0, eH, 0)
                        schedLabel = ""
                    },
                    modifier = Modifier.testTag("btn_add_schedule"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SwatantraColors.SafetyYellow,
                        contentColor = SwatantraColors.TrueBlack,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("ADD", fontWeight = FontWeight.Black, fontSize = 11.sp)
                }
            }
        }

        // 4. App Blocker & Daily Per-App Caps
        SanctuaryCard {
            Text("APP BLOCKER & DAILY CAPS", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = searchApp,
                onValueChange = { searchApp = it },
                placeholder = { Text("Filter installed apps...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("input_filter_apps"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SwatantraColors.SafetyYellow,
                    unfocusedBorderColor = SwatantraColors.HairlineBorder,
                    focusedTextColor = SwatantraColors.CrispWhite,
                    unfocusedTextColor = SwatantraColors.CrispWhite,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChipPill("ALL", selectedFilter == null) { selectedFilter = null }
                AppBucket.entries.forEach { bucket ->
                    FilterChipPill(bucket.label.uppercase(), selectedFilter == bucket) { selectedFilter = bucket }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            val filteredApps = apps.filter { app ->
                (selectedFilter == null || app.bucket == selectedFilter) &&
                    (searchApp.isBlank() || app.label.contains(searchApp, ignoreCase = true) || app.packageName.contains(searchApp, ignoreCase = true))
            }.take(35)

            if (filteredApps.isEmpty()) {
                Text("No matching launchable apps found.", color = SwatantraColors.AshGray, fontSize = 12.sp)
            } else {
                filteredApps.forEach { app ->
                    val isBlocked = app.packageName in blockedPackages
                    val capMins = perAppLimits[app.packageName] ?: 0
                    val todayMins = (app.todayForegroundMs / 60_000L).toInt()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(app.label, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${app.bucket.label} • ${todayMins}m today", color = SwatantraColors.AshGray, fontSize = 11.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.clickable { onCyclePerAppLimit(app.packageName, capMins) },
                                shape = RoundedCornerShape(8.dp),
                                color = SwatantraColors.ElevatedTile,
                                border = BorderStroke(1.dp, if (capMins > 0) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                            ) {
                                Text(
                                    text = if (capMins > 0) "${capMins}m/d" else "NO CAP",
                                    color = if (capMins > 0) SwatantraColors.SafetyYellow else SwatantraColors.AshGray,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                            Switch(
                                checked = isBlocked,
                                enabled = !strictLocked || !isBlocked,
                                onCheckedChange = { onTogglePackageBlocked(app.packageName, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SwatantraColors.TrueBlack,
                                    checkedTrackColor = SwatantraColors.SafetyYellow,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldStatusRow(title: String, ok: Boolean, cta: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = SwatantraColors.CrispWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (ok) {
            StatusBadgePill("ACTIVE", SwatantraColors.SafeMint)
        } else {
            Surface(
                modifier = Modifier.clickable { onClick() },
                shape = RoundedCornerShape(8.dp),
                color = SwatantraColors.SafetyYellow,
            ) {
                Text(cta, color = SwatantraColors.TrueBlack, fontSize = 11.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    canDisable: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = SwatantraColors.AshGray, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            enabled = canDisable || !checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SwatantraColors.TrueBlack,
                checkedTrackColor = SwatantraColors.SafetyYellow,
            ),
        )
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = RoundedCornerShape(999.dp),
        color = if (selected) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
        border = BorderStroke(1.dp, if (selected) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
    ) {
        Text(
            text = label,
            color = if (selected) SwatantraColors.TrueBlack else SwatantraColors.AshGray,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
