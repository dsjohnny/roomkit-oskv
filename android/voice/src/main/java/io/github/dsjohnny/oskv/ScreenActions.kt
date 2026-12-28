package io.github.dsjohnny.oskv

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction as Action
import android.view.accessibility.AccessibilityWindowInfo
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

sealed class ScreenResult {
    data class Ready(val app: String, val label: String, val execute: () -> Boolean) : ScreenResult()
    data class Failure(val message: String) : ScreenResult()
}

/** Bounds determine reading order only. Dispatch always uses the same labelled node. */
internal data class VisibleButton(
    val index: Int, val label: String?, val enabled: Boolean,
    val left: Int, val top: Int, val right: Int, val bottom: Int
)

/** Additional exclusions for the supervised prototype. These cannot classify every sensitive app. */
internal object ScreenGuard {
    private val protectedParts = setOf(
        "settings", "systemui", "permissioncontroller", "packageinstaller", "managedprovisioning",
        "keyguard", "credentials", "credentialmanager", "accountmanager", "authenticator",
        "passwordmanager", "samsungpass", "samsungpay", "wallet", "knox", "windowsintune",
        "banking", "bank", "signin", "autofill", "devicepolicy", "gms",
        "messaging", "dialer", "incallui", "contacts", "mms", "phone"
    )
    private val protectedApps = setOf(
        "io.github.dsjohnny.oskv.voice", "io.github.dsjohnny.oskv.voice.lab",
        "android", "com.android.vending", "com.sec.android.app.samsungapps",
        "com.google.android.apps.authenticator2", "com.google.android.apps.walletnfcrel",
        "com.microsoft.azure.authenticator", "com.samsung.android.spay", "com.android.keychain"
    )

    fun restricted(pkg: String, own: String): Boolean {
        val name = pkg.lowercase()
        return pkg.isBlank() || pkg == own || name in protectedApps ||
            name.split('.').any { it in protectedParts }
    }

    fun password(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun empty(text: CharSequence?, showingHint: Boolean, hint: CharSequence?): Boolean =
        text.isNullOrEmpty() || (showingHint && text.toString() == hint?.toString())

    fun buttonLabel(text: CharSequence?, description: CharSequence?): String? {
        val labels = listOfNotNull(text, description).map { it.toString().trim() }.filter { it.isNotBlank() }
        if (labels.any { it.length > 160 || !validDisplayText(it) }) return null
        val key = labels.map(::normalizeVoice).distinct().singleOrNull() ?: return null
        return labels.firstOrNull()?.takeIf { key.isNotEmpty() }
    }

    fun ordinal(buttons: List<VisibleButton>, position: Int): VisibleButton? {
        if (position !in 1..2 || buttons.any { it.right <= it.left || it.bottom <= it.top }) return null
        val ordered = buttons.sortedWith(compareBy({ it.top }, { it.left }))
        val target = ordered.getOrNull(position - 1) ?: return null
        // Never skip an unlabelled or disabled target to choose the next button.
        if (!target.enabled || target.label == null) return null
        val key = normalizeVoice(target.label)
        if (ordered.count { it.label?.let(::normalizeVoice) == key } != 1) return null
        for ((i, button) in ordered.take(position).withIndex()) {
            for (next in ordered.drop(i + 1)) {
                if (next.top >= button.bottom) break
                if (next.top != button.top || next.left < button.right) return null
            }
        }
        return target
    }
}

/** Resolve one semantic action on the foreground app. The service owns the approval UI. */
class ScreenActions(private val service: AccessibilityService) {
    private class Rejected(val reason: Int) : RuntimeException()
    private data class ScreenNode(val info: AccessibilityNodeInfo, val parent: Int)
    private data class Match(val index: Int, val label: String, val action: Int)
    private data class Proposal(
        val app: String,
        val window: Int,
        val match: Match,
        val revision: List<Byte>
    )

    fun prepare(command: VoiceCommand): ScreenResult {
        if (command !is VoiceCommand.Tap && command !is VoiceCommand.Scroll &&
            command !is VoiceCommand.Dictate
        ) return ScreenResult.Failure(service.getString(R.string.screen_unsupported))

        return try {
            val proposal = inspect(command)
            val started = SystemClock.elapsedRealtime()
            val used = AtomicBoolean()
            ScreenResult.Ready(proposal.app, proposal.match.label) {
                if (!used.compareAndSet(false, true)) false
                else try {
                    inspect(command, proposal, started)
                    true
                } catch (_: RuntimeException) {
                    false
                }
            }
        } catch (e: Rejected) {
            ScreenResult.Failure(service.getString(e.reason))
        } catch (_: RuntimeException) {
            ScreenResult.Failure(service.getString(R.string.screen_unavailable))
        }
    }

