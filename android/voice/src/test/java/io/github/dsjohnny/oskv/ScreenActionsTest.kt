package io.github.dsjohnny.oskv

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenActionsTest {
    @Test
    fun rejectsSystemAccountInstallerAndOwnWindows() {
        val own = "io.github.dsjohnny.oskv.voice"
        for (pkg in listOf(
            own, "", "android", "com.android.settings", "com.android.systemui",
            "com.android.packageinstaller", "com.google.android.permissioncontroller",
            "com.osp.app.signin", "com.samsung.android.samsungpass", "com.google.android.gms",
            "com.microsoft.windowsintune.companyportal", "com.android.vending"
        )) {
            assertTrue(pkg, ScreenGuard.restricted(pkg, own))
        }
        assertFalse(ScreenGuard.restricted("io.github.dsjohnny.oskv.demo", own))
    }

    @Test
    fun recognizesPasswordVariationsEvenWithAdditionalFlags() {
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )) {
            assertTrue(ScreenGuard.password(InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        }
        assertTrue(ScreenGuard.password(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(ScreenGuard.password(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(ScreenGuard.password(InputType.TYPE_CLASS_NUMBER))
    }

    @Test
    fun onlyEmptyFieldsOrConfirmedPlaceholdersAcceptDictation() {
        assertTrue(ScreenGuard.empty(null, false, null))
        assertTrue(ScreenGuard.empty("", false, null))
        assertTrue(ScreenGuard.empty("Rechercher", true, "Rechercher"))
        assertFalse(ScreenGuard.empty("Rechercher", false, "Rechercher"))
        assertFalse(ScreenGuard.empty("Dossier", true, "Rechercher"))
        assertFalse(ScreenGuard.empty(" ", false, null))
    }
}
