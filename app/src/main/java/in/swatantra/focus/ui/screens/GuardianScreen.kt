package `in`.swatantra.focus.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
fun GuardianScreen(
    persona: FocusPersona,
    hasGuardianPin: Boolean,
    isStrictLockActive: Boolean,
    isDeviceAdminActive: Boolean,
    isDeviceOwnerActive: Boolean,
    onSwitchPersona: (FocusPersona) -> Unit,
    onOpenGuardianSetup: () -> Unit,
    onOpenGuardianUnlock: () -> Unit,
    onToggleOptionalDeviceAdmin: () -> Unit,
    onOpenPlayStoreUpdates: () -> Unit,
    onReviewOnboarding: () -> Unit,
) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Persona & Guardian Accountability
        SanctuaryCard(highlighted = hasGuardianPin) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("DISCIPLINE & GUARDIAN MODE", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                StatusBadgePill(if (persona == FocusPersona.GUARDIAN_LOCK) "GUARDIAN MODE" else "SELF-FOCUS")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (hasGuardianPin) "Offline 6-digit PIN + RFC 6238 Authenticator TOTP + Recovery Key active." else "Configure an optional Guardian / Accountability Partner PIN & TOTP lock.",
                color = SwatantraColors.AshGray,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onSwitchPersona(FocusPersona.SELF_FOCUS) },
                    enabled = !isStrictLockActive,
                    modifier = Modifier.weight(1f).testTag("btn_persona_self"),
                    border = BorderStroke(1.dp, if (persona == FocusPersona.SELF_FOCUS) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                ) {
                    Text("Self-Focus", color = SwatantraColors.CrispWhite, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { onSwitchPersona(FocusPersona.GUARDIAN_LOCK) },
                    enabled = !isStrictLockActive || hasGuardianPin,
                    modifier = Modifier.weight(1f).testTag("btn_persona_guardian"),
                    border = BorderStroke(1.dp, if (persona == FocusPersona.GUARDIAN_LOCK) SwatantraColors.SafetyYellow else SwatantraColors.HairlineBorder),
                ) {
                    Text("Guardian Lock", color = SwatantraColors.CrispWhite, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = if (hasGuardianPin && isStrictLockActive) onOpenGuardianUnlock else onOpenGuardianSetup,
                enabled = !(isStrictLockActive && !hasGuardianPin),
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("btn_guardian_primary"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SwatantraColors.SafetyYellow,
                    contentColor = SwatantraColors.TrueBlack,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = when {
                        hasGuardianPin && isStrictLockActive -> "VERIFY GUARDIAN PIN / TOTP TO UNLOCK"
                        hasGuardianPin -> "ROTATE GUARDIAN PIN & TOTP KEY"
                        else -> "SET UP GUARDIAN PIN & RECOVERY KEY"
                    },
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp,
                )
            }
            if (isStrictLockActive && !hasGuardianPin) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Self-Focus Lockbox currently active. Wait for timer to finish before configuring Guardian Lock.", color = SwatantraColors.AshGray, fontSize = 11.sp)
            }
        }

        // 2. Optional Device Admin Anti-Uninstall Layer
        SanctuaryCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("OPTIONAL TAMPER PROTECTION", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                StatusBadgePill(
                    label = when {
                        isDeviceOwnerActive -> "DEVICE OWNER"
                        isDeviceAdminActive -> "ADMIN ACTIVE"
                        else -> "OPTIONAL OFF"
                    },
                    accentColor = if (isDeviceAdminActive || isDeviceOwnerActive) SwatantraColors.SafeMint else SwatantraColors.AshGray,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Combines with Accessibility Settings Guard to stop impulsive one-tap uninstalls during Strict Lockboxes. Zero wipe-data privileges ever used.",
                color = SwatantraColors.AshGray,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onToggleOptionalDeviceAdmin,
                enabled = !isStrictLockActive,
                modifier = Modifier.fillMaxWidth().testTag("btn_toggle_device_admin"),
                border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
            ) {
                Text(
                    text = if (isDeviceAdminActive) "DEACTIVATE DEVICE ADMIN" else "ENABLE OPTIONAL DEVICE ADMIN GUARD",
                    color = SwatantraColors.SafetyYellow,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
        }

        // 3. Play Store Compliance & App Controls
        SanctuaryCard {
            Text("ZERO-HARM & PLAY STORE COMPLIANCE", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "• 100% On-Device Privacy (zero remote telemetry or ad SDKs)\n• No QUERY_ALL_PACKAGES or sideloaded OTA installers\n• Strict Lockbox cleanly releases when timer ends or Guardian verifies PIN/TOTP",
                color = SwatantraColors.AshGray,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onReviewOnboarding,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                ) {
                    Text("Setup Guide", color = SwatantraColors.CrispWhite, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenPlayStoreUpdates,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
                ) {
                    Text("Play Store Updates", color = SwatantraColors.SafetyYellow, fontSize = 12.sp)
                }
            }
        }
    }
}
