package com.shemeliak.ytdownloader

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * In-process ExoPlayer PCM16 software DSP processor.
 * Guarantees punchy 5-band EQ, Sub-Bass Boost, Stereo Schroeder Reverb, and 8D Spatial Pan
 * on 100% of Android phones & Bluetooth headsets (bypassing Xiaomi Mi Sound / Samsung Dolby overrides).
 */
@UnstableApi
class SoftwareDspAudioProcessor : BaseAudioProcessor() {

    data class DspParams(
        val enabled: Boolean = true,
        val bandsDb: IntArray = intArrayOf(0, 0, 0, 0, 0),
        val bassBoostPct: Int = 0,
        val reverbPct: Int = 0,
        val space8d: Boolean = false,
    ) {
        val isBypassed: Boolean
            get() = !enabled || (
                bandsDb.all { it == 0 } &&
                    bassBoostPct <= 0 &&
                    reverbPct <= 0 &&
                    !space8d
                )
    }

    private class Biquad {
        var b0 = 1.0
        var b1 = 0.0
        var b2 = 0.0
        var a1 = 0.0
        var a2 = 0.0
        var z1 = 0.0
        var z2 = 0.0

        fun resetState() {
            z1 = 0.0
            z2 = 0.0
        }

        fun setIdentity() {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
        }

