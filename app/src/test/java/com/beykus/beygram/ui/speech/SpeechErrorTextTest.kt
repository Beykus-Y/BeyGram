package com.beykus.beygram.ui.speech

import android.app.Application
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SpeechErrorTextTest {

    @Test
    fun offlineAndMeteredFailuresUseDifferentMessages() {
        assertEquals(R.string.bg_speech_network, SpeechError.Network.downloadFailureText)
        assertEquals(R.string.bg_speech_metered_network, SpeechError.MeteredNetwork.downloadFailureText)
        assertNotEquals(
            SpeechError.Network.downloadFailureText,
            SpeechError.MeteredNetwork.downloadFailureText,
        )
    }

    @Test
    fun downloadFailuresKeepTheirOwnMessages() {
        assertEquals(R.string.bg_speech_storage, SpeechError.Storage.downloadFailureText)
        assertEquals(R.string.bg_speech_corrupt, SpeechError.Integrity.downloadFailureText)
        assertEquals(R.string.bg_speech_corrupt, SpeechError.ModelIncompatible.downloadFailureText)
        assertEquals(R.string.bg_speech_download_error, SpeechError.Download.downloadFailureText)
        assertNull(SpeechError.Unsupported.downloadFailureText)
        assertNull(SpeechError.Recognition.downloadFailureText)
        assertNull(SpeechError.AudioTooLong.downloadFailureText)
    }

    @Test
    @Config(qualifiers = "ru")
    fun russianMessages() = assertMessages(
        offline = "Нет подключения к интернету. Проверьте соединение и повторите загрузку.",
        metered = "Загрузка разрешена только в сетях без тарификации. " +
            "Подключитесь к сети без тарификации, например к Wi-Fi.",
    )

    @Test
    @Config(qualifiers = "en-rUS")
    fun englishMessages() = assertMessages(
        offline = "No internet connection. Check your connection and retry the download.",
        metered = "Downloads are limited to unmetered networks. " +
            "Connect to an unmetered network, such as Wi-Fi.",
    )

    @Test
    @Config(qualifiers = "de-rDE")
    fun germanMessages() = assertMessages(
        offline = "Keine Internetverbindung. Verbindung prüfen und erneut versuchen.",
        metered = "Downloads sind nur in nicht getakteten Netzen erlaubt. " +
            "Mit einem nicht getakteten Netz verbinden, zum Beispiel WLAN.",
    )

    @Test
    @Config(qualifiers = "es-rES")
    fun spanishMessages() = assertMessages(
        offline = "Sin conexión a internet. Comprueba la conexión y vuelve a intentarlo.",
        metered = "Las descargas se limitan a redes sin medición. " +
            "Conéctate a una red sin medición, por ejemplo Wi-Fi.",
    )

    @Test
    @Config(qualifiers = "fr-rFR")
    fun frenchMessages() = assertMessages(
        offline = "Pas de connexion Internet. Vérifiez votre connexion et réessayez.",
        metered = "Le téléchargement est réservé aux réseaux non limités. " +
            "Connectez-vous à un réseau non limité, par exemple le Wi-Fi.",
    )

    private fun assertMessages(offline: String, metered: String) {
        val resources = RuntimeEnvironment.getApplication().resources
        assertEquals(offline, resources.getString(R.string.bg_speech_network))
        assertEquals(metered, resources.getString(R.string.bg_speech_metered_network))
        assertNotEquals(offline, metered)
        assertTrue(
            "The metered message should name Wi-Fi only as an example",
            metered.contains("Wi-Fi") || metered.contains("WLAN"),
        )
    }
}
