package com.nekoplay.app.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.nekoplay.app.domain.DspSettings
import uniffi.nekoplay_core.NekoplayDsp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Media3 ExoPlayer [AudioProcessor] bridging decoded audio directly into Aeri's pure-Rust
 * DSP pipeline (`Eq -> Stereo -> Reverb -> Limiter`) via UniFFI (`NekoplayDsp`).
 *
 * Processes internally in IEEE-754 float32 inside Rust and outputs universal 16-bit PCM
 * (`ENCODING_PCM_16BIT`) so Android AudioTrack initializes reliably across all phones,
 * Bluetooth stacks, and emulators.
 */
@UnstableApi
class RustDspAudioProcessor : BaseAudioProcessor() {

    private val desiredSettings = AtomicReference(DspSettings())

    @Volatile
    private var rustDsp: NekoplayDsp? = null

    fun updateSettings(settings: DspSettings) {
        desiredSettings.set(settings)
        rustDsp?.let { applySettings(it, settings) }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.sampleRate == AudioProcessor.AudioFormat.NOT_SET.sampleRate ||
            inputAudioFormat.channelCount <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        val dsp = NekoplayDsp(
            sampleRate = inputAudioFormat.sampleRate.toUInt(),
            channels = inputAudioFormat.channelCount.toUShort()
        )
        applySettings(dsp, desiredSettings.get())
        rustDsp = dsp

        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            C.ENCODING_PCM_16BIT
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val dsp = rustDsp
        val settings = desiredSettings.get()
        val needsProcessing = dsp != null && (
            settings.eqEnabled ||
                settings.reverbAmount > 0 ||
                settings.crossfeed != "off" ||
                settings.mono ||
                settings.balance != 0 ||
                settings.limiterEnabled
            )

        // Fast zero-overhead pass-through when already PCM16 and all DSP effects are off.
        if (!needsProcessing && inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        // Convert incoming samples to little-endian float32 for Rust DSP.
        val sampleCount: Int
        val floatBytes: ByteArray = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT -> {
                sampleCount = remaining / 4
                ByteArray(remaining).also { inputBuffer.get(it) }
            }
            C.ENCODING_PCM_16BIT -> {
                sampleCount = remaining / 2
                val buf = ByteBuffer.allocate(sampleCount * 4).order(ByteOrder.LITTLE_ENDIAN)
                while (inputBuffer.remaining() >= 2) {
                    buf.putFloat(inputBuffer.short / 32768.0f)
                }
                buf.array()
            }
            else -> {
                inputBuffer.position(inputBuffer.limit())
                return
            }
        }

        val processedFloatBytes = if (needsProcessing && dsp != null) {
            runCatching { dsp.processPcmF32Le(floatBytes) }
                .onFailure { Log.w(TAG, "Rust DSP fallback pass-through: ${it.message}") }
                .getOrDefault(floatBytes)
        } else {
            floatBytes
        }

        // Convert float32 back to clamped 16-bit signed PCM for universal Android AudioTrack output.
        val floatReader = ByteBuffer.wrap(processedFloatBytes).order(ByteOrder.LITTLE_ENDIAN)
        val outputBuffer = replaceOutputBuffer(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val sample = floatReader.float.coerceIn(-1.0f, 1.0f)
            val pcm16 = (sample * 32767.0f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            outputBuffer.putShort(pcm16)
        }
        outputBuffer.flip()
    }

    override fun onReset() {
        rustDsp?.close()
        rustDsp = null
    }

    private fun applySettings(dsp: NekoplayDsp, s: DspSettings) {
        dsp.configureEq(s.eqEnabled, s.eqGainsDb, s.eqNoClip)
        dsp.configureStereo(s.crossfeed, s.mono, s.balance.toByte())
        dsp.configureReverb(s.reverbAmount.coerceIn(0, 100).toUByte(), s.reverbRoom)
        dsp.configureLimiter(s.limiterEnabled)
    }

    companion object {
        private const val TAG = "RustDspAudioProcessor"
    }
}
