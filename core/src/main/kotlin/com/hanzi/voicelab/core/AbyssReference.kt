package com.hanzi.voicelab.core

import kotlin.math.*

/** Independently calibrated DSP candidate from a public browser Abyss recording.
 * Fixed -10 semitone shift and symmetric 129-tap equalizer. Not the original
 * algorithm, and not certified for exact or cross-speaker acoustic equivalence.
 * No audio samples, third-party model weights, or network access are required. */
internal object AbyssReference {
    private const val HALF=64
    private val taps=doubleArrayOf(
        0.000251052748737, 0.000251856319877, 0.00025253541088, 0.000282722988106, 0.000312981296348,
        0.000325751123367, 0.000331587939213, 0.000372535627464, 0.000409900617201, 0.000430845998497,
        0.000439066810242, 0.000498981991878, 0.000549885565003, 0.000549540935829, 0.00052326986013,
        0.000580201224532, 0.000631556700815, 0.000649972609801, 0.000649204576504, 0.000793956449846,
        0.000929822681751, 0.000947361017428, 0.000903094795823, 0.00105326657871, 0.00116468460183,
        0.00115942516752, 0.00106271001383, 0.00126067875727, 0.00138760531236, 0.0012015411842,
        0.000858862668966, 0.000979483266388, 0.00105083791783, 0.000922603274491, 0.000674014372365,
        0.00119797615492, 0.0016470943462, 0.00143685176215, 0.000875728281303, 0.00133850751014,
        0.00157794353593, 0.00117411576878, 0.000254169866148, 0.000949820702354, 0.00127669691588,
        -0.000166683547067, -0.00257076531291, -0.00223075210302, -0.00210532304813, -0.00318845252766,
        -0.00508475139052, -0.00133401060511, 0.00255757170222, 0.00172310565377, -0.00221994456664,
        0.00412178821748, 0.0100694105474, 0.00962067115012, 0.000814976282252, 0.0238502861148,
        0.0545301737208, 0.0344827426372, -0.124642634213, -0.180277272953, 1.35114258268
    )
    fun apply(raw:FloatArray,strength:Double,pitch:(FloatArray,Double)->FloatArray,highpass:(FloatArray)->FloatArray):FloatArray {
        require(strength in 0.0..1.0)
        if(raw.isEmpty()||strength==0.0)return raw.copyOf()
        val shifted=highpass(pitch(raw,2.0.pow(-10.0*strength/12.0)))
        val out=FloatArray(shifted.size)
        for(i in shifted.indices){
            var v=taps[HALF]*shifted[i]
            for(k in 1..HALF){
                val a=if(i>=k)shifted[i-k] else 0f
                val b=if(i+k<shifted.size)shifted[i+k] else 0f
                v+=taps[HALF-k]*(a.toDouble()+b)
            }
            out[i]=(shifted[i]*(1-strength)+v*strength).toFloat()
        }
        require(out.all{it.isFinite()})
        return out
    }
}
