package com.raqamiyat.app.ui.components

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.raqamiyat.app.model.DigitNormalizer

private fun extractOtp6(raw: String): String {
    val norm = DigitNormalizer.toAsciiDigits(raw)
    Regex("\\b(\\d{6})\\b").find(norm)?.let { return it.groupValues[1] }
    return ""
}

/**
 * Listens for incoming SMS verification codes (MTN Cash Mobile / Syriatel Cash)
 * using Google Play Services SMS User Consent API (1-tap system sheet, no READ_SMS needed).
 */
@Composable
fun SmsOtpUserConsentListener(
    active: Boolean,
    onOtpDetected: (String) -> Unit
) {
    if (!active) return
    val context = LocalContext.current
    val callback by rememberUpdatedState(onOtpDetected)

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val smsBody = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
            val code = extractOtp6(smsBody)
            if (code.length == 6) {
                callback(code)
            }
        }
    }

    DisposableEffect(context, active) {
        runCatching {
            SmsRetriever.getClient(context).startSmsUserConsent(null)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = @Suppress("DEPRECATION") (extras.get(SmsRetriever.EXTRA_STATUS) as? Status) ?: return
                if (status.statusCode == CommonStatusCodes.SUCCESS) {
                    val consentIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        extras.getParcelable(SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        extras.getParcelable(SmsRetriever.EXTRA_CONSENT_INTENT)
                    }
                    if (consentIntent != null) {
                        runCatching { consentLauncher.launch(consentIntent) }
                    }
                }
            }
        }
        val filter = IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION)
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                SmsRetriever.SEND_PERMISSION,
                null,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}

/**
 * Automatically detects a 6-digit verification code copied from Gmail's
 * one-tap "Copy code" notification button or SMS when the user returns to the app.
 */
@Composable
fun ClipboardResumeOtpDetector(
    active: Boolean,
    currentCode: String,
    onOtpDetected: (String) -> Unit
) {
    if (!active) return
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val latestCode by rememberUpdatedState(currentCode)
    val callback by rememberUpdatedState(onOtpDetected)

    DisposableEffect(lifecycleOwner, active) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && latestCode.length < 6) {
                val clipText = runCatching { clipboard.getText()?.text.orEmpty() }.getOrDefault("")
                val otp = extractOtp6(clipText)
                if (otp.length == 6 && otp != latestCode) {
                    callback(otp)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}
