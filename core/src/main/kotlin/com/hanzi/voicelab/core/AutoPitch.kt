package com.hanzi.voicelab.core

import kotlin.math.*

/** Independent implementation of the publicly documented pitch policy.
 * This does not establish neural model or audio equivalence. */
object AutoPitch {
    fun semitones(sourceHz:Double?, targetHz:Double, strength:Double=1.0):Double {
        require(targetHz.isFinite()&&targetHz>0.0&&strength in 0.0..1.0)
        if(sourceHz==null||!sourceHz.isFinite()||sourceHz<=0.0)return 0.0
        val gap=12.0*(ln(targetHz)-ln(sourceHz))/ln(2.0)
        return if(abs(gap)<4.0-1e-10)0.0 else gap.coerceIn(-12.0,12.0)*strength
    }
}
