package `in`.swatantra.focus.calls

import android.content.Context
import android.os.Build
import android.telecom.Call
import android.telecom.InCallService

class SwatantraInCallService : InCallService() {
    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        evaluateAllActiveCalls()
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                evaluateAllActiveCalls()
            }
            override fun onChildrenChanged(call: Call, children: MutableList<Call>?) {
                evaluateAllActiveCalls()
            }
        })
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        evaluateAllActiveCalls()
    }

    private fun currentCallState(call: Call): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details.state
        } else {
            @Suppress("DEPRECATION")
            call.state
        }

    private fun evaluateAllActiveCalls() {
        val dePrefs = createDeviceProtectedStorageContext()
            .getSharedPreferences("call_engine_de", Context.MODE_PRIVATE)
        val whitelist = dePrefs.getStringSet("whitelisted_family_numbers", null)
            ?: dePrefs.getStringSet("whitelisted_e164", emptySet()) ?: emptySet()
        val quotaExhausted = dePrefs.getBoolean("daily_call_quota_exhausted", false)
        val engine = AntiGossipCallEngine(this)
        val isNonWhitelistedActive = calls.any { c ->
            currentCallState(c) == Call.STATE_ACTIVE &&
                engine.shouldMeterOrDisconnectCall(c, whitelist, quotaExhausted)
        }
        dePrefs.edit().putBoolean("active_metered_pstn_call", isNonWhitelistedActive).apply()
    }
}
