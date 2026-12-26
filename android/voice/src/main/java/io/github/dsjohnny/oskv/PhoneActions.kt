package io.github.dsjohnny.oskv

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.TelephonyManager

internal enum class PhoneMode { DIAL, CALL, SMS }

internal data class PhoneTarget(
    val number: String, val favorite: VoiceContact?, val mode: PhoneMode
) {
    val label: String get() = favorite?.let { "${it.alias} ($number)" } ?: number
    override fun toString() = "PhoneTarget($mode, redacted)"
}

/** A spoken number can only open a draft, even if it matches an opted-in favorite. */
internal object PhoneActions {
    private val regular = Regex("""(?:0|\+33)[1-79][0-9]{8}""")
    fun eligibleForDirect(number: String): Boolean = regular.matches(number)

    fun choose(
        request: Communication, canCall: Boolean, find: (String) -> VoiceContact?
    ): PhoneTarget? {
        val recipient = when (request) {
            is Communication.Call -> request.recipient
            is Communication.Sms -> request.recipient
        }
        val literal = normalizePhoneNumber(recipient)
        val favorite = if (literal == null) find(recipient) ?: return null else null
        val number = literal ?: favorite?.number ?: return null
        if (normalizePhoneNumber(number) != number) return null
        val mode = when {
            request is Communication.Sms -> PhoneMode.SMS
            favorite?.directCall == true && eligibleForDirect(number) && canCall -> PhoneMode.CALL
            else -> PhoneMode.DIAL
        }
        return PhoneTarget(number, favorite, mode)
    }

    private fun dialer(context: Context) =
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage

    fun isCommunicationApp(context: Context, pkg: String) =
        pkg == dialer(context) || pkg == Telephony.Sms.getDefaultSmsPackage(context)

    @Suppress("DEPRECATION")
    fun resolve(context: Context, request: Communication): PhoneTarget? {
        val allowed = request is Communication.Call &&
            context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
            context.getSystemService(TelephonyManager::class.java)?.isVoiceCapable == true
        return choose(request, allowed) { VoiceContacts(context).find(it) }
    }

    /** Bind the number, opt-in and destination app to the same single-use review. */
    fun prepare(context: Context, request: Communication, target: PhoneTarget): ScreenResult {
        val sms = request as? Communication.Sms
        val failure = ScreenResult.Failure(context.getString(R.string.phone_unavailable))
        if (sms?.body != null && !validDisplayText(sms.body)) return failure
        fun defaultApp() = if (sms == null) dialer(context) else Telephony.Sms.getDefaultSmsPackage(context)
        val app = defaultApp()?.takeIf { it.isNotBlank() } ?: return failure
        val uri = Uri.fromParts(if (sms == null) "tel" else "smsto", target.number, null)
        val intent = if (sms == null) Intent(Intent.ACTION_DIAL, uri)
            else Intent(Intent.ACTION_SENDTO, uri).apply { sms.body?.let { putExtra("sms_body", it) } }
        intent.setPackage(app)
        fun component(): ComponentName? {
            val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo ?: return null
            if (info.packageName != app || !info.enabled || !info.exported) return null
            return ComponentName(app, info.name)
        }
        val selected = component() ?: return failure
        return ScreenResult.Ready(app, target.label) {
            when {
                target != resolve(context, request) || defaultApp() != app || component() != selected -> false
                target.mode != PhoneMode.CALL -> Launcher.start(context, Intent(intent).setComponent(selected))
                context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED -> false
                context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL -> false
                else -> {
                    context.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle())
                    true
                }
            }
        }
    }
}
