package com.hanzi.voicelab.core

import kotlin.math.*

/** Independent, local DSP recipes. Names are catalog references, not the site's original algorithms. */
data class FxRecipe(
    val pitch:Double=1.0,val hp:Double=45.0,val lp:Double=9500.0,val drive:Double=0.0,
    val ring:Double=0.0,val ringMix:Double=0.0,val trem:Double=0.0,val tremMix:Double=0.0,
    val echo:Double=0.0,val echoMix:Double=0.0,val room:Double=0.0,val roomMix:Double=0.0,
    val chorus:Double=0.0,val chorusMix:Double=0.0,val harmony:Double=1.0,val harmonyMix:Double=0.0,
    val bits:Int=16,val hold:Int=1,val noise:Double=0.0,val wah:Double=0.0,val gate:Double=0.0,
    val tone:Double=0.0,val toneMix:Double=0.0
)

enum class LocalEffect(val title:String,val recipe:FxRecipe) {
    ARCADE("Arcade",FxRecipe(pitch=1.18,hp=180.0,lp=4000.0,bits=6,hold=4,trem=12.0,tremMix=.15)),
    BACKTALK("Backtalk",FxRecipe(pitch=1.12,echo=105.0,echoMix=.34,harmony=.81,harmonyMix=.20)),
    BANSHEE("Banshee",FxRecipe(pitch=1.42,hp=220.0,lp=7600.0,ring=57.0,ringMix=.22,room=1.2,roomMix=.28)),
    BLEEP("Bleep",FxRecipe(hp=280.0,lp=3400.0,bits=5,hold=5,tone=950.0,toneMix=.70)),
    BULLHORN("Bullhorn",FxRecipe(hp=380.0,lp=3000.0,drive=2.8,room=.35,roomMix=.12)),
    CANYON("Canyon",FxRecipe(echo=280.0,echoMix=.46,room=1.6,roomMix=.25,lp=6600.0)),
    CATHEDRAL("Cathedral",FxRecipe(room=2.8,roomMix=.50,echo=88.0,echoMix=.16,lp=8200.0)),
    CAVERN("Cavern",FxRecipe(pitch=.88,room=2.1,roomMix=.46,echo=160.0,echoMix=.22,lp=4200.0)),
    CHIME("Chime",FxRecipe(pitch=1.12,harmony=1.5,harmonyMix=.27,ring=160.0,ringMix=.18,room=1.1,roomMix=.17)),
    CIRCUIT("Circuit",FxRecipe(hp=350.0,lp=4600.0,ring=85.0,ringMix=.55,bits=8,hold=3)),
    COCKPIT("Cockpit",FxRecipe(hp=260.0,lp=3200.0,drive=1.4,noise=.11,room=.25,roomMix=.12)),
    CYBORG("Cyborg",FxRecipe(pitch=.82,ring=42.0,ringMix=.45,drive=1.8,harmony=.70,harmonyMix=.20)),
    DREAD("Dread",FxRecipe(pitch=.66,lp=4300.0,trem=5.1,tremMix=.20,harmony=.76,harmonyMix=.24,room=1.0,roomMix=.20)),
    DRIVE_THRU("Drive-thru",FxRecipe(hp=460.0,lp=2250.0,drive=2.0,noise=.08,echo=47.0,echoMix=.10)),
    DROID("Droid",FxRecipe(hp=180.0,lp=6200.0,ring=105.0,ringMix=.65,bits=9,chorus=3.0,chorusMix=.18)),
    ELDER("Elder",FxRecipe(pitch=.83,lp=6200.0,trem=6.7,tremMix=.17,noise=.035)),
    GIANT("Giant",FxRecipe(pitch=.55,lp=5100.0,drive=.9,harmony=.74,harmonyMix=.25,room=.85,roomMix=.17)),
    GLITCH("Glitch",FxRecipe(bits=5,hold=6,gate=13.0,ring=33.0,ringMix=.25,echo=65.0,echoMix=.20)),
    GLOOP("Gloop",FxRecipe(pitch=.78,lp=3900.0,wah=3.3,chorus=4.5,chorusMix=.45)),
    GRANITE("Granite",FxRecipe(pitch=.70,lp=5700.0,drive=3.8,ring=27.0,ringMix=.16)),
    GREMLIN("Gremlin",FxRecipe(pitch=1.36,hp=150.0,drive=1.9,trem=8.5,tremMix=.20)),
    HACKER("Hacker",FxRecipe(pitch=.80,hp=180.0,lp=4900.0,ring=62.0,ringMix=.23,bits=10,noise=.05)),
    HALL("Hall",FxRecipe(room=1.4,roomMix=.40,lp=8700.0)),
    HALLWAY("Hallway",FxRecipe(room=.75,roomMix=.34,echo=105.0,echoMix=.24,lp=6200.0)),
    HARMONY("Harmony",FxRecipe(harmony=1.26,harmonyMix=.40,chorus=1.3,chorusMix=.16)),
    INFERNO("Inferno",FxRecipe(pitch=.65,drive=3.4,ring=33.0,ringMix=.24,noise=.07,room=.85,roomMix=.23)),
    LANDLINE("Landline",FxRecipe(hp=350.0,lp=3350.0,drive=.65,noise=.025)),
    LARK("Lark",FxRecipe(pitch=1.20,hp=120.0,lp=9500.0,harmony=1.33,harmonyMix=.12)),
    LEGION("Legion",FxRecipe(pitch=.89,harmony=.67,harmonyMix=.38,chorus=1.9,chorusMix=.42,room=1.25,roomMix=.24)),
    MAINFRAME("Mainframe",FxRecipe(pitch=.88,hp=140.0,ring=120.0,ringMix=.46,bits=12,echo=79.0,echoMix=.14)),
    MANTIS("Mantis",FxRecipe(pitch=1.18,ring=49.0,ringMix=.40,hp=280.0,lp=5900.0,trem=9.0,tremMix=.16)),
    MASKED("Masked",FxRecipe(pitch=.94,hp=100.0,lp=2250.0,drive=.80)),
    MONOTONE("Monotone",FxRecipe(pitch=.92,ring=78.0,ringMix=.28,tone=130.0,toneMix=.30,lp=4500.0)),
    MURMUR("Murmur",FxRecipe(pitch=.90,lp=1850.0,noise=.10,room=.5,roomMix=.13)),
    NEBULA("Nebula",FxRecipe(chorus=.65,chorusMix=.48,room=2.4,roomMix=.37,echo=210.0,echoMix=.22)),
    OGRE("Ogre",FxRecipe(pitch=.60,drive=2.1,lp=5200.0,harmony=.80,harmonyMix=.16)),
    ORBIT("Orbit",FxRecipe(chorus=2.3,chorusMix=.45,trem=1.6,tremMix=.35,echo=175.0,echoMix=.28)),
    OVERLORD("Overlord",FxRecipe(pitch=.71,harmony=.64,harmonyMix=.32,ring=26.0,ringMix=.12,room=1.7,roomMix=.33)),
    PIXIE("Pixie",FxRecipe(pitch=1.48,hp=180.0,harmony=1.26,harmonyMix=.20,room=.85,roomMix=.16)),
    QUAVER("Quaver",FxRecipe(chorus=7.1,chorusMix=.65,trem=7.1,tremMix=.26)),
    RIVET("Rivet",FxRecipe(pitch=.91,ring=180.0,ringMix=.40,drive=2.2,bits=10)),
    SHOWER("Shower",FxRecipe(room=.62,roomMix=.45,echo=32.0,echoMix=.23,hp=110.0)),
    SPRITE("Sprite",FxRecipe(pitch=1.32,hp=160.0,chorus=3.3,chorusMix=.20,echo=85.0,echoMix=.14)),
    SQUEAK("Squeak",FxRecipe(pitch=1.48,hp=300.0,lp=7800.0,drive=.40)),
    STADIUM("Stadium",FxRecipe(room=3.3,roomMix=.44,echo=325.0,echoMix=.32,hp=150.0)),
    STATIC("Static",FxRecipe(hp=210.0,lp=3800.0,noise=.28,bits=8,hold=3)),
    TINNY("Tinny",FxRecipe(hp=850.0,lp=5000.0,drive=.65)),
    TRIO("Trio",FxRecipe(harmony=.79,harmonyMix=.40,chorus=2.6,chorusMix=.40,room=.45,roomMix=.10)),
    UNDERSEA("Undersea",FxRecipe(lp=1300.0,wah=1.8,chorus=1.6,chorusMix=.45,room=.95,roomMix=.20)),
    VINYL("Vinyl",FxRecipe(hp=170.0,lp=4800.0,noise=.065,bits=11,chorus=.73,chorusMix=.20)),
    WAH("Wah",FxRecipe(hp=140.0,wah=2.4,drive=.60)),
    WALKIE("Walkie",FxRecipe(hp=420.0,lp=2700.0,drive=1.8,noise=.13,bits=10)),
    WIRELESS("Wireless",FxRecipe(hp=230.0,lp=5700.0,noise=.07,bits=12,trem=17.0,tremMix=.10)),
    WOBBLE("Wobble",FxRecipe(chorus=4.0,chorusMix=.77,trem=4.0,tremMix=.20)),
    WRAITH("Wraith",FxRecipe(pitch=.86,ring=31.0,ringMix=.18,harmony=1.38,harmonyMix=.24,room=2.2,roomMix=.42)),
    WYRM("Wyrm",FxRecipe(pitch=.57,lp=5800.0,drive=2.5,ring=23.0,ringMix=.18,echo=92.0,echoMix=.17)),
    XENON("Xenon",FxRecipe(ring=132.0,ringMix=.50,chorus=2.1,chorusMix=.30,room=.8,roomMix=.22)),
    ZOMBIE("Zombie",FxRecipe(pitch=.73,lp=4100.0,drive=1.5,noise=.07,trem=3.1,tremMix=.24)),
    ZORP("Zorp",FxRecipe(pitch=1.23,ring=91.0,ringMix=.43,wah=4.1,bits=8,hold=3))
}

