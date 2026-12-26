package io.github.dsjohnny.oskv

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun usesReadingOrderRatherThanTreeOrderAndChecksLabels() {
        val first = VisibleButton(8, "Accueil", true, 10, 10, 50, 40)
        val second = VisibleButton(3, "Suivant", true, 60, 10, 110, 40)
        val below = VisibleButton(1, "Détails", true, 10, 45, 50, 80)
        val list = listOf(below, second, first)
        assertEquals(first, ScreenGuard.ordinal(list, 1))
        assertEquals(second, ScreenGuard.ordinal(list, 2))
        assertEquals(below, ScreenGuard.ordinal(listOf(below, first), 2))
        assertNull(ScreenGuard.ordinal(list, 3))
        assertNull(ScreenGuard.ordinal(listOf(first), 2))
        assertEquals("Suivant", ScreenGuard.buttonLabel("Suivant", "suivant"))
        assertNull(ScreenGuard.buttonLabel("Suivant", "Effacer"))
        assertNull(ScreenGuard.buttonLabel(null, ""))
    }

    @Test
    fun rejectsAnUnusablePositionOrAnAmbiguousTarget() {
        val first = VisibleButton(1, "Détails", true, 0, 0, 60, 40)
        val second = VisibleButton(2, "Carte", true, 60, 0, 120, 40)
        assertNull(ScreenGuard.ordinal(listOf(first.copy(label = null), second), 1))
        assertNull(ScreenGuard.ordinal(listOf(first.copy(enabled = false), second), 1))
        assertNull(ScreenGuard.ordinal(listOf(first, second.copy(left = 10)), 2))
        assertNull(ScreenGuard.ordinal(listOf(first, second.copy(top = 5)), 1))
        assertNull(ScreenGuard.ordinal(listOf(first, second.copy(label = "details")), 1))
    }
}
