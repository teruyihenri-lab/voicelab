package com.hanzi.voicelab.core

import kotlin.math.*

/** Independent DSP candidates calibrated from the free live browser Giant and Granite effects.
 * These are not the original algorithms or certified exact matches. No reference audio is bundled. */
internal object DeepReference {
    private const val HALF=64
    private data class Recipe(val semitones:Double,val dryMix:Double,val taps:DoubleArray)
    private val giant=Recipe(-5.0, 0.03, doubleArrayOf(
            0.000361885521496, 0.000366109666555, 0.0003757875118, 0.000388839281441, 0.000430152584022,
            0.000437018553936, 0.000472560705811, 0.00051006119569, 0.000551226825494, 0.000594943873764,
            0.00064101415925, 0.000684627779048, 0.000783874495999, 0.000794405507342, 0.000866331663189,
            0.000939707917726, 0.00102206415294, 0.00111406116897, 0.00121800347042, 0.00132325532863,
            0.00157454502894, 0.00160814698456, 0.00179305121254, 0.0019720897705, 0.00215492410136,
            0.00233421392326, 0.00250801786056, 0.00264663011158, 0.00308958978383, 0.00298733294876,
            0.00321357412813, 0.00341278006535, 0.00362170196375, 0.00383664385273, 0.00406238697888,
            0.00423311120609, 0.0051217014354, 0.0047598079198, 0.00512896563415, 0.00537863646626,
            0.00555760563047, 0.00562433682748, 0.0055671435647, 0.00522072389294, 0.00649988418962,
            0.00460628005849, 0.00450912314834, 0.00420049450046, 0.00391773957355, 0.00366976428097,
            0.00353083941133, 0.00307561980289, 0.00839910925442, 0.00412160266805, 0.00623241571361,
            0.00799728094136, 0.00996213895265, 0.0117321023479, 0.0130387450855, 0.00978829333077,
            0.0558232034588, 0.00188302764524, 0.0114546608725, 0.00953618644234, 0.927256017053
    ))
    private val granite=Recipe(-5.0, 0.07, doubleArrayOf(
            0.00028299005267, 0.000285383443314, 0.000288894467631, 0.000300044211853, 0.000321143908775,
            0.000334023488575, 0.000354983904104, 0.000381690564258, 0.000402348940284, 0.000424563413161,
            0.000436126878526, 0.000450498376915, 0.000475787081427, 0.000473092983382, 0.000485841607269,
            0.000516343829782, 0.000543454918087, 0.000594201968675, 0.000644505323521, 0.000732002004103,
            0.000876084551737, 0.000973590290959, 0.00112148900149, 0.00130862637232, 0.00146423050789,
            0.00163485262417, 0.001746400388, 0.00187853051452, 0.00207415282919, 0.00209949245548,
            0.0022000590017, 0.00237440145429, 0.00248810077731, 0.00267598016544, 0.00278681814804,
            0.00300798768245, 0.00342356807596, 0.00346074211857, 0.00362777591377, 0.00385312888205,
            0.00374948457294, 0.00356344656783, 0.00289132414593, 0.00217001748527, 0.00165855640319,
            4.76704327331e-05, -0.00124884394048, -0.00216877589037, -0.00346586128985, -0.00422126538554,
            -0.00532411959749, -0.00535265714833, -0.00330971395015, -0.00345475328719, -0.00146816831817,
            0.0027856374614, 0.00578609295156, 0.0105612742239, 0.0113919807526, 0.0145568397181,
            0.0304079203648, 0.015456986568, 0.00485032386249, 0.0713639267278, 0.819913839885
    ))
    private fun unitRms(x:FloatArray):FloatArray {
        val rms=sqrt(x.sumOf{it.toDouble()*it}/max(1,x.size)).coerceAtLeast(1e-12)
        return FloatArray(x.size){(x[it]/rms).toFloat()}
    }
    fun apply(raw:FloatArray,profile:CharacterVoice,strength:Double,pitch:(FloatArray,Double)->FloatArray,highpass:(FloatArray,Double)->FloatArray):FloatArray {
        require(strength in 0.0..1.0)
        if(raw.isEmpty()||strength==0.0)return raw.copyOf()
        val recipe=when(profile){CharacterVoice.GIANT->giant;CharacterVoice.GRANITE->granite;else->error("Unsupported deep profile")}
        val shifted=unitRms(highpass(pitch(raw,2.0.pow(recipe.semitones*strength/12.0)),35.0))
        val dry=unitRms(highpass(raw,1400.0));val mixed=FloatArray(raw.size){(shifted[it]+dry[it]*recipe.dryMix*strength).toFloat()}
        val out=FloatArray(mixed.size)
        for(i in mixed.indices){
            var v=recipe.taps[HALF]*mixed[i]
            for(k in 1..HALF){
                val a=if(i>=k)mixed[i-k] else 0f
                val b=if(i+k<mixed.size)mixed[i+k] else 0f
                v+=recipe.taps[HALF-k]*(a.toDouble()+b)
            }
            out[i]=(mixed[i]*(1-strength)+v*strength).toFloat()
        }
        require(out.all{it.isFinite()})
        return out
    }
}