object LocalEffects {
    private const val SR=24000
    private fun lowpass(x:FloatArray,hz:Double):FloatArray {
        val a=1-exp(-2*PI*hz.coerceIn(25.0,11000.0)/SR);var z=0.0
        return FloatArray(x.size){i->z+=a*(x[i]-z);z.toFloat()}
    }
    private fun highpass(x:FloatArray,hz:Double):FloatArray {val l=lowpass(x,hz);return FloatArray(x.size){x[it]-l[it]}}
    private fun sample(x:FloatArray,pos:Double):Double {if(pos<0||pos>=x.size-1)return 0.0;val i=pos.toInt();return x[i]+(x[i+1]-x[i])*(pos-i)}
    fun apply(dry:FloatArray,effect:LocalEffect,strength:Double,pitch:(FloatArray,Double)->FloatArray):FloatArray {
        require(strength in 0.0..1.0);if(strength==0.0||dry.isEmpty())return dry
        val r=effect.recipe;val shifted=pitch(dry,r.pitch);var x=lowpass(highpass(shifted,r.hp),r.lp)
        if(r.harmonyMix>0){val h=pitch(dry,r.harmony);x=FloatArray(x.size){(x[it]*(1-r.harmonyMix*.45)+sample(h,it-360.0)*r.harmonyMix).toFloat()}}
        if(r.chorusMix>0){val src=x;x=FloatArray(src.size){i->val d=SR*(.013+.007*sin(2*PI*r.chorus*i/SR));(src[i]*(1-r.chorusMix*.5)+sample(src,i-d)*r.chorusMix).toFloat()}}
        val rng=java.util.Random(0x564c4142L);var env=0.0;var z=0.0;var held=0.0
        val steps=2.0.pow(r.bits-1);val shaped=FloatArray(x.size){i->
            val t=i.toDouble()/SR;var v=x[i].toDouble();env+=if(abs(v)>env).025*(abs(v)-env) else .002*(abs(v)-env)
            if(r.wah>0){val hz=250+3400*(.5+.5*sin(2*PI*r.wah*t)).pow(2);val a=1-exp(-2*PI*hz/SR);z+=a*(v-z);v=.25*v+.75*z}
            if(r.drive>0)v=tanh(v*(1+r.drive))/tanh(1+r.drive)
            if(r.ringMix>0)v*=1-r.ringMix+r.ringMix*sin(2*PI*r.ring*t)
            if(r.tremMix>0)v*=1-r.tremMix+r.tremMix*(.5+.5*sin(2*PI*r.trem*t))
            if(r.gate>0)v*=if((t*r.gate)%1<.76)1.0 else .12
            if(r.toneMix>0)v=v*(1-r.toneMix)+env*sin(2*PI*r.tone*t)*r.toneMix
            if(r.noise>0)v+=(rng.nextDouble()*2-1)*env*r.noise
            if(r.bits<16||r.hold>1){if(i%r.hold==0)held=round(v*steps)/steps;v=held}
            v.toFloat()
        }
        x=shaped
        if(r.echoMix>0){val d=max(1,(r.echo*SR/1000).roundToInt());val out=FloatArray(x.size);for(i in out.indices){out[i]=(x[i]+if(i>=d)out[i-d]*r.echoMix else 0.0).toFloat()};x=out}
        if(r.roomMix>0){val src=x;val wet=FloatArray(src.size);for(ms in listOf(29.7,37.1,41.1,53.1)){val d=max(1,(ms*SR/1000*sqrt(r.room)).roundToInt());val ring=FloatArray(d);val feedback=10.0.pow(-3*d/(SR*r.room)).coerceAtMost(.87);var p=0;for(i in src.indices){val delayed=ring[p];ring[p]=(src[i]+delayed*feedback).toFloat();wet[i]+=delayed*.25f;if(++p==d)p=0}};x=FloatArray(src.size){(src[it]*(1-r.roomMix*.45)+wet[it]*r.roomMix).toFloat()}}
        val edge=min(x.size/2,SR/100);return FloatArray(x.size){i->val gain=if(edge==0)1.0 else min(1.0,min(i,x.lastIndex-i).toDouble()/edge);((dry[i]*(1-strength)+x[i]*strength)*gain).toFloat()}
    }
}
