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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.raqamiyat.app.model.DigitNormalizer

private fun extractStandaloneOtp(raw: String, minLength: Int = 6, maxLength: Int = 6): String {
    val norm = DigitNormalizer.toAsciiDigits(raw).trim()
    val exactRx = Regex("^\\d{$minLength,$maxLength}$")
    if (exactRx.matches(norm)) return norm
    Regex("(?:رمز|كود|code|otp|pin|verification|تحقق)[^\\d]{0,16}(\\d{$minLength,$maxLength})", RegexOption.IGNORE_CASE)
        .find(norm)?.let { return it.groupValues[1] }
    Regex("\\b(\\d{$minLength,$maxLength})\\b").find(norm)?.let {
        if (norm.length <= 120) return it.groupValues[1]
    }
    return ""
}

/**
 * Listens for incoming SMS verification codes (MTN Cash Mobile / Syriatel Cash)
 * using Google Play Services SMS User Consent API (1-tap OS permission sheet, zero READ_SMS needed).
 * Automatically re-arms on timeout so the user prompt reliably pops up whenever SMS arrives.
 */
@Composable
fun SmsOtpUserConsentListener(
    active: Boolean,
    restartKey: Int = 0,
    minLength: Int = 6,
    maxLength: Int = 6,
    onStatusChange: ((String) -> Unit)? = null,
    onOtpDetected: (String) -> Unit
) {
    if (!active) return
    val context = LocalContext.current
    val callback by rememberUpdatedState(onOtpDetected)
    val statusCallback by rememberUpdatedState(onStatusChange)

    val startListening = remember(context) {
        {
            runCatching {
                SmsRetriever.getClient(context).startSmsUserConsent(null)
                    .addOnSuccessListener {
                        statusCallback?.invoke("listening")
                    }
                    .addOnFailureListener {
                        statusCallback?.invoke("unavailable")
                    }
            }.onFailure {
                statusCallback?.invoke("unavailable")
            }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val smsBody = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
            val code = extractStandaloneOtp(smsBody, minLength = minLength, maxLength = maxLength)
            if (code.length in minLength..maxLength) {
                callback(code)
            }
        } else {
            // User dismissed the sheet; re-arm listener for next SMS
            startListening()
        }
    }

    DisposableEffect(context, active, restartKey) {
        startListening()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = runCatching {
                    BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_STATUS, Status::class.java)
                }.getOrNull() ?: return
                when (status.statusCode) {
                    CommonStatusCodes.SUCCESS -> {
                        val consentIntent = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                extras.getParcelable(SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                extras.getParcelable(SmsRetriever.EXTRA_CONSENT_INTENT)
                            }
                        }.getOrNull()
                        if (consentIntent != null) {
                            runCatching { consentLauncher.launch(consentIntent) }
                        }
                    }
                    CommonStatusCodes.TIMEOUT -> {
                        startListening()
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
 * Smart Clipboard OTP Detector:
 * Snapshots the clipboard BEFORE the user leaves for Gmail/SMS so an OLD code copied
 * previously will NEVER be pasted automatically. Only triggers when a NEW code appears on resume!
 */
@Composable
fun ClipboardResumeOtpDetector(
    active: Boolean,
    sessionKey: String,
    currentCode: String,
    minLength: Int = 6,
    maxLength: Int = 6,
    onOtpDetected: (String) -> Unit
) {
    if (!active) return
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val latestCode by rememberUpdatedState(currentCode)
    val callback by rememberUpdatedState(onOtpDetected)

    DisposableEffect(lifecycleOwner, active, sessionKey) {
        var baselineClipboard = runCatching { clipboard.getText()?.text.orEmpty().trim() }.getOrDefault("")

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) {
                // Capture clipboard snapshot right when user leaves app to check Gmail/Messages
                if (event == Lifecycle.Event.ON_STOP) {
                    baselineClipboard = runCatching { clipboard.getText()?.text.orEmpty().trim() }.getOrDefault("")
                }
            } else if (event == Lifecycle.Event.ON_RESUME && latestCode.isEmpty()) {
                val clipText = runCatching { clipboard.getText()?.text.orEmpty().trim() }.getOrDefault("")
                if (clipText.isNotBlank() && clipText != baselineClipboard) {
                    val otp = extractStandaloneOtp(clipText, minLength = minLength, maxLength = maxLength)
                    if (otp.length in minLength..maxLength) {
                        baselineClipboard = clipText
                        callback(otp)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}
