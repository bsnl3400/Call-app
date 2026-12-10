package com.example.callapp

// Blocks incoming calls from numbers on the user's block list.
// Needs Android 10+ (API 29) and the app set as the phone's call screening app.
//
// AndroidManifest.xml, inside <application>:
//   <service
//       android:name=".ScamScreeningService"
//       android:exported="true"
//       android:permission="android.permission.BIND_SCREENING_SERVICE">
//       <intent-filter>
//           <action android:name="android.telecom.CallScreeningService" />
//       </intent-filter>
//   </service>

import android.content.Context
import android.telecom.Call
import android.telecom.CallScreeningService

class BlockStore(context: Context) {
    private val prefs = context.getSharedPreferences("block", Context.MODE_PRIVATE)

    fun numbers(): Set<String> = prefs.getStringSet("numbers", emptySet()) ?: emptySet()

    fun add(number: String) {
        val d = digits(number)
        if (d.isNotEmpty()) prefs.edit().putStringSet("numbers", numbers() + d).apply()
    }

    fun remove(number: String) {
        prefs.edit().putStringSet("numbers", numbers() - number).apply()
    }

    // Calls with no caller ID (private / hidden numbers)
    var blockHidden: Boolean
        get() = prefs.getBoolean("hidden", false)
        set(v) { prefs.edit().putBoolean("hidden", v).apply() }

    fun shouldBlock(number: String): Boolean {
        val d = digits(number)
        if (d.isEmpty()) return blockHidden
        // Compare the last 10 digits so country codes and formatting don't matter
        return numbers().any { it.takeLast(10) == d.takeLast(10) }
    }

    companion object {
        fun digits(s: String) = s.filter { it.isDigit() }
    }
}

class ScamScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val response = CallResponse.Builder()
        if (details.callDirection == Call.Details.DIRECTION_INCOMING) {
            val number = details.handle?.schemeSpecificPart ?: ""
            if (BlockStore(this).shouldBlock(number)) {
                response.setDisallowCall(true).setRejectCall(true).setSkipNotification(true)
            }
        }
        respondToCall(details, response.build())
    }
}