    private fun unavailable(): Nothing = throw Rejected(R.string.screen_unavailable)
    private fun denySensitive(): Nothing = throw Rejected(R.string.screen_protected)

    @Suppress("DEPRECATION")
    private fun foreground(): Int {
        if (service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
            service.getSystemService(PowerManager::class.java)?.isInteractive != true
        ) denySensitive()
        val windows = service.windows
        try {
            val active = windows.singleOrNull { it.isActive } ?: unavailable()
            if (active.type != AccessibilityWindowInfo.TYPE_APPLICATION || !active.isFocused) denySensitive()
            return active.id
        } finally {
            if (Build.VERSION.SDK_INT < 33) windows.forEach { it.recycle() }
        }
    }

    @Suppress("DEPRECATION")
    private fun inspect(command: VoiceCommand, expected: Proposal? = null, started: Long = 0): Proposal {
        val window = foreground()
        if (expected != null && window != expected.window) unavailable()
        val nodes = mutableListOf<ScreenNode>()
        try {
            val root = service.rootInActiveWindow ?: unavailable()
            nodes.add(ScreenNode(root, -1))
            if (!root.refresh() || root.windowId != window) unavailable()
            val app = root.packageName?.toString() ?: unavailable()
            if (ScreenGuard.restricted(app, service.packageName) ||
                PhoneActions.isCommunicationApp(service, app)
            ) denySensitive()
            if (expected != null && app != expected.app) unavailable()

            // Breadth-first traversal. Never decide uniqueness on a truncated tree.
            var index = 0
            val digest = MessageDigest.getInstance("SHA-256")
            while (index < nodes.size) {
                val node = nodes[index].info
                if (node.windowId != window || node.packageName?.toString() != app) unavailable()
                if (node.isPassword || ScreenGuard.password(node.inputType) ||
                    (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
                ) denySensitive()
                val count = node.childCount
                if (count !in 0..(300 - nodes.size)) throw Rejected(R.string.screen_complex)
                for (child in 0 until count) {
                    nodes.add(ScreenNode(node.getChild(child) ?: unavailable(), index))
                }
                record(digest, node)
                index++
            }

            val match = resolve(nodes, command)
            val proposal = Proposal(app, window, match, digest.digest().toList())
            if (expected != null) {
                if (proposal != expected || foreground() != window) unavailable()
                val target = nodes[match.index].info
                val before = MessageDigest.getInstance("SHA-256")
                record(before, target)
                if (!target.refresh() || target.windowId != window ||
                    target.packageName?.toString() != app || target.isPassword ||
                    ScreenGuard.password(target.inputType) ||
                    (Build.VERSION.SDK_INT >= 34 && target.isAccessibilityDataSensitive)
                ) unavailable()
                val after = MessageDigest.getInstance("SHA-256")
                record(after, target)
                if (!before.digest().contentEquals(after.digest()) ||
                    resolve(nodes, command) != match
                ) unavailable()
                val args = if (command is VoiceCommand.Dictate) Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.text)
                } else null
                if (SystemClock.elapsedRealtime() - started !in 0L until 30_000L ||
                    !target.performAction(match.action, args)
                ) unavailable()
            }
            return proposal
        } finally {
            if (Build.VERSION.SDK_INT < 33) nodes.forEach { it.info.recycle() }
        }
    }

    // Bind approval to the context too, e.g. a recipient change with the same button label.
    // Only the digest and the matched label survive the scan.
    @Suppress("DEPRECATION")
    private fun record(digest: MessageDigest, node: AccessibilityNodeInfo) {
        val fields = listOf(
            node.className, node.viewIdResourceName, node.childCount, node.isVisibleToUser,
            node.isEnabled, node.isFocused, node.isSelected, node.isChecked, node.isEditable,
            node.text, node.contentDescription, node.hintText,
            if (Build.VERSION.SDK_INT >= 33) node.uniqueId else null
        )
        for (field in fields) {
            if (field is CharSequence && field.length > 4096) throw Rejected(R.string.screen_complex)
            val bytes = field?.toString()?.toByteArray() ?: byteArrayOf()
            digest.update((bytes.size shr 8).toByte())
            digest.update(bytes.size.toByte())
            digest.update(bytes)
        }
    }

