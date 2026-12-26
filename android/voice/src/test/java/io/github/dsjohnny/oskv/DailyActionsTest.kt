package io.github.dsjohnny.oskv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyActionsTest {
    private fun expect(request: DailyRequest, vararg phrases: String) {
        for (phrase in phrases) assertEquals(phrase, request, parseDaily(phrase))
    }

    private fun reject(vararg phrases: String) {
        for (phrase in phrases) assertNull(phrase, parseDaily(phrase))
    }

    @Test fun recognizesCompleteFrenchAndEnglishDurations() {
        expect(DailyRequest.Timer(300), "Minuteur de cinq minutes", "Mets un minuteur de 5 minutes !",
            "Timer for five minutes", "set a timer for 5 minutes", "minuteur 5min")
        expect(DailyRequest.Timer(90), "minuteur d’une minute et trente secondes",
            "start a timer for one minute and thirty seconds", "timer 90 seconds")
        expect(DailyRequest.Timer(5400), "minuteur pour une heure trente minutes", "timer ninety minutes")
        expect(DailyRequest.Timer(1260), "minuteur de vingt et une minutes", "timer twenty-one minutes")
        expect(DailyRequest.Timer(71), "minuteur de soixante et onze secondes")
        expect(DailyRequest.Timer(80), "minuteur de quatre-vingts secondes")
        expect(DailyRequest.Timer(99), "minuteur de quatre-vingt-dix-neuf secondes")
    }

    @Test fun timerBoundsAndUnitsFollowTheAndroidContract() {
        expect(DailyRequest.Timer(1), "minuteur de une seconde")
        expect(DailyRequest.Timer(86400), "timer 86400 seconds", "minuteur de vingt-quatre heures")
        reject("timer for zero seconds", "timer 86401 seconds", "timer for 25 hours",
            "timer for 999999999999 hours", "minuteur de 24 heures et une seconde",
            "minuteur de -5 minutes", "minuteur de cinq", "timer 1.5 hours", "timer 1,5 minutes",
            "timer for 1 minute and 1 minute", "timer for 1 second 2 hours", "timer for 2 minutes and")
    }

    @Test fun handlesFrenchTimeAndSpokenTranscripts() {
        expect(DailyRequest.Alarm(7, 30), "Réveil à sept heures trente", "Réveille-moi à sept heures et demie",
            "réveil moi à sept heures trente minutes", "Alarme à 07:30", "Mets un réveil à 7 h 30")
        expect(DailyRequest.Alarm(8, 0), "réveil à huit heures", "réveil à 8h00", "alarme à 8 h", "réveil à 8h")
        expect(DailyRequest.Alarm(19, 15), "réveil à dix-neuf heures et quart")
        expect(DailyRequest.Alarm(21, 5), "réveil à vingt et une heures zéro cinq")
        expect(DailyRequest.Alarm(0, 0), "alarme à minuit")
        expect(DailyRequest.Alarm(23, 59), "réveil à vingt-trois heures cinquante-neuf")
    }

    @Test fun parsesEnglishTimeWithOptionalMeridiem() {
        expect(DailyRequest.Alarm(7, 30), "alarm at seven thirty", "wake me up at 07:30")
        expect(DailyRequest.Alarm(19, 30), "set an alarm for seven thirty PM", "alarm 7:30 pm", "alarm 7:30pm")
        expect(DailyRequest.Alarm(12, 0), "alarm at twelve pm", "set alarm for noon")
        expect(DailyRequest.Alarm(0, 0), "wake me up at midnight", "alarm for 12 am")
        expect(DailyRequest.Alarm(6, 5), "alarm at six oh five am")
    }

    @Test fun rejectsInvalidTimesDatesAndChainedRequests() {
        reject("réveil", "réveil à", "réveil à 25:00", "alarm at 24:00", "alarm at 7:60",
            "réveil à -1 heure", "alarm at 13:15 pm", "alarm 0 am", "alarm 7:30 tomorrow",
            "réveil demain à sept heures", "réveil à sept heures ou à huit heures",
            "pas de minuteur de cinq secondes", "timer 5 minutes and open maps",
            "minuteur de cinq minutes puis lance la calculatrice")
    }

    @Test fun destinationsAreLiteralPlacesAndKeepAccents() {
        expect(DailyRequest.Route("Lyon"), "Itinéraire vers Lyon", "Emmène-moi à Lyon",
            "emmenez-moi à Lyon", "take me to Lyon", "directions to Lyon", "route to Lyon")
        expect(DailyRequest.Route("12 rue de l'Église, Paris"), "itinéraire pour 12 rue de l'Église, Paris")
        expect(DailyRequest.Route("Saint-Étienne"), "navigate to Saint-Étienne")
    }

    @Test fun rejectsSchemesQueryOverridesAndMisleadingDestinations() {
        reject("itinéraire vers", "directions to  ", "route to https://example.com", "take me to file:///tmp/",
            "itinéraire vers intent://maps", "emmène-moi à Lyon&dir_action=navigate",
            "route to Paris?origin=London", "directions to Paris%0A", "itinéraire vers Paris\nLille",
            "itinéraire vers Lyon puis retour", "take me to London and open maps", "route to ...",
            "route to Paris\u202eLondon", "route to " + "x".repeat(161))
    }
}
