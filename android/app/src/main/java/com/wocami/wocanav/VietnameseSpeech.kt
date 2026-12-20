package com.wocami.wocanav

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.wocami.wocanav.nav.VoiceOption
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** Shared by navigation, Settings and debug playback. All state belongs to the main looper. */
internal object VietnameseSpeech {
    val available = MutableStateFlow<Boolean?>(null)
    private val main = Handler(Looper.getMainLooper())
    private val owners = mutableSetOf<Any>()
    private val pending = ArrayDeque<String>()
    private var engine: TextToSpeech? = null
    private lateinit var audio: AudioManager
    private lateinit var settings: RideSettings
    private var serial = 0L
    private var current: String? = null
    private var lowPriority = false
    private var currentText = ""
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) stop() }, main).build()
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (current != null && !allowed()) stop()
        }
    }

    private fun allowed() = !settings.enabled(VoiceOption.BLUETOOTH) ||
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }

    fun acquire(owner: Any, context: Context) {
        if (owners.isEmpty()) {
            audio = context.applicationContext.getSystemService(AudioManager::class.java)
            settings = RideSettings(context.applicationContext)
            audio.registerAudioDeviceCallback(devices, main)
        }
        owners += owner
        if (engine != null && available.value != false) return
        engine?.shutdown()
        available.value = null
        val token = ++serial
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (token != serial) return@post
                val tts = engine ?: return@post
                val vi = Locale("vi", "VN")
                val ready = status == TextToSpeech.SUCCESS &&
                    tts.isLanguageAvailable(vi) >= TextToSpeech.LANG_AVAILABLE &&
                    tts.setLanguage(vi) >= TextToSpeech.LANG_AVAILABLE &&
                    tts.voice?.let { voice ->
                        voice.locale.language == vi.language &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
                    } == true &&
                    tts.setAudioAttributes(attributes) == TextToSpeech.SUCCESS
                available.value = ready
                if (ready) {
                    tts.setOnUtteranceProgressListener(listener)
                    playNext()
                } else {
                    pending.clear()
                    NavRuntime.record("Chưa có giọng đọc tiếng Việt. Kiểm tra cài đặt TTS.")
                }
            }
        }
    }

    fun release(owner: Any) {
        if (!owners.remove(owner) || owners.isNotEmpty()) return
        serial++
        stop()
        audio.unregisterAudioDeviceCallback(devices)
        engine?.shutdown()
        engine = null
        available.value = null
    }

    val busy get() = current != null || pending.isNotEmpty()

    // Never put a hazard behind an utterance in the TTS engine. The navigation
    // queue rechecks its position first. A new turn or camera may preempt it.
    fun sayHazard(text: String) {
        if (busy) return
        say(text)
        lowPriority = busy
    }

    fun say(text: String) {
        if (text.isBlank() || engine == null || available.value == false || !allowed()) return
        if (lowPriority) stop()
        if (pending.size >= 5) pending.removeFirst()
        pending.addLast(text)
        playNext()
    }

    private fun playNext() {
        val tts = engine ?: return
        if (current != null || available.value != true || pending.isEmpty()) return
        if (!allowed() || audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            pending.clear()
            return
        }
        val text = pending.removeFirst()
        val id = (++serial).toString()
        current = id
        currentText = text
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finish(id)
        else main.postDelayed(timeout, 20_000)
    }

    private val timeout = Runnable { stop() }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            main.post { if (current == utteranceId) NavRuntime.record("TTS: $currentText") }
        }
        override fun onDone(utteranceId: String) { main.post { finish(utteranceId) } }
        @Deprecated("Required on older engines")
        override fun onError(utteranceId: String) = onDone(utteranceId)
        override fun onError(utteranceId: String, errorCode: Int) {
            main.post {
                if (current != utteranceId) return@post
                NavRuntime.warn("Không đọc được cảnh báo TTS (mã $errorCode)")
                if (errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET) {
                    available.value = false
                    pending.clear()
                }
                finish(utteranceId)
            }
        }
        override fun onStop(utteranceId: String, interrupted: Boolean) = onDone(utteranceId)
    }

    private fun finish(id: String) {
        if (current != id) return
        main.removeCallbacks(timeout)
        current = null
        lowPriority = false
        currentText = ""
        audio.abandonAudioFocusRequest(focus)
        playNext()
    }

    fun stop() {
        lowPriority = false
        pending.clear()
        current?.let {
            engine?.stop()
            finish(it)
        }
    }
}