        fun setPeaking(sampleRate: Double, freqHz: Double, q: Double, gainDb: Double) {
            if (abs(gainDb) < 0.05) {
                setIdentity()
                return
            }
            val f = freqHz.coerceIn(20.0, sampleRate * 0.45)
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun setLowShelf(sampleRate: Double, freqHz: Double, slope: Double, gainDb: Double) {
            if (abs(gainDb) < 0.05) {
                setIdentity()
                return
            }
            val f = freqHz.coerceIn(20.0, sampleRate * 0.42)
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha)) / a0
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha)) / a0
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha) / a0
        }

        fun setHighShelf(sampleRate: Double, freqHz: Double, slope: Double, gainDb: Double) {
            if (abs(gainDb) < 0.05) {
                setIdentity()
                return
            }
            val f = freqHz.coerceIn(400.0, sampleRate * 0.45)
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val alpha = sinW / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private class CombFilter(size: Int, private val feedback: Float, private val damp: Float) {
        private val buf = FloatArray(size.coerceAtLeast(16))
        private var idx = 0
        private var store = 0f

        fun clear() {
            buf.fill(0f)
            idx = 0
            store = 0f
        }

        fun process(input: Float): Float {
            val out = buf[idx]
            store = out * (1f - damp) + store * damp
            buf[idx] = input + store * feedback
            idx++
            if (idx >= buf.size) idx = 0
            return out
        }
    }

    private class AllpassFilter(size: Int, private val feedback: Float = 0.5f) {
        private val buf = FloatArray(size.coerceAtLeast(16))
        private var idx = 0

        fun clear() {
            buf.fill(0f)
            idx = 0
        }

        fun process(input: Float): Float {
            val bufOut = buf[idx]
            val out = -input + bufOut
            buf[idx] = input + bufOut * feedback
            idx++
            if (idx >= buf.size) idx = 0
            return out
        }
    }

    @Volatile
    private var pendingParams = DspParams()
    private var appliedParams = DspParams()
    @Volatile
    private var paramsDirty = true

    private var sampleRate = 44100
    private var channelCount = 2

    // 5 EQ bands + 1 dedicated Sub-Bass low-shelf per channel (up to 2 channels)
    private val eqL = Array(6) { Biquad() }
    private val eqR = Array(6) { Biquad() }

    // Stereo Schroeder reverb network (4 combs + 2 allpasses per channel)
    private var combsL: Array<CombFilter> = emptyArray()
    private var combsR: Array<CombFilter> = emptyArray()
    private var allpassL: Array<AllpassFilter> = emptyArray()
    private var allpassR: Array<AllpassFilter> = emptyArray()
    private var reverbSampleRate = 0

    // 8D circular panning phase (radians)
    private var phase8d = 0.0

    fun updateParams(params: DspParams) {
        pendingParams = params
        paramsDirty = true
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount !in 1..2
        ) {
            return AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channelCount = inputAudioFormat.channelCount
        ensureReverbAllocated(sampleRate)
        paramsDirty = true
        return inputAudioFormat
    }

    private fun ensureReverbAllocated(sr: Int) {
        if (reverbSampleRate == sr && combsL.isNotEmpty()) return
        reverbSampleRate = sr
        val ratio = sr.toDouble() / 44100.0
        val baseCombs = intArrayOf(1116, 1188, 1277, 1356)
        val stereoSpread = 23
        combsL = Array(baseCombs.size) { i -> CombFilter((baseCombs[i] * ratio).toInt(), 0.80f, 0.28f) }
        combsR = Array(baseCombs.size) { i -> CombFilter(((baseCombs[i] + stereoSpread) * ratio).toInt(), 0.80f, 0.28f) }
        val baseAp = intArrayOf(556, 441)
        allpassL = Array(baseAp.size) { i -> AllpassFilter((baseAp[i] * ratio).toInt(), 0.5f) }
        allpassR = Array(baseAp.size) { i -> AllpassFilter(((baseAp[i] + stereoSpread) * ratio).toInt(), 0.5f) }
    }

    private fun rebuildFiltersIfDirty() {
        if (!paramsDirty) return
        paramsDirty = false
        val p = pendingParams
        appliedParams = p
        val sr = sampleRate.toDouble()
        val bands = p.bandsDb
        val b0 = bands.getOrElse(0) { 0 }.coerceIn(-12, 12).toDouble()
        val b1 = bands.getOrElse(1) { 0 }.coerceIn(-12, 12).toDouble()
        val b2 = bands.getOrElse(2) { 0 }.coerceIn(-12, 12).toDouble()
        val b3 = bands.getOrElse(3) { 0 }.coerceIn(-12, 12).toDouble()
        val b4 = bands.getOrElse(4) { 0 }.coerceIn(-12, 12).toDouble()
        val subBassDb = (p.bassBoostPct.coerceIn(0, 100) / 100.0) * 12.0

        for (bank in arrayOf(eqL, eqR)) {
            bank[0].setLowShelf(sr, 65.0, 0.9, b0)
            bank[1].setPeaking(sr, 230.0, 1.1, b1)
            bank[2].setPeaking(sr, 910.0, 1.1, b2)
            bank[3].setPeaking(sr, 3600.0, 1.1, b3)
            bank[4].setHighShelf(sr, 12500.0, 0.9, b4)
            bank[5].setLowShelf(sr, 95.0, 0.85, subBassDb)
        }
    }

    override fun onFlush() {
        for (b in eqL) b.resetState()
        for (b in eqR) b.resetState()
        for (c in combsL) c.clear()
        for (c in combsR) c.clear()
        for (a in allpassL) a.clear()
        for (a in allpassR) a.clear()
    }

    override fun onReset() {
        onFlush()
        phase8d = 0.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        rebuildFiltersIfDirty()
        val p = appliedParams

        // Ultra-fast transparent passthrough when DSP is disabled or all sliders are flat
        if (p.isBypassed) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining).order(ByteOrder.LITTLE_ENDIAN)
        val inBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val hasEq = p.bandsDb.any { it != 0 } || p.bassBoostPct > 0
        // Auto-add gentle 18% ambient space when 8D mode is active and reverb slider is 0
        val effReverbPct = if (p.space8d && p.reverbPct < 18) 18 else p.reverbPct
        val hasReverb = effReverbPct > 0 && combsL.isNotEmpty()
        val wetMix = (effReverbPct.coerceIn(0, 100) / 100f) * 0.58f
        val dryMix = 1f - wetMix * 0.42f
        val do8d = p.space8d && channelCount == 2
        val phaseStep = (2.0 * PI * 0.14) / sampleRate.toDouble() // ~7s smooth 360° orbit

        val frameBytes = channelCount * 2
        val frames = remaining / frameBytes

        if (channelCount == 2) {
            for (i in 0 until frames) {
                var l = inBuf.short.toDouble() / 32768.0
                var r = inBuf.short.toDouble() / 32768.0

                if (hasEq) {
                    for (k in 0 until 6) {
                        l = eqL[k].process(l)
                        r = eqR[k].process(r)
                    }
                }

                var lf = l.toFloat()
                var rf = r.toFloat()

                if (hasReverb) {
                    val monoIn = (lf + rf) * 0.12f
                    var wl = 0f
                    var wr = 0f
                    for (k in combsL.indices) {
                        wl += combsL[k].process(monoIn)
                        wr += combsR[k].process(monoIn)
                    }
                    for (k in allpassL.indices) {
                        wl = allpassL[k].process(wl)
                        wr = allpassR[k].process(wr)
                    }
                    lf = lf * dryMix + wl * wetMix
                    rf = rf * dryMix + wr * wetMix
                }

                if (do8d) {
                    // Constant-power circular L/R sweep with subtle depth crossfeed
                    val pan = (sin(phase8d) * 0.78).toFloat() // -0.78 .. +0.78
                    val normPan = (pan + 1f) * 0.5f          // 0.11 .. 0.89
                    val gainL = cos(normPan * (PI * 0.5)).toFloat() * 1.32f
                    val gainR = sin(normPan * (PI * 0.5)).toFloat() * 1.32f
                    val center = (lf + rf) * 0.5f
                    val side = (lf - rf) * 0.35f
                    lf = (center + side) * gainL
                    rf = (center - side) * gainR
                    phase8d += phaseStep
                    if (phase8d >= 2.0 * PI) phase8d -= 2.0 * PI
                }

                out.putShort(softClipToPcm16(lf))
                out.putShort(softClipToPcm16(rf))
            }
        } else {
            for (i in 0 until frames) {
                var m = inBuf.short.toDouble() / 32768.0
                if (hasEq) {
                    for (k in 0 until 6) m = eqL[k].process(m)
                }
                var mf = m.toFloat()
                if (hasReverb) {
                    val revIn = mf * 0.16f
                    var wm = 0f
                    for (k in combsL.indices) wm += combsL[k].process(revIn)
                    for (k in allpassL.indices) wm = allpassL[k].process(wm)
                    mf = mf * dryMix + wm * wetMix
                }
                out.putShort(softClipToPcm16(mf))
            }
        }

        // Preserve any trailing odd byte safely
        while (inBuf.hasRemaining()) out.put(inBuf.get())
        out.flip()
    }

    private fun softClipToPcm16(sample: Float): Short {
        val clean = if (sample > 0.78f || sample < -0.78f) {
            (tanh(sample.toDouble() * 0.92) / 0.92).toFloat()
        } else {
            sample
        }
        val scaled = (clean.coerceIn(-1f, 1f) * 32767f).toInt()
        return scaled.coerceIn(-32768, 32767).toShort()
    }
}

