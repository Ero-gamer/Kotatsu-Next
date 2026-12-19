package org.koitharu.kotatsu.reader.translate

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Reads the translated speech bubbles of a page aloud with the device's own text-to-speech engine.
 * Blocks are read in reading order: rows from top to bottom, and within a row right to left for
 * right-to-left reading, otherwise left to right.
 */
class BubbleSpeechController(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var generation = 0
    private var pending: Request? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking

    private data class Request(val texts: List<String>, val locale: Locale, val onUnavailable: () -> Unit)

    /** [onUnavailable] runs on the main thread when the engine or the language cannot be used. */
    fun speak(blocks: List<TranslatedBlock>, isRtl: Boolean, locale: Locale, onUnavailable: () -> Unit) {
        val texts = sortInReadingOrder(blocks, isRtl).map { it.translatedText.trim() }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return
        val request = Request(texts, locale, onUnavailable)
        synchronized(lock) {
            val engine = tts
            if (engine != null && isReady) {
                start(engine, request)
            } else {
                pending = request
                _isSpeaking.value = true
                if (engine == null) createEngine()
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            pending = null
            generation++
            tts?.stop()
            _isSpeaking.value = false
        }
    }

    fun shutdown() {
        synchronized(lock) {
            pending = null
            generation++
            tts?.stop()
            tts?.shutdown()
            tts = null
            isReady = false
            _isSpeaking.value = false
        }
    }

    private fun createEngine() {
        tts = TextToSpeech(appContext) { status ->
            synchronized(lock) {
                val engine = tts
                val request = pending
                pending = null
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    isReady = true
                    if (request != null) start(engine, request)
                } else {
                    _isSpeaking.value = false
                    engine?.shutdown()
                    tts = null
                    request?.onUnavailable?.let { android.os.Handler(appContext.mainLooper).post(it) }
                }
            }
        }
    }

    private fun start(engine: TextToSpeech, request: Request) {
        val languageResult = engine.setLanguage(request.locale)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            _isSpeaking.value = false
            android.os.Handler(appContext.mainLooper).post(request.onUnavailable)
            return
        }
        val token = ++generation
        val lastId = "bubble-${request.texts.lastIndex}-$token"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId == lastId) finish(token)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                // One failed utterance would leave the rest of the queue speaking out of context.
                engine.stop()
                finish(token)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                if (utteranceId == lastId) finish(token)
            }
        })
        engine.stop()
        _isSpeaking.value = true
        request.texts.forEachIndexed { index, text ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = engine.speak(text, queueMode, null, "bubble-$index-$token")
            if (result == TextToSpeech.ERROR) {
                engine.stop()
                _isSpeaking.value = false
                return
            }
        }
    }

    private fun finish(token: Int) {
        synchronized(lock) {
            if (generation == token) _isSpeaking.value = false
        }
    }

    companion object {

        /** Groups blocks into rows by vertical overlap, then orders each row horizontally. */
        fun sortInReadingOrder(blocks: List<TranslatedBlock>, isRtl: Boolean): List<TranslatedBlock> {
            if (blocks.size < 2) return blocks
            val rows = ArrayList<MutableList<TranslatedBlock>>()
            var rowBottom = 0f
            for (block in blocks.sortedBy { it.rect.top }) {
                val row = rows.lastOrNull()
                if (row != null && block.rect.top < rowBottom) {
                    row.add(block)
                    rowBottom = minOf(rowBottom, block.rect.bottom)
                } else {
                    rows.add(mutableListOf(block))
                    rowBottom = block.rect.bottom
                }
            }
            return rows.flatMap { row ->
                if (isRtl) row.sortedByDescending { it.rect.centerX() } else row.sortedBy { it.rect.centerX() }
            }
        }
    }
}
