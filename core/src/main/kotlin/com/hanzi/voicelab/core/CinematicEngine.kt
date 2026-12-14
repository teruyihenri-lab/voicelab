package com.hanzi.voicelab.core

import java.util.Random
import kotlin.math.*

/** A stateful production bus. Speech, score, sub impacts and room share one clock.
 * No prerecorded dialogue or reference soundtrack. One instance per export. */
class CinematicSession(private val controls: MixControls = MixControls(), seed: Long = 83L) {
    private val sr = OUTPUT_RATE
    private val random = Random(seed)
    private val phase = DoubleArray(7) { random.nextDouble() * 2 * PI }
    private val roots = doubleArrayOf(55.0, 49.0, 65.406, 55.0)
    private var frame = 0L
    private var root = roots[0]
    private var vocalEnvelope = 0.0
    private var subLevel = 0.0
    private var padLevel = 0.0
    private var roomLevel = 0.0
    private var echoLevel = 0.0
    private var width = 1.0
    private var midEnergy = 1e-5
    private var sideEnergy = 1e-6
    private var busGain = 1.0
    private var padLeft = 0.0
    private var padRight = 0.0
    private var airLeft = 0.0
    private var airRight = 0.0
    private var airLowL = 0.0
    private var airLowR = 0.0
    private var impactPhase = 0.0
    private var impactAge = sr * 4
    private var impactStrength = 0.0
    private var impactNoise = 0.0
    private val roomBuffer = FloatArray(sr * 3)
    private var roomAt = 0
    private var roomLow = 0.0
    private var roomHigh = 0.0
    private val reflectionOffsets = Array(2) { IntArray(75) { j ->
        ((.019 + 1.40 * j / 74.0 + (random.nextDouble() - .5) * .014) * sr).toInt().coerceAtLeast(1)
    } }
    private val reflectionGains = Array(2) { ch -> DoubleArray(75) { j ->
        (if (random.nextBoolean()) 1.0 else -1.0) * exp(-4.6 * reflectionOffsets[ch][j] / (1.42 * sr))
    }.also { a -> val norm = sqrt(a.sumOf { it * it }); for (i in a.indices) a[i] /= norm } }
    private val roomNow = DoubleArray(2)
    private val roomPrev = DoubleArray(2)
    private var previousPreset = Presets.get("cold_intimate")
    private fun db(x: Double) = 10.0.pow(x / 20.0)
    private fun energy(x: FloatArray) = sqrt(x.fold(0.0) { a, v -> a + v.toDouble() * v } / max(1, x.size))
    private fun level(x: FloatArray, target: Double): FloatArray {
        val gain = target / max(energy(x), 1e-8)
        return FloatArray(x.size) { (x[it] * gain).toFloat() }
    }
    private fun convert(x: FloatArray, n: Int): FloatArray {
        require(x.isNotEmpty() && n > 0)
        if (x.size == n) return x.copyOf()
        return FloatArray(n) { i ->
            val pos = i.toDouble() * (x.size - 1) / max(1, n - 1)
            val j = pos.toInt(); val f = pos - j
            (x[j] * (1 - f) + x[min(j + 1, x.lastIndex)] * f).toFloat()
        }
    }
    private fun filter(x: FloatArray, cutoff: Double, hp: Boolean): FloatArray {
        val w = 2 * PI * cutoff.coerceIn(25.0, sr * .46) / sr
        val co = cos(w); val a = sin(w) / sqrt(2.0); val den = 1 + a
        val b0 = (if (hp) (1 + co) / 2 else (1 - co) / 2) / den
        val b1 = (if (hp) -(1 + co) else 1 - co) / den; val b2 = b0
        val a1 = -2 * co / den; val a2 = (1 - a) / den
        var z1 = 0.0; var z2 = 0.0
        return FloatArray(x.size) { i -> val v = x[i]; val y = b0 * v + z1
            z1 = b1 * v - a1 * y + z2; z2 = b2 * v - a2 * y; y.toFloat() }
    }
    private fun band(x: FloatArray, lo: Double, hi: Double) = filter(filter(x, lo, true), hi, false)
    private fun trim(audio: MonoAudio): FloatArray {
        val x = convert(audio.samples, max(1, (audio.samples.size.toLong() * sr / audio.rate).toInt()))
        require(energy(x) > 1e-6) { "Silent speech" }
        val hop = sr / 100
        var peak = 0f; for (s in x) peak = max(peak, abs(s))
        val threshold = max(.0012f, peak * .012f)
        var first = -1; var last = 0
        for (start in x.indices step hop) {
            var sum = 0.0; val end = min(start + hop, x.size)
            for (i in start until end) sum += x[i].toDouble() * x[i]
            if (sqrt(sum / (end - start)) > threshold) { if (first < 0) first = start; last = end }
        }
        if (first < 0) return x
        return x.copyOfRange(max(0, first - sr * 55 / 1000), min(x.size, last + sr * 130 / 1000))
    }
    private fun shapeVoice(raw: FloatArray, p: Preset, semitones: Double, target: Double): FloatArray {
        val shifted = if (abs(semitones) < .01) raw else AudioEngine.pitchShift(raw, semitones.coerceIn(-5.0, 5.0))
        val base = band(shifted, p.hp, p.lp)
        val body = band(base, 130.0, 330.0); val presence = band(base, 1700.0, 3900.0)
        val bg = db(p.body * controls.intensity) - 1; val pg = db(p.presence * controls.intensity) - 1
        for (i in base.indices) base[i] = (base[i] + body[i] * bg + presence[i] * pg).toFloat()
        val voiced = level(base, db(-22.0))
        val hop = sr * 8 / 1000; val blocks = (voiced.size + hop - 1) / hop
        val gains = DoubleArray(blocks); var env = 0.0
        for (b in 0 until blocks) {
            var peak = 0.0; for (i in b * hop until min(voiced.size, (b + 1) * hop)) peak = max(peak, abs(voiced[i].toDouble()))
            env += (peak - env) * if (peak > env) .68 else .11
            gains[b] = db(-max(0.0, 20 * log10(max(env, 1e-6)) - p.threshold) * (1 - 1 / p.ratio))
        }
        val drive = 1 + 3 * p.saturation * controls.intensity
        val bits = 2.0.pow((p.bitDepth - 1).toDouble())
        val mod = (p.modulation * controls.intensity).coerceIn(0.0, .95)
        for (i in voiced.indices) {
            val b = i / hop; val f = (i % hop).toDouble() / hop
            var v = tanh(voiced[i] * (gains[b] * (1 - f) + gains[min(b + 1, gains.lastIndex)] * f) * drive) / drive
            if (mod > 0) v *= (1 - mod + mod * sin(2 * PI * 65 * i / sr))
            if (p.bitDepth < 16) v = round(v * bits) / bits
            voiced[i] = v.toFloat()
        }
        // De-ess only the upper band; retain the intelligibility of the lead.
        val hiss = filter(voiced, 5600.0, true); var de = 0.0
        for (i in voiced.indices) { de = max(abs(hiss[i].toDouble()), de * .997); voiced[i] -= (hiss[i] * ((de - .035) * 2.0).coerceIn(0.0, .32)).toFloat() }
        val out = level(voiced, target)
        val fade = min(out.size / 2, sr * 12 / 1000)
        for (i in 0 until fade) { val g = i.toFloat() / max(1, fade); out[i] *= g; out[out.lastIndex-i] *= g }
        return out
    }
    /** Secondary performance, time-fitted at low gain; it is not speaker cloning. */
    private fun layer(audio: MonoAudio, leadSize: Int, p: Preset, sameVoice: Boolean): FloatArray {
        val raw = trim(audio); val ratio = raw.size.toDouble() / leadSize
        val fitted = convert(raw, leadSize)
        val correction = (-12 * log2(ratio) + if (sameVoice) -3.0 else -.6).coerceIn(-5.0, 5.0)
        return band(shapeVoice(fitted, p, correction, db(-38.0)), 190.0, 3500.0)
    }
    private fun readDelay(delay: Int): Double = roomBuffer[(roomAt - delay + roomBuffer.size) % roomBuffer.size].toDouble()
    private fun oscillator(i: Int, hz: Double): Double {
        phase[i] += 2 * PI * hz / sr
        if (phase[i] >= 2 * PI) phase[i] -= 2 * PI
        return sin(phase[i])
    }
    private fun trigger(p: Preset) { impactAge = 0; impactPhase = 0.0; impactStrength = p.impact * controls.intensity * controls.music }

