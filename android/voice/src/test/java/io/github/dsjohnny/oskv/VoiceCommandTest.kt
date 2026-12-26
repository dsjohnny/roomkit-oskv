package io.github.dsjohnny.oskv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandTest {
    private fun expect(command: VoiceCommand, vararg phrases: String) {
        for (phrase in phrases) assertEquals(phrase, command, parseVoice(phrase))
    }

    private fun reject(vararg phrases: String) {
        for (phrase in phrases) assertNull(phrase, parseVoice(phrase))
    }

    @Test fun lookupKeysFoldCaseAccentsPunctuationAndWhitespace() {
        assertEquals("ecran d accueil", normalizeVoice("   ÉCRAN\u00a0d’Accueil ! "))
        assertEquals("parametres", normalizeVoice("Parame\u0300tres"))
        assertEquals("oeuvres 2026", normalizeVoice("Œuvres, 2026"))
        assertEquals("a b c", normalizeVoice("A... B\tc"))
    }

    @Test fun opensByWholeNameWithOptionalArticle() {
        expect(VoiceCommand.Open("calculatrice"), "ouvre la calculatrice")
        expect(VoiceCommand.Open("parametres"), "Ouvre les paramètres !")
        expect(VoiceCommand.Open("appareil photo"), "ouvre l’appareil photo", "lance l'appareil photo")
        expect(VoiceCommand.Open("youtube"), "lance YouTube", "Open YouTube.", "launch YouTube", "ouvrons youtube")
        expect(VoiceCommand.Open("google maps"), "Open Google Maps")
    }

    @Test fun tapsKeepTheFullLabel() {
        expect(VoiceCommand.Tap("ma bibliotheque"), "appuie sur Ma bibliothèque")
        expect(VoiceCommand.Tap("ok"), "touche OK", "clique sur OK", "Tap OK", "Click on OK")
        expect(VoiceCommand.Tap("le monde"), "touche Le Monde")
        expect(VoiceCommand.Tap("page 2"), "Press page 2")
    }

    @Test fun navigationUsesCompletePhrases() {
        expect(VoiceCommand.Home, "écran d’accueil", "accueil", "Go home")
        expect(VoiceCommand.Back, "retour", "back", "GO BACK")
        expect(VoiceCommand.Recents, "applications récentes", "application récente", "applis récentes", "recent apps")
        expect(VoiceCommand.Help, "Aide", "Help!")
    }

    @Test fun scrollDirectionDescribesTheDestination() {
        expect(VoiceCommand.Scroll(true), "descends", "fais défiler vers le bas", "scroll down")
        expect(VoiceCommand.Scroll(false), "remonte", "fais défiler vers le haut", "scroll up")
    }

    @Test fun dictationIsLiteralEvenWhenItContainsCommands() {
        expect(VoiceCommand.Dictate("Ça va, Zoé ?"), "Écris : Ça va, Zoé ?")
        expect(VoiceCommand.Dictate("STOP !"), "E\u0301cris STOP !")
        expect(VoiceCommand.Dictate("Open Maps and stop."), "Type Open Maps and stop.")
        expect(VoiceCommand.Dictate("A  B"), "write A  B")
    }

    @Test fun acceptsFrenchDictationVariantsWithoutRelaxingTargetChecks() {
        expect(VoiceCommand.Scroll(true), "descend", "descendre")
        expect(VoiceCommand.Scroll(false), "remonter")
        expect(VoiceCommand.Dictate("Café"), "Écrit Café", "écrire Café")
        expect(VoiceCommand.Tap("details"), "Appui sur Détails", "Clic sur Détails")
        reject("appui sur", "clic sur A ou B", "ne descend pas", "écrit")
    }

    @Test fun searchesPreserveTheQuery() {
        expect(VoiceCommand.Search("météo à Lyon"), "recherche météo à Lyon")
        expect(VoiceCommand.Search("RoomKit OSKV"), "Search for RoomKit OSKV", "search RoomKit OSKV")
        expect(VoiceCommand.Search("C++"), "cherche C++")
    }

    @Test fun youtubeQueriesKeepTheirDestinationAndLiteralPayload() {
        expect(VoiceCommand.Search("Été & Jazz", youtube = true),
            "Recherche sur YouTube Été & Jazz", "cherche Été & Jazz sur You Tube",
            "Search YouTube for Été & Jazz", "search for Été & Jazz on YouTube")
        expect(VoiceCommand.Search("C++", youtube = true), "recherche sur you tube C++")
        expect(VoiceCommand.Search("YouTubers"), "Search YouTubers")
        expect(VoiceCommand.Dictate("recherche sur YouTube jazz"), "Écris recherche sur YouTube jazz")
        reject("recherche sur YouTube", "search YouTube for", "recherche sur YouTube ?")
    }

    @Test fun mediaCommandsAreWholePhrasesAndPauseAloneStillStopsVoice() {
        expect(VoiceCommand.Media(MediaAction.VOLUME_UP), "Monte le volume !", "montez le volume", "augmente le son", "Volume up")
        expect(VoiceCommand.Media(MediaAction.VOLUME_DOWN), "Baisse le son", "volume down")
        expect(VoiceCommand.Media(MediaAction.PAUSE), "Mets la vidéo en pause", "mais la vidéo en pause", "pause playback")
        expect(VoiceCommand.Media(MediaAction.RESUME), "Reprends la lecture", "resume playback")
        expect(VoiceCommand.Stop, "pause")
        reject("ne baisse pas le son", "mets en pause puis retourne", "turn up the volume and play",
            "montre le volume", "mais sans pause")
    }

    @Test fun ordinalCommandsOnlyApplyToExplicitButtons() {
        expect(VoiceCommand.Tap("", 1), "Appuie sur le premier bouton", "tap on the first button")
        expect(VoiceCommand.Tap("", 2), "clique sur le deuxième bouton", "tap second button")
        expect(VoiceCommand.Tap("le premier"), "appuie sur le premier")
        expect(VoiceCommand.Tap("la premiere video"), "clique sur la première vidéo")
        reject("tap the first button and the second button")
    }

    @Test fun stopIsNeverAnApproval() {
        expect(VoiceCommand.Stop, "stop !", "annule", "Arrête-toi", "Cancel", "PAUSE")
        reject("oui", "approuver", "yes", "confirm", "ne t’arrête pas", "stopwatch")
    }

    @Test fun recognizesDesktopStopWords() {
        // Gradle runs the unit tests from the module. Also support the repository root.
        val controls = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("desktop/i18n") }.first { it.isDirectory }
        for (language in listOf("fr", "en")) {
            val json = controls.resolve("$language.controls.json").readText()
            val list = requireNotNull(Regex("\\\"stop\\\"\\s*:\\s*\\[([^]]+)]").find(json))
            val words = list.groupValues[1].split(',').map { it.trim().removeSurrounding("\"") }
            for (word in words) expect(VoiceCommand.Stop, word)
        }
    }

    @Test fun rejectsIncompleteCommandsAndAmbiguousActions() {
        reject("", "  ", "!", "ouvre", "ouvre les", "appuie sur", "click on", "tap")
        reject("écris :", "search for", "recherche ?", "descends puis remonte", "scroll")
        reject("n’ouvre pas YouTube", "ouvre pas Maps", "please don't open Maps", "do not press OK")
        reject("ouvre Photos ou Maps", "tap OK and cancel", "open Maps then tap OK", "tap A; click B")
        reject("elle dit retour", "back up", "reopen settings", "stop quand tu as terminé")
        reject("open Maps\nclick OK", "type " + "x".repeat(4096))
    }
}
