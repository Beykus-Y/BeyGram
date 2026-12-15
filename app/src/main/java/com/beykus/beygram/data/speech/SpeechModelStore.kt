package com.beykus.beygram.data.speech

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

internal class SpeechModelStore(
    private val context: Context,
    private val source: SpeechModelSource,
    private val engine: Mutex,
) {
    private val directory = File(context.noBackupFilesDir, "bg-speech-models")
    private val mutations = Mutex()
    private val installation = Mutex()
    val models: List<SpeechModel> get() = source.models

    suspend fun installed(): Set<String> = withContext(Dispatchers.IO) {
        models.filter { isInstalled(it) }.mapTo(mutableSetOf()) { it.id }
    }

    suspend fun download(model: SpeechModel, unmeteredOnly: Boolean, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            mutations.withLock {
                require(model in models)
                if (isInstalled(model, verifyHash = true)) {
                    progress(1f)
                    return@withLock
                }
                checkNetwork(unmeteredOnly)
                val versionDirectory = versionDirectory(model)
                val parent = checkNotNull(versionDirectory.parentFile)
                if (!parent.mkdirs() && !parent.isDirectory) throw SpeechException(SpeechError.Storage)
                val artifacts = listOf(model.vad, model.recognizer)
                val total = artifacts.sumOf { it.compressedBytes }
                if (parent.usableSpace < total + artifacts.sumOf { it.bytes }) {
                    throw SpeechException(SpeechError.Storage)
                }
                // A process death can only leave staging data. All mutations are serialized.
                parent.listFiles()?.filter { it.name.startsWith("staging-") }?.forEach { it.deleteRecursively() }
                val temporary = Files.createTempDirectory(parent.toPath(), "staging-").toFile()
                try {
                    var downloaded = 0L
                    for (artifact in artifacts) {
                        val compressed = File(temporary, "${artifact.name}.gz")
                        val scope = coroutineContext
                        readSpeechDownloadArtifact(checkCurrentNetwork = {
                            scope.ensureActive()
                            checkNetwork(unmeteredOnly)
                        }) {
                            source.read(model, artifact) { input ->
                                writeVerified(input, compressed, artifact.compressedBytes, artifact.compressedSha256) { count ->
                                    scope.ensureActive()
                                    checkNetwork(unmeteredOnly)
                                    progress((downloaded + count).toFloat() / total * 0.95f)
                                }
                            }
                        }
                        GZIPInputStream(compressed.inputStream()).use { input ->
                            writeVerified(input, File(temporary, artifact.name), artifact.bytes, artifact.sha256) {
                                scope.ensureActive()
                            }
                        }
                        if (!compressed.delete()) throw SpeechException(SpeechError.Storage)
                        downloaded += artifact.compressedBytes
                    }
                    engine.withLock {
                        NativeSpeech.closeModel(openNative(model, temporary))
                    }
                    installation.withLock {
                        coroutineContext.ensureActive()
                        if (versionDirectory.exists() && !versionDirectory.deleteRecursively()) {
                            throw SpeechException(SpeechError.Storage)
                        }
                        Files.move(temporary.toPath(), versionDirectory.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    }
                    progress(1f)
                } catch (failure: IOException) {
                    throw SpeechException(SpeechError.Download, failure)
                } finally {
                    temporary.deleteRecursively()
                }
            }
        }

    suspend fun delete(model: SpeechModel) = withContext(Dispatchers.IO) {
        mutations.withLock {
            require(model in models)
            installation.withLock {
                if (!File(directory, model.id).deleteRecursively()) throw SpeechException(SpeechError.Storage)
            }
        }
    }

    suspend fun open(model: SpeechModel): Long = installation.withLock {
        try {
            if (!isInstalled(model)) throw SpeechException(SpeechError.ModelMissing)
            if (!isInstalled(model, verifyHash = true)) throw SpeechException(SpeechError.Integrity)
            coroutineContext.ensureActive()
            openNative(model, versionDirectory(model))
        } catch (failure: IOException) {
            throw SpeechException(SpeechError.Storage, failure)
        }
    }

    private fun openNative(model: SpeechModel, directory: File): Long {
        if (!NativeSpeech.available) throw SpeechException(SpeechError.Unsupported)
        return FileInputStream(File(directory, model.recognizer.name)).channel.use { asr ->
            FileInputStream(File(directory, model.vad.name)).channel.use { vad ->
                NativeSpeech.openModel(
                    asr.map(FileChannel.MapMode.READ_ONLY, 0, asr.size()),
                    vad.map(FileChannel.MapMode.READ_ONLY, 0, vad.size()),
                ).takeIf { it != 0L } ?: throw SpeechException(SpeechError.ModelIncompatible)
            }
        }
    }

    private fun versionDirectory(model: SpeechModel) = File(File(directory, model.id), model.revision)

    private fun isInstalled(model: SpeechModel, verifyHash: Boolean = false): Boolean {
        val installed = versionDirectory(model)
        return listOf(model.recognizer, model.vad).all { artifact ->
            val file = File(installed, artifact.name)
            file.isFile && file.length() == artifact.bytes &&
                (!verifyHash || file.inputStream().use { digest(it) } == artifact.sha256)
        }
    }

    private fun checkNetwork(unmeteredOnly: Boolean) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
            throw SpeechException(SpeechError.Network)
        }
        if (unmeteredOnly && !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            throw SpeechException(SpeechError.MeteredNetwork)
        }
    }

    private fun writeVerified(
        input: InputStream,
        file: File,
        bytes: Long,
        sha256: String,
        progress: (Long) -> Unit,
    ) {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        val output = writeSpeechStaging { file.outputStream() }
        Closeable { writeSpeechStaging(output::close) }.use {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                if (count > bytes) throw SpeechException(SpeechError.Integrity)
                digest.update(buffer, 0, read)
                writeSpeechStaging { output.write(buffer, 0, read) }
                progress(count)
            }
            writeSpeechStaging { output.fd.sync() }
        }
        if (count != bytes || digest.digest().hex() != sha256) throw SpeechException(SpeechError.Integrity)
    }

    private fun digest(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return digest.digest().hex()
            digest.update(buffer, 0, read)
        }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}

/** An interrupted read may fail before the next progress callback can check the active network. */
internal inline fun <T> readSpeechDownloadArtifact(checkCurrentNetwork: () -> Unit, read: () -> T): T =
    try {
        read()
    } catch (failure: IOException) {
        checkCurrentNetwork()
        throw SpeechException(SpeechError.Download, failure)
    }

/** Keep local staging failures distinct from exceptions thrown by the source or its stream. */
internal inline fun <T> writeSpeechStaging(write: () -> T): T =
    try {
        write()
    } catch (failure: IOException) {
        throw SpeechException(SpeechError.Storage, failure)
    }
