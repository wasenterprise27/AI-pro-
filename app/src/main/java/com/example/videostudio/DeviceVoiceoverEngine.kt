package com.example.videostudio

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class DeviceTtsDiscoveryState(
    val ready: Boolean = false,
    val error: String? = null,
    val availableVoices: List<DeviceVoiceOption> = emptyList(),
    val missingAccents: List<String> = emptyList()
)

class DeviceVoiceoverEngine(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private val installedVoicesMap = mutableMapOf<String, Voice>()

    private val _discoveryState = MutableStateFlow(DeviceTtsDiscoveryState())
    val discoveryState: StateFlow<DeviceTtsDiscoveryState> = _discoveryState.asStateFlow()

    private val _isPlayingAudio = MutableStateFlow(false)
    val isPlayingAudio: StateFlow<Boolean> = _isPlayingAudio.asStateFlow()

    fun initialize() {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                inspectInstalledVoices()
            } else {
                _discoveryState.value = DeviceTtsDiscoveryState(
                    ready = false,
                    error = "Device Text-to-Speech engine is unavailable (code $status)."
                )
            }
        }
    }

    private fun inspectInstalledVoices() {
        val engine = tts ?: return
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        installedVoicesMap.clear()

        val targetAccents = linkedMapOf(
            "en-US" to "US English",
            "en-GB" to "UK English",
            "en-NG" to "Nigerian English"
        )
        val foundOptions = mutableListOf<DeviceVoiceOption>()
        val missingAccents = mutableListOf<String>()

        targetAccents.forEach { (localeTag, accentLabel) ->
            val locale = Locale.forLanguageTag(localeTag)
            val matched = voices.filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    voice.locale.language.equals(locale.language, ignoreCase = true) &&
                    voice.locale.country.equals(locale.country, ignoreCase = true)
            }
            if (matched.isNotEmpty()) {
                matched.take(3).forEachIndexed { idx, voice ->
                    installedVoicesMap[voice.name] = voice
                    foundOptions.add(
                        DeviceVoiceOption(
                            voiceName = voice.name,
                            localeTag = localeTag,
                            accentLabel = accentLabel,
                            displayLabel = "$accentLabel #${idx + 1} (${voice.locale.displayName})"
                        )
                    )
                }
            } else {
                val langCheck = engine.isLanguageAvailable(locale)
                if (langCheck >= TextToSpeech.LANG_AVAILABLE) {
                    val syntheticKey = "locale:$localeTag"
                    foundOptions.add(
                        DeviceVoiceOption(
                            voiceName = syntheticKey,
                            localeTag = localeTag,
                            accentLabel = accentLabel,
                            displayLabel = "$accentLabel (System Locale)"
                        )
                    )
                } else {
                    missingAccents.add("$accentLabel ($localeTag)")
                }
            }
        }

        // Fall back to any installed English voice if specific country voice isn't installed
        if (foundOptions.isEmpty()) {
            voices.filter { it.locale.language.equals("en", ignoreCase = true) }
                .take(4)
                .forEachIndexed { idx, v ->
                    installedVoicesMap[v.name] = v
                    foundOptions.add(
                        DeviceVoiceOption(
                            voiceName = v.name,
                            localeTag = v.locale.toLanguageTag(),
                            accentLabel = v.locale.displayCountry.ifBlank { "English" },
                            displayLabel = "English #${idx + 1} (${v.locale.displayName})"
                        )
                    )
                }
        }

        _discoveryState.value = DeviceTtsDiscoveryState(
            ready = true,
            error = if (foundOptions.isEmpty()) "No offline English voices installed on this device." else null,
            availableVoices = foundOptions,
            missingAccents = missingAccents
        )
    }

    suspend fun synthesizeToWavFile(
        text: String,
        option: DeviceVoiceOption,
        speakingRate: Float,
        pitch: Float
    ): Result<File> = withContext(Dispatchers.Main) {
        val engine = tts ?: return@withContext Result.failure(IllegalStateException("TTS engine not initialized."))
        if (!_discoveryState.value.ready) {
            return@withContext Result.failure(IllegalStateException(_discoveryState.value.error ?: "TTS engine is still loading."))
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter narration script text first."))
        }

        val voiceObj = installedVoicesMap[option.voiceName]
        if (voiceObj != null) {
            engine.voice = voiceObj
        } else {
            engine.language = Locale.forLanguageTag(option.localeTag)
        }
        engine.setSpeechRate(speakingRate.coerceIn(0.5f, 2.0f))
        engine.setPitch(pitch.coerceIn(0.5f, 2.0f))

        val outDir = File(context.filesDir, "video_studio/voiceovers").apply { mkdirs() }
        val outFile = File(outDir, "vo_device_${UUID.randomUUID()}.wav")
        val utteranceId = "utt_${UUID.randomUUID()}"

        suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        if (outFile.exists() && outFile.length() > 44L) {
                            cont.resume(Result.success(outFile))
                        } else {
                            cont.resume(Result.failure(IllegalStateException("Generated audio file was empty.")))
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("Device TTS synthesis failed.")))
                    }
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("Device TTS synthesis failed (error $errorCode).")))
                    }
                }
            })

            val params = Bundle()
            val res = engine.synthesizeToFile(cleanText, params, outFile, utteranceId)
            if (res != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(Result.failure(IllegalStateException("TextToSpeech failed to queue synthesis.")))
            }
        }
    }

    fun saveCloudAudioBytesToFile(audioBytes: ByteArray, mimeType: String, label: String): File {
        val outDir = File(context.filesDir, "video_studio/voiceovers").apply { mkdirs() }
        val ext = if (mimeType.contains("wav", ignoreCase = true)) "wav" else "mp3"
        val cleanLabel = label.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "cloud_vo" }
        val file = File(outDir, "${cleanLabel}_${System.currentTimeMillis()}.$ext")
        file.writeBytes(audioBytes)
        return file
    }

    fun playAudioFile(file: File, onError: (String) -> Unit) {
        stopAudioPlayback()
        if (!file.exists()) {
            onError("Voiceover file missing.")
            return
        }
        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    _isPlayingAudio.value = false
                    stopAudioPlayback()
                }
                setOnErrorListener { _, what, extra ->
                    _isPlayingAudio.value = false
                    onError("Audio playback error ($what/$extra).")
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            _isPlayingAudio.value = true
        } catch (e: Exception) {
            _isPlayingAudio.value = false
            onError("Unable to play voiceover audio: ${e.message}")
        }
    }

    fun stopAudioPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _isPlayingAudio.value = false
    }

    fun release() {
        stopAudioPlayback()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