    /** Render one performed segment plus the scored pause. Music and room continue across calls. */
    fun render(lead: MonoAudio, secondary: MonoAudio?, p: Preset, gapMs: Int,
               sameVoice: Boolean = false, finish: Boolean = false, accent: Boolean = true): StereoAudio {
        require(lead.samples.size.toLong() <= lead.rate * 60L)
        require(gapMs in 0..2000)
        val leadLevel = db(if (p.id == "sub_impact") -25.0 else -21.5)
        val voice = shapeVoice(trim(lead), p, controls.pitchSemitones, leadLevel)
        val shadow = secondary?.let { layer(it, voice.size, p, sameVoice) }
        return renderBus(voice, shadow, p, gapMs, false, finish, accent)
    }
    fun outro(seconds: Int): StereoAudio {
        require(seconds in 1..8)
        val p = Preset("outro", "Dark Outro", "Instrumental", music=1.0, musicLp=1100.0, bassFraction=.51, targetRms=-18.49, sideDb=-4.67, tail=1.4)
        return renderBus(FloatArray(seconds * sr), null, p, 0, true, true, false)
    }
    private fun renderBus(voice: FloatArray, shadow: FloatArray?, p: Preset, gapMs: Int,
                          instrumental: Boolean, finish: Boolean, accent: Boolean): StereoAudio {
        val n = voice.size + sr * gapMs / 1000
        val output = FloatArray(n * 2)
        val musicOn = p.music > 0 && controls.music > 0
        val leadRms = max(energy(voice), db(-24.0))
        val targetSub = if (musicOn) (leadRms * sqrt(p.bassFraction.coerceIn(.02, .83) / (1 - p.bassFraction.coerceIn(.02, .83))) * 1.70 * controls.bass * controls.music).coerceIn(0.0, .46) else 0.0
        val targetPad = if (musicOn) db(-21.0) * p.music * controls.music * (if (instrumental) 1.5 else 1.0) else 0.0
        val targetRoom = p.reverb * controls.space * controls.intensity
        val targetEcho = p.delayWet * controls.space * controls.intensity
        val sideTarget = db(p.sideDb)
        val stereoActive = musicOn || targetRoom > .001 || targetEcho > .001 || shadow != null
        val targetGain = db((p.targetRms + 20.0) * .50).coerceIn(.65, 1.45)
        val smooth = 1 - exp(-1.0 / (sr * .13))
        val voiceAttack = 1 - exp(-1.0 / (sr * .012)); val voiceRelease = 1 - exp(-1.0 / (sr * .24))
        val padFilter = 1 - exp(-2 * PI * p.musicLp.coerceIn(300.0, 5000.0) / sr)
        val airHi = 1 - exp(-2 * PI * 740.0 / sr); val airLo = 1 - exp(-2 * PI * 125.0 / sr)
        val roomHi = 1 - exp(-2 * PI * 4200.0 / sr); val roomLo = 1 - exp(-2 * PI * 180.0 / sr)
        val delaySamples = intArrayOf((p.delayMs * sr / 1000).toInt(), ((p.delayMs + 31) * sr / 1000).toInt())
        val prevDelay = intArrayOf((previousPreset.delayMs * sr / 1000).toInt(), ((previousPreset.delayMs + 31) * sr / 1000).toInt())
        val hitAt = if (p.impact > .5) min(voice.size / 3, sr * 300 / 1000) else (voice.size * .80).toInt()
        val shadowDelay = sr * 28 / 1000
        val finishFrames = min(n / 2, sr * 420 / 1000)
        for (i in 0 until n) {
            val dry = if (i < voice.size) voice[i].toDouble() else 0.0
            val layer = if (shadow != null && i >= shadowDelay && i-shadowDelay < shadow.size) shadow[i-shadowDelay].toDouble() else 0.0
            vocalEnvelope += (abs(dry) - vocalEnvelope) * if (abs(dry) > vocalEnvelope) voiceAttack else voiceRelease
            val duck = 1.0 / (1.0 + vocalEnvelope * 6.0)
            subLevel += (targetSub - subLevel) * smooth; padLevel += (targetPad - padLevel) * smooth
            roomLevel += (targetRoom - roomLevel) * smooth; echoLevel += (targetEcho - echoLevel) * smooth
            busGain += (targetGain - busGain) * smooth
            // Fixed diffuse room with 75 reflections per side, evaluated at 12 kHz.
            roomLow += (dry + layer * .55 - roomLow) * roomHi
            roomHigh += (roomLow - roomHigh) * roomLo
            roomBuffer[roomAt] = (roomLow - roomHigh).toFloat()
            if (frame % 4L == 0L) for (ch in 0..1) {
                roomPrev[ch] = roomNow[ch]; var v = 0.0
                for (j in 0 until 75) v += readDelay(reflectionOffsets[ch][j]) * reflectionGains[ch][j]
                roomNow[ch] = v
            }
            val interp = (frame % 4L) / 4.0
            val transition = (i / (sr * .18)).coerceIn(0.0, 1.0)
            val elapsed = frame.toDouble() / sr
            val chord = (frame / (sr * 4L) % roots.size).toInt()
            root += (roots[chord] - root) * .00011
            val subWave = oscillator(0, root); val subHarm = oscillator(1, root * 2)
            val a = oscillator(2, root * 1.5); val b = oscillator(3, root * 2.378414 * .998)
            val c = oscillator(4, root * 3 * 1.002); val d = oscillator(5, root * 2.378414 * 1.002)
            val e = oscillator(6, root * 3 * .998)
            val swell = .69 + .31 * sin(2 * PI * elapsed / 7.4 - .7).pow(2)
            val phrase = if (instrumental) 1.0 else .84 + .16 * sin(PI * (i.toDouble() / max(1,voice.size)).coerceIn(0.0,1.0))
            airLeft += (random.nextDouble() * 2 - 1 - airLeft) * airHi
            airRight += (random.nextDouble() * 2 - 1 - airRight) * airHi
            airLowL += (airLeft-airLowL)*airLo; airLowR += (airRight-airLowR)*airLo
            val padL = .44*a + .28*b + .18*c + .12*(2*a*a-1) + .09*(airLeft-airLowL)
            val padR = .44*a + .28*d + .18*e + .12*(2*a*a-1) + .09*(airRight-airLowR)
            padLeft += (padL-padLeft)*padFilter; padRight += (padR-padRight)*padFilter
            if (accent && p.impact > 0 && controls.music > 0 && i == hitAt) trigger(p)
            var hit = 0.0; var hitAir = 0.0
            if (impactAge < sr * 2) {
                val t = impactAge.toDouble() / sr
                impactPhase += 2 * PI * (43.0 + 62 * exp(-t / .11)) / sr
                val env = min(t / .009, 1.0) * exp(-t / .43)
                hit = sin(impactPhase) * env * impactStrength * .18 * controls.bass
                impactNoise += (random.nextDouble() * 2 - 1 - impactNoise) * .12
                hitAir = impactNoise * min(t / .005,1.0) * exp(-t / .14) * impactStrength * .08
                impactAge++
            }
            val sub = (.83 * subWave + .17 * subHarm) * subLevel * swell * (.55 + .45 * duck) * phrase + hit
            val backingL = padLeft * padLevel * swell * duck + sub + hitAir
            val backingR = padRight * padLevel * swell * duck + sub + hitAir
            val wetL = (roomPrev[0]*(1-interp)+roomNow[0]*interp)*roomLevel + (readDelay(prevDelay[0])*(1-transition)+readDelay(delaySamples[0])*transition)*echoLevel
            val wetR = (roomPrev[1]*(1-interp)+roomNow[1]*interp)*roomLevel + (readDelay(prevDelay[1])*(1-transition)+readDelay(delaySamples[1])*transition)*echoLevel
            val l = dry + layer * 1.10 + wetL + backingL
            val r = dry + layer * .70 + wetR + backingR
            val m = (l+r)*.5; val side = (l-r)*.5
            val stereoMeter = .00008
            midEnergy += (m*m-midEnergy)*stereoMeter
            sideEnergy += (side*side-sideEnergy)*stereoMeter
            val targetWidth = if(stereoActive) (sideTarget*sqrt(midEnergy/max(sideEnergy,1e-8))).coerceIn(.20,6.0) else 1.0
            width += (targetWidth-width)*smooth
            val s=side*width
            val startFade = (frame.toDouble() / (sr*.025)).coerceIn(0.0,1.0)
            val endFade = if (finish && finishFrames > 0) ((n-1-i).toDouble()/finishFrames).coerceIn(0.0,1.0) else 1.0
            // Soft peak protection preserves transient contrast and avoids hard clipping.
            fun limited(v: Double) = (tanh(v * busGain / .93) * .93 * startFade * endFade).toFloat()
            output[2*i] = limited(m+s); output[2*i+1] = limited(m-s)
            roomAt = (roomAt+1)%roomBuffer.size; frame++
        }
        previousPreset = p
        return StereoAudio(output)
    }
}