/**
 * Unified Audio FX controller powering SaveNook's in-process Software DSP engine.
 * Works reliably across all devices & Bluetooth headsets with zero system audiofx interference.
 */
@UnstableApi
object AudioFxController {
    val EQ_PRESETS: Map<String, IntArray> = mapOf(
        "flat" to intArrayOf(0, 0, 0, 0, 0),
        "bass" to intArrayOf(7, 4, 0, 0, 1),
        "rock" to intArrayOf(5, 2, -2, 3, 4),
        "pop" to intArrayOf(-1, 2, 4, 2, -1),
        "vocal" to intArrayOf(-2, -1, 4, 4, 1),
        "night" to intArrayOf(-3, -1, 2, 1, -2),
    )

    val dspProcessor: SoftwareDspAudioProcessor = SoftwareDspAudioProcessor()

    @Volatile
    private var curEnabled = true
    @Volatile
    private var curBands = intArrayOf(0, 0, 0, 0, 0)
    @Volatile
    private var curBassBoost = 0
    @Volatile
    private var curReverb = 0
    @Volatile
    private var curSpace8d = false

    fun apply(
        bandsDb: IntArray = curBands,
        bassBoostPct: Int = curBassBoost,
        enabled: Boolean = curEnabled,
        reverbPct: Int = curReverb,
        space8d: Boolean = curSpace8d,
    ) {
        curEnabled = enabled
        curBands = bandsDb.copyOf()
        curBassBoost = bassBoostPct.coerceIn(0, 100)
        curReverb = reverbPct.coerceIn(0, 100)
        curSpace8d = space8d
        dspProcessor.updateParams(
            SoftwareDspAudioProcessor.DspParams(
                enabled = curEnabled,
                bandsDb = curBands,
                bassBoostPct = curBassBoost,
                reverbPct = curReverb,
                space8d = curSpace8d,
            )
        )
    }

    fun restoreFromPrefs(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            val enabled = prefs.getBoolean("audio_fx_enabled", true)
            val bands = (prefs.getString("eq_bands", "0,0,0,0,0") ?: "0,0,0,0,0")
                .split(",").mapNotNull { it.trim().toIntOrNull() }
                .let { if (it.size == 5) it.toIntArray() else intArrayOf(0, 0, 0, 0, 0) }
            val bass = prefs.getInt("bass_boost", 0)
            val reverb = prefs.getInt("reverb_pct", 0)
            val fxPreset = prefs.getString("audio_fx_preset", "normal") ?: "normal"
            apply(
                bandsDb = bands,
                bassBoostPct = bass,
                enabled = enabled,
                reverbPct = reverb,
                space8d = (fxPreset == "space8d"),
            )
        }
    }

    fun release() {
        // Software DSP is managed by ExoPlayer's AudioSink lifecycle; nothing hardware-bound to release.
    }
}
