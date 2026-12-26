package io.github.dsjohnny.oskv

import org.junit.Assert.*
import org.junit.Test

class LauncherTest {
    private val calculator = LaunchTarget("calculator", "Calculator", "com.sec.android.app.popupcalculator", "Calc")
    private val calculator2 = calculator.copy(app = "com.google.android.calculator")

    @Test fun acceptsSamsungAliasButNeverPartialOrAmbiguousLaunches() {
        assertEquals(calculator, Launcher.resolve("Calculatrice", listOf(calculator)).single())
        assertTrue(Launcher.resolve("calcul", listOf(calculator)).isEmpty())
        assertNull(Launcher.resolve("calculette", listOf(calculator, calculator2)).singleOrNull())
        assertEquals(1, Launcher.resolve("calculator", listOf(calculator, calculator)).size)
    }

    @Test fun exactLabelWinsOverAliases() {
        val exact = LaunchTarget("calculatrice", "Calculatrice", "sample", "Calculator")
        assertEquals(exact, Launcher.resolve("calculatrice", listOf(exact, calculator)).single())
    }

    @Test fun rejectsMisleadingPrompts() {
        assertFalse(validDisplayText("Open\nApprove"))
        assertFalse(validDisplayText("Send\u202edelete"))
        assertFalse(validDisplayText("a".repeat(513)))
        assertTrue(validDisplayText("À demain !"))
    }
}
