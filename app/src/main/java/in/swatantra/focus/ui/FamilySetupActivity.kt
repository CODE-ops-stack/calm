package `in`.swatantra.focus.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.swatantra.focus.dpc.ParentTotpAuthenticator
import `in`.swatantra.focus.ledger.FocusPersona
import `in`.swatantra.focus.ledger.FocusSanctuaryStore
import `in`.swatantra.focus.ui.components.SanctuaryCard
import `in`.swatantra.focus.ui.components.StatusBadgePill
import `in`.swatantra.focus.ui.theme.SwatantraColors
import `in`.swatantra.focus.ui.theme.SwatantraTheme

/**
 * Play-Compliant Guardian / Parent PIN, RFC 6238 Authenticator TOTP & Recovery Setup Activity.
 * Preserves offline SHA-256 PIN + TOTP crypto in Device-Protected storage cleanly.
 */
class FamilySetupActivity : ComponentActivity() {

    companion object {
        private const val KEY_SAVED_TOTP = "saved_totp_secret"
        private const val KEY_SAVED_RECOVERY = "saved_recovery_key"
    }

    private lateinit var generatedTotpSecret: String
    private lateinit var generatedRecoveryKey: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        generatedTotpSecret = savedInstanceState?.getString(KEY_SAVED_TOTP)
            ?: ParentTotpAuthenticator.generateBase32Secret()
        generatedRecoveryKey = savedInstanceState?.getString(KEY_SAVED_RECOVERY)
            ?: ParentTotpAuthenticator.generateRecoveryKey()

        val deContext = createDeviceProtectedStorageContext()
        val store = FocusSanctuaryStore(deContext)

        setContent {
            SwatantraTheme {
                GuardianSetupScreen(
                    totpSecret = generatedTotpSecret,
                    recoveryKey = generatedRecoveryKey,
                    onCopySecret = { label, value ->
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                        Toast.makeText(this, "$label copied", Toast.LENGTH_SHORT).show()
                    },
                    onSaveCredentials = { pin, confirmPin ->
                        if (pin.length != 6 || !pin.all { it.isDigit() }) {
                            "PIN must be exactly 6 numeric digits."
                        } else if (pin != confirmPin) {
                            "PIN entries do not match."
                        } else {
                            val pinHash = ParentTotpAuthenticator.sha256Hex(pin)
                            val recoveryHash = ParentTotpAuthenticator.sha256Hex(
                                ParentTotpAuthenticator.normalizeRecoveryKey(generatedRecoveryKey),
                            )
                            deContext.getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
                                .edit()
                                .putString("family_pin_sha256", pinHash)
                                .putString("parent_totp_secret", generatedTotpSecret)
                                .putString("parent_recovery_sha256", recoveryHash)
                                .commit()
                            store.setPersona(FocusPersona.GUARDIAN_LOCK)
                            Toast.makeText(this, "Guardian Accountability Locked", Toast.LENGTH_SHORT).show()
                            finish()
                            ""
                        }
                    },
                    onCancel = { finish() },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::generatedTotpSecret.isInitialized) outState.putString(KEY_SAVED_TOTP, generatedTotpSecret)
        if (::generatedRecoveryKey.isInitialized) outState.putString(KEY_SAVED_RECOVERY, generatedRecoveryKey)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GuardianSetupScreen(
    totpSecret: String,
    recoveryKey: String,
    onCopySecret: (String, String) -> Unit,
    onSaveCredentials: (String, String) -> String,
    onCancel: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }
    val confirmFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .background(SwatantraColors.TrueBlack)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StatusBadgePill("OFFLINE ZERO-SERVER CRYPTO")
        Text(
            text = "Guardian / Parent Accountability Lock",
            color = SwatantraColors.CrispWhite,
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
        )
        Text(
            text = "Set a 6-digit Guardian PIN and save your Authenticator & Recovery keys on a trusted accountability device.",
            color = SwatantraColors.AshGray,
            fontSize = 13.sp,
        )

        SanctuaryCard(highlighted = true) {
            Text("STEP 1 • GOOGLE AUTHENTICATOR KEY (TOTP)", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(6.dp))
            Text(totpSecret, color = SwatantraColors.CrispWhite, fontSize = 20.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, modifier = Modifier.testTag("totp_secret_text"))
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onCopySecret("TOTP Key", totpSecret) },
                border = BorderStroke(1.dp, SwatantraColors.SafetyYellow),
            ) {
                Text("COPY AUTHENTICATOR SECRET", color = SwatantraColors.SafetyYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        SanctuaryCard {
            Text("STEP 2 • OFFLINE EMERGENCY RECOVERY KEY", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(6.dp))
            Text(recoveryKey, color = SwatantraColors.CrispWhite, fontSize = 17.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, modifier = Modifier.testTag("recovery_key_text"))
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onCopySecret("Recovery Key", recoveryKey) },
                border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
            ) {
                Text("COPY RECOVERY KEY", color = SwatantraColors.CrispWhite, fontSize = 12.sp)
            }
        }

        SanctuaryCard {
            Text("STEP 3 • SET 6-DIGIT GUARDIAN PIN", color = SwatantraColors.SafetyYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
                label = { Text("Enter 6-Digit PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { confirmFocusRequester.requestFocus() },
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("input_guardian_pin"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SwatantraColors.SafetyYellow,
                    unfocusedBorderColor = SwatantraColors.HairlineBorder,
                    focusedTextColor = SwatantraColors.CrispWhite,
                    unfocusedTextColor = SwatantraColors.CrispWhite,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = confirmPin,
                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                label = { Text("Confirm 6-Digit PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() },
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(confirmFocusRequester).testTag("input_guardian_confirm_pin"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SwatantraColors.SafetyYellow,
                    unfocusedBorderColor = SwatantraColors.HairlineBorder,
                    focusedTextColor = SwatantraColors.CrispWhite,
                    unfocusedTextColor = SwatantraColors.CrispWhite,
                ),
            )
            if (errorMsg.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(errorMsg, color = SwatantraColors.AlertRed, fontSize = 12.sp)
            }
        }

        Button(
            onClick = { errorMsg = onSaveCredentials(pin, confirmPin) },
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("btn_save_guardian_lock"),
            colors = ButtonDefaults.buttonColors(
                containerColor = SwatantraColors.SafetyYellow,
                contentColor = SwatantraColors.TrueBlack,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("SAVE & ACTIVATE GUARDIAN LOCK", fontWeight = FontWeight.Black, fontSize = 14.sp)
        }
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            border = BorderStroke(1.dp, SwatantraColors.HairlineBorder),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Cancel", color = SwatantraColors.AshGray)
        }
    }
}
