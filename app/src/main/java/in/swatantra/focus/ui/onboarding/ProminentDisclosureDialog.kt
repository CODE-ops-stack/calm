package `in`.swatantra.focus.ui.onboarding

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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import `in`.swatantra.focus.ui.theme.SwatantraColors

enum class DisclosureType(
    val title: String,
    val badge: String,
    val whatIsCollected: String,
    val whyNeeded: String,
    val privacyPromise: String,
    val ctaText: String,
) {
    ACCESSIBILITY(
        title = "Accessibility Guard Disclosure",
        badge = "CORE BLOCKER & STRICT GUARD",
        whatIsCollected = "Reads only the active foreground app package name, active browser URL bar address, and short-form video player feed containers (YouTube Shorts, Instagram Reels, Facebook Reels, Snapchat Spotlight).",
        whyNeeded = "Required by Android to close distracting short-form feeds while keeping study lectures open, block adult browser pages, display the Urge Surfing Intervention when opening locked apps, and guard against impulse uninstall while your Strict Lockbox or Guardian Lock is active.",
        privacyPromise = "100% On-Device: Swatantra NEVER logs keystrokes, NEVER reads personal DMs or passwords, and NEVER uploads screen activity off your phone.",
        ctaText = "I Agree & Enable Service",
    ),
    USAGE_STATS(
        title = "Usage Access Permission Disclosure",
        badge = "APP LIMITS & INSIGHTS",
        whatIsCollected = "Queries aggregate daily app foreground durations stored by Android on your device.",
        whyNeeded = "Enforces your chosen Entertainment Budget (< 1 hour daily cap), per-app daily limits, and displays accurate Hours Reclaimed & screen-time breakdowns in Insights.",
        privacyPromise = "All statistics remain locally inside Swatantra's encrypted Device-Protected storage and are never shared with third parties.",
        ctaText = "I Agree & Grant Usage Access",
    ),
    VPN_SHIELD(
        title = "Local DNS Firewall Disclosure",
        badge = "ON-DEVICE ADULT SHIELD",
        whatIsCollected = "Intercepts ONLY DNS domain lookup requests locally on-device using Android VpnService.",
        whyNeeded = "Routes DNS lookups through family.adguard-dns.com and sinks known adult/NSFW domains locally with zero slowdown to regular browsing.",
        privacyPromise = "Swatantra operates purely on-device with zero remote proxy servers, zero traffic logging, and zero monetization.",
        ctaText = "I Agree & Activate DNS Shield",
    ),
    DEVICE_ADMIN(
        title = "Optional Tamper Lock Disclosure",
        badge = "STRICT GUARDIAN PROTECTION",
        whatIsCollected = "Uses Android Device Administrator strictly to discourage impulsive one-tap app removal during an active Strict Lockbox or Guardian session.",
        whyNeeded = "Completely optional. When active, Android prevents casual uninstall until your timer expires or Guardian PIN verifies deactivation. You can disable this anytime when no Lockbox is running.",
        privacyPromise = "Zero-Harm Guarantee: Swatantra NEVER requests or uses wipe-data or reset-password privileges.",
        ctaText = "I Agree & Enable Optional Guard",
    ),
}

/**
 * Google Play Policy compliant Prominent Disclosure dialog shown prior to any system permission request.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProminentDisclosureDialog(
    type: DisclosureType,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Dialog(onDismissRequest = onDecline) {
        Surface(
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            shape = RoundedCornerShape(18.dp),
            color = SwatantraColors.GraphiteCard,
            border = BorderStroke(1.5.dp, SwatantraColors.SafetyYellow),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    text = type.badge,
                    color = SwatantraColors.SafetyYellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = type.title,
                    color = SwatantraColors.CrispWhite,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(14.dp))

                Text("WHAT DATA IS ACCESSED", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(type.whatIsCollected, color = SwatantraColors.CrispWhite, fontSize = 13.sp, lineHeight = 18.sp)

                Spacer(modifier = Modifier.height(10.dp))
                Text("WHY IT IS REQUIRED", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(type.whyNeeded, color = SwatantraColors.AshGray, fontSize = 13.sp, lineHeight = 18.sp)

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SwatantraColors.TrueBlack,
                    border = BorderStroke(1.dp, SwatantraColors.SafeMint.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = type.privacyPromise,
                        color = SwatantraColors.SafeMint,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_disclosure_accept"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SwatantraColors.SafetyYellow,
                            contentColor = SwatantraColors.TrueBlack,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(type.ctaText, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier.fillMaxWidth().height(44.dp).testTag("btn_disclosure_decline"),
                        border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Not Now", color = SwatantraColors.AshGray, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
