package `in`.swatantra.focus.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import `in`.swatantra.focus.ledger.FocusPersona
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.theme.SwatantraColors

@Composable
fun OnboardingScreen(
    selectedPersona: FocusPersona,
    vpnEnabled: Boolean,
    accessibilityEnabled: Boolean,
    usageStatsEnabled: Boolean,
    onSelectPersona: (FocusPersona) -> Unit,
    onRequestVpn: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestUsageStats: () -> Unit,
    onOpenGuardianSetup: () -> Unit,
    onFinishOnboarding: () -> Unit,
) {
    var step by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SwatantraColors.TrueBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        StatusBadgePill("SWATANTRA FOCUS OS • INDISTRACTABLE PROTOCOL")
        Spacer(modifier = Modifier.height(14.dp))

        if (step == 0) {
            Text(
                text = "Reclaim Your Mind.\nOutlast Every Urge.",
                color = SwatantraColors.CrispWhite,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 34.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Built on Indistractable, Atomic Habits, Deep Work & Dopamine Nation — no noisy colors, zero tracking, surgical focus.",
                color = SwatantraColors.AshGray,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )

            Spacer(modifier = Modifier.height(20.dp))

            SanctuaryCard(highlighted = true) {
                Text("WHAT MAKES SWATANTRA DIFFERENT", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.height(10.dp))
                FeatureLine("Lecture-Mode Immunity", "Keeps YouTube/PW/Edtech lectures open while killing Shorts, Reels & Spotlight feeds.")
                Spacer(modifier = Modifier.height(8.dp))
                FeatureLine("Urge Surfing & Thought Park", "Guides you through the 90-second dopamine wave instead of shame-locking.")
                Spacer(modifier = Modifier.height(8.dp))
                FeatureLine("24x7 Adult DNS Firewall", "Local on-device family.adguard-dns.com filtering works without root or ADB.")
                Spacer(modifier = Modifier.height(8.dp))
                FeatureLine("Strict Timer Lockbox", "Tamper-proof monotonic clock & Settings Guard stops impulsive uninstallation.")
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text("CHOOSE YOUR DISCIPLINE MODE", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(10.dp))

            PersonaChoiceCard(
                title = "Self-Focus Warrior",
                subtitle = "Strict timed Focus Lockboxes, <1h entertainment caps & Urge Surfing. Fast start.",
                selected = selectedPersona == FocusPersona.SELF_FOCUS,
                modifier = Modifier.testTag("card_persona_self"),
                onClick = { onSelectPersona(FocusPersona.SELF_FOCUS) },
            )
            Spacer(modifier = Modifier.height(10.dp))
            PersonaChoiceCard(
                title = "Guardian / Parent Lock Mode",
                subtitle = "Add an offline 6-digit Guardian PIN + Google Authenticator TOTP for unbreakable unlock accountability.",
                selected = selectedPersona == FocusPersona.GUARDIAN_LOCK,
                modifier = Modifier.testTag("card_persona_guardian"),
                onClick = { onSelectPersona(FocusPersona.GUARDIAN_LOCK) },
            )

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { step = 1 },
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("btn_continue_shield_setup"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SwatantraColors.SafetyYellow,
                    contentColor = SwatantraColors.TrueBlack,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("CONTINUE TO SHIELD SETUP", fontWeight = FontWeight.Black, fontSize = 14.sp)
            }
        } else {
            Text(
                text = "Arm Your Shields",
                color = SwatantraColors.CrispWhite,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Each permission shows a transparent disclosure first and runs 100% locally on your device.",
                color = SwatantraColors.AshGray,
                fontSize = 13.sp,
            )

            Spacer(modifier = Modifier.height(18.dp))

            PermissionSetupRow(
                title = "1. Adult & Site DNS Shield",
                description = "Blocks adult websites & unfiltered DNS bypasses across all browsers via family.adguard-dns.com.",
                granted = vpnEnabled,
                cta = "ARM DNS SHIELD",
                onClick = onRequestVpn,
            )
            Spacer(modifier = Modifier.height(12.dp))
            PermissionSetupRow(
                title = "2. Shorts, Reels & Strict Lock Guard",
                description = "Stops Shorts/Reels/Spotlight, triggers Urge Surfing, and protects active Lockboxes in Settings.",
                granted = accessibilityEnabled,
                cta = "ENABLE GUARD",
                onClick = onRequestAccessibility,
            )
            Spacer(modifier = Modifier.height(12.dp))
            PermissionSetupRow(
                title = "3. App Time Caps & Insights",
                description = "Tracks daily time per app cleanly to enforce <1h caps and measure hours reclaimed.",
                granted = usageStatsEnabled,
                cta = "GRANT USAGE ACCESS",
                onClick = onRequestUsageStats,
            )

            if (selectedPersona == FocusPersona.GUARDIAN_LOCK) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenGuardianSetup,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_onboarding_guardian_setup"),
                    border = BorderStroke(1.5.dp, SwatantraColors.SafetyYellow),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("CONFIGURE GUARDIAN PIN & TOTP", color = SwatantraColors.SafetyYellow, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onFinishOnboarding,
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("btn_enter_sanctuary"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SwatantraColors.SafetyYellow,
                    contentColor = SwatantraColors.TrueBlack,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("ENTER FOCUS SANCTUARY", fontWeight = FontWeight.Black, fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { step = 0 },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Back", color = SwatantraColors.AshGray)
            }
        }
    }
}

@Composable
private fun FeatureLine(title: String, detail: String) {
    Column {
        Text(title, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(detail, color = SwatantraColors.AshGray, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun PersonaChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        color = if (selected) SwatantraColors.ElevatedTile else SwatantraColors.GraphiteCard,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(title, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (selected) StatusBadgePill("SELECTED")
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(subtitle, color = SwatantraColors.AshGray, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun PermissionSetupRow(
    title: String,
    description: String,
    granted: Boolean,
    cta: String,
    onClick: () -> Unit,
) {
    SanctuaryCard(highlighted = granted) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = SwatantraColors.CrispWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            StatusBadgePill(
                label = if (granted) "ACTIVE" else "NEEDED",
                accentColor = if (granted) SwatantraColors.SafeMint else SwatantraColors.SafetyYellow,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(description, color = SwatantraColors.AshGray, fontSize = 12.sp, lineHeight = 17.sp)
        if (!granted) {
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().height(42.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SwatantraColors.SafetyYellow,
                    contentColor = SwatantraColors.TrueBlack,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(cta, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
            }
        }
    }
}
