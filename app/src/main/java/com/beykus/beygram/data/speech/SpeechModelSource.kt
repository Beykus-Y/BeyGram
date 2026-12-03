package com.beykus.beygram.data.speech

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

internal data class SpeechArtifact(
    val name: String,
    val compressedBytes: Long,
    val compressedSha256: String,
    val bytes: Long,
    val sha256: String,
)

internal data class SpeechModel(
    val id: String,
    val revision: String,
    val languages: List<String>,
    val recognizer: SpeechArtifact,
    val vad: SpeechArtifact,
) {
    val downloadMiB: Long get() = (recognizer.compressedBytes + vad.compressedBytes + 1_048_575) / 1_048_576
    val installedMiB: Long get() = (recognizer.bytes + vad.bytes + 1_048_575) / 1_048_576
}

internal interface SpeechModelSource {
    val models: List<SpeechModel>
    fun <T> read(model: SpeechModel, artifact: SpeechArtifact, consume: (InputStream) -> T): T
}

internal object TinyAsrModelSource : SpeechModelSource {
    private const val revision = "bcf0eb100590d737f07952736d9391fa18d88c49"
    private const val base = "https://raw.githubusercontent.com/dkaraush/tinyasr"
    private val vad = SpeechArtifact(
        "silero_vad.onnx", 1936861, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        2204103, "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31",
    )
    override val models = listOf(
        SpeechModel("en-ru-uk", revision, listOf("en", "ru", "uk"), SpeechArtifact(
            "en-ru-uk.tzf", 33400935, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
            38257705, "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69",
        ), vad),
        SpeechModel("en-es-it-pt", revision, listOf("en", "es", "it", "pt"), SpeechArtifact(
            "en-es-it-pt.tzf", 32201841, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
            36923569, "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3",
        ), vad),
        SpeechModel("fr-de", revision, listOf("fr", "de"), SpeechArtifact(
            "fr-de.tzf", 32274593, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226",
            37013290, "18d414e8063fc51930fde88790432d1072043f8a23962c494371471d3cdbb4dc",
        ), vad),
    )

    override fun <T> read(model: SpeechModel, artifact: SpeechArtifact, consume: (InputStream) -> T): T {
        require(model in models && artifact in listOf(model.recognizer, model.vad))
        val connection = URL("$base/$revision/models/${artifact.name}.gz").openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw SpeechException(SpeechError.Download)
            return connection.inputStream.use(consume)
        } finally {
            connection.disconnect()
        }
    }
}