    private fun ordinalButton(nodes: List<ScreenNode>, position: Int): Match {
        val buttons = nodes.mapIndexedNotNull { index, entry ->
            val node = entry.info
            if (!node.isVisibleToUser) return@mapIndexedNotNull null
            when (node.className?.toString()) {
                "android.widget.Button", "android.widget.ImageButton" -> Unit
                else -> return@mapIndexedNotNull null
            }
            val bounds = Rect().also(node::getBoundsInScreen)
            VisibleButton(
                index, ScreenGuard.buttonLabel(node.text, node.contentDescription),
                node.isEnabled && node.isClickable && Action.ACTION_CLICK in node.actionList,
                bounds.left, bounds.top, bounds.right, bounds.bottom
            )
        }
        val selected = ScreenGuard.ordinal(buttons, position) ?: throw Rejected(R.string.screen_ordinal)
        return Match(selected.index, selected.label ?: unavailable(), Action.ACTION_CLICK.id)
    }

    private fun resolve(nodes: List<ScreenNode>, command: VoiceCommand): Match {
        if (command is VoiceCommand.Tap && command.ordinal != null) {
            return ordinalButton(nodes, command.ordinal)
        }
        val needle = (command as? VoiceCommand.Tap)?.label?.let(::normalizeVoice)
        val matches = mutableMapOf<Int, Match>()
        for ((index, entry) in nodes.withIndex()) {
            val node = entry.info
            if (!node.isVisibleToUser || !node.isEnabled) continue
            when (command) {
                is VoiceCommand.Tap -> {
                    if (needle.isNullOrBlank()) continue
                    val label = listOfNotNull(node.text, node.contentDescription)
                        .firstOrNull { it.length <= 160 && normalizeVoice(it.toString()) == needle }
                        ?.toString() ?: continue
                    // A list item can own its child's text. Never fall back to a coordinate.
                    var owner = index
                    while (owner >= 0) {
                        val candidate = nodes[owner].info
                        if (!candidate.isVisibleToUser || !candidate.isEnabled) break
                        if (candidate.isClickable && Action.ACTION_CLICK in candidate.actionList) {
                            matches[owner] = Match(owner, label, Action.ACTION_CLICK.id)
                            break
                        }
                        owner = nodes[owner].parent
                    }
                }
                is VoiceCommand.Scroll -> {
                    if (!node.isScrollable) continue
                    val actions = node.actionList
                    val vertical = if (command.down) Action.ACTION_SCROLL_DOWN else Action.ACTION_SCROLL_UP
                    val generic = if (command.down) Action.ACTION_SCROLL_FORWARD else Action.ACTION_SCROLL_BACKWARD
                    val action = when {
                        vertical in actions -> vertical
                        Action.ACTION_SCROLL_LEFT in actions || Action.ACTION_SCROLL_RIGHT in actions -> continue
                        generic in actions -> generic
                        else -> continue
                    }
                    matches[index] = Match(index, service.getString(R.string.screen_area), action.id)
                }
                is VoiceCommand.Dictate -> {
                    if (!node.isEditable || !node.isFocused || Action.ACTION_SET_TEXT !in node.actionList) continue
                    if (!ScreenGuard.empty(node.text, node.isShowingHintText, node.hintText)) {
                        throw Rejected(R.string.screen_not_empty)
                    }
                    if (command.text.isBlank() || (node.maxTextLength >= 0 && command.text.length > node.maxTextLength)) {
                        throw Rejected(R.string.screen_invalid_text)
                    }
                    matches[index] = Match(index, service.getString(R.string.screen_field), Action.ACTION_SET_TEXT.id)
                }
                else -> throw Rejected(R.string.screen_unsupported)
            }
            if (matches.size > 1) throw Rejected(R.string.screen_ambiguous)
        }
        return matches.values.singleOrNull() ?: throw Rejected(
            when (command) {
                is VoiceCommand.Dictate -> R.string.screen_need_field
                is VoiceCommand.Scroll -> R.string.screen_no_scroll
                else -> R.string.screen_no_button
            }
        )
    }
}
