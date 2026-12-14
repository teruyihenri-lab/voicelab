package com.hanzi.voicelab.core

import sonic.Sonic
import kotlin.math.*

/** Independent local character processing; not code or weights from VoiceChange.io.
 * VENOM_DSP is deliberately named as an approximation, not a neural RVC model. */
enum class CharacterVoice(val title:String, val description:String, val localEffect:LocalEffect?=null) {
    NONE("No character effect", "Unchanged base TTS"),
    ABYSS("Abyss-style (DSP)", "Extremely deep, dark resonance; timing retained"),
    VENOM_RVC("Venom (neural RVC)", "Community VenomMovieV8 model, offline"),
    VENOM_DSP("Venom-style (DSP demo)", "Rough layered monster voice; not RVC"),
    ARCADE("Arcade (DSP)", "Independent local effect", LocalEffect.ARCADE),
    BACKTALK("Backtalk (DSP)", "Independent local effect", LocalEffect.BACKTALK),
    BANSHEE("Banshee (DSP)", "Independent local effect", LocalEffect.BANSHEE),
    BLEEP("Bleep (DSP)", "Independent local effect", LocalEffect.BLEEP),
    BULLHORN("Bullhorn (DSP)", "Independent local effect", LocalEffect.BULLHORN),
    CANYON("Canyon (DSP)", "Independent local effect", LocalEffect.CANYON),
    CATHEDRAL("Cathedral (DSP)", "Independent local effect", LocalEffect.CATHEDRAL),
    CAVERN("Cavern (DSP)", "Independent local effect", LocalEffect.CAVERN),
    CHIME("Chime (DSP)", "Independent local effect", LocalEffect.CHIME),
    CIRCUIT("Circuit (DSP)", "Independent local effect", LocalEffect.CIRCUIT),
    COCKPIT("Cockpit (DSP)", "Independent local effect", LocalEffect.COCKPIT),
    CYBORG("Cyborg (DSP)", "Independent local effect", LocalEffect.CYBORG),
    DREAD("Dread (DSP)", "Independent local effect", LocalEffect.DREAD),
    DRIVE_THRU("Drive-thru (DSP)", "Independent local effect", LocalEffect.DRIVE_THRU),
    DROID("Droid (DSP)", "Independent local effect", LocalEffect.DROID),
    ELDER("Elder (DSP)", "Independent local effect", LocalEffect.ELDER),
    GIANT("Giant (DSP)", "Independent local effect", LocalEffect.GIANT),
    GLITCH("Glitch (DSP)", "Independent local effect", LocalEffect.GLITCH),
    GLOOP("Gloop (DSP)", "Independent local effect", LocalEffect.GLOOP),
    GRANITE("Granite (DSP)", "Independent local effect", LocalEffect.GRANITE),
    GREMLIN("Gremlin (DSP)", "Independent local effect", LocalEffect.GREMLIN),
    HACKER("Hacker (DSP)", "Independent local effect", LocalEffect.HACKER),
    HALL("Hall (DSP)", "Independent local effect", LocalEffect.HALL),
    HALLWAY("Hallway (DSP)", "Independent local effect", LocalEffect.HALLWAY),
    HARMONY("Harmony (DSP)", "Independent local effect", LocalEffect.HARMONY),
    INFERNO("Inferno (DSP)", "Independent local effect", LocalEffect.INFERNO),
    LANDLINE("Landline (DSP)", "Independent local effect", LocalEffect.LANDLINE),
    LARK("Lark (DSP)", "Independent local effect", LocalEffect.LARK),
    LEGION("Legion (DSP)", "Independent local effect", LocalEffect.LEGION),
    MAINFRAME("Mainframe (DSP)", "Independent local effect", LocalEffect.MAINFRAME),
    MANTIS("Mantis (DSP)", "Independent local effect", LocalEffect.MANTIS),
    MASKED("Masked (DSP)", "Independent local effect", LocalEffect.MASKED),
    MONOTONE("Monotone (DSP)", "Independent local effect", LocalEffect.MONOTONE),
    MURMUR("Murmur (DSP)", "Independent local effect", LocalEffect.MURMUR),
    NEBULA("Nebula (DSP)", "Independent local effect", LocalEffect.NEBULA),
    OGRE("Ogre (DSP)", "Independent local effect", LocalEffect.OGRE),
    ORBIT("Orbit (DSP)", "Independent local effect", LocalEffect.ORBIT),
    OVERLORD("Overlord (DSP)", "Independent local effect", LocalEffect.OVERLORD),
    PIXIE("Pixie (DSP)", "Independent local effect", LocalEffect.PIXIE),
    QUAVER("Quaver (DSP)", "Independent local effect", LocalEffect.QUAVER),
    RIVET("Rivet (DSP)", "Independent local effect", LocalEffect.RIVET),
    SHOWER("Shower (DSP)", "Independent local effect", LocalEffect.SHOWER),
    SPRITE("Sprite (DSP)", "Independent local effect", LocalEffect.SPRITE),
    SQUEAK("Squeak (DSP)", "Independent local effect", LocalEffect.SQUEAK),
    STADIUM("Stadium (DSP)", "Independent local effect", LocalEffect.STADIUM),
    STATIC("Static (DSP)", "Independent local effect", LocalEffect.STATIC),
    TINNY("Tinny (DSP)", "Independent local effect", LocalEffect.TINNY),
    TRIO("Trio (DSP)", "Independent local effect", LocalEffect.TRIO),
    UNDERSEA("Undersea (DSP)", "Independent local effect", LocalEffect.UNDERSEA),
    VINYL("Vinyl (DSP)", "Independent local effect", LocalEffect.VINYL),
    WAH("Wah (DSP)", "Independent local effect", LocalEffect.WAH),
    WALKIE("Walkie (DSP)", "Independent local effect", LocalEffect.WALKIE),
    WIRELESS("Wireless (DSP)", "Independent local effect", LocalEffect.WIRELESS),
    WOBBLE("Wobble (DSP)", "Independent local effect", LocalEffect.WOBBLE),
    WRAITH("Wraith (DSP)", "Independent local effect", LocalEffect.WRAITH),
    WYRM("Wyrm (DSP)", "Independent local effect", LocalEffect.WYRM),
    XENON("Xenon (DSP)", "Independent local effect", LocalEffect.XENON),
    ZOMBIE("Zombie (DSP)", "Independent local effect", LocalEffect.ZOMBIE),
    ZORP("Zorp (DSP)", "Independent local effect", LocalEffect.ZORP);

    val category:String get()=when(this){NONE->"Original voices";VENOM_RVC,VENOM_DSP->"Movies & TV";else->"Effects"}
    companion object {
        val categories=listOf("Original voices","Effects","Movies & TV")
        fun inCategory(category:String)=entries.filter{it.category==category}
    }
}

object CharacterVoiceEngine {
    private const val SR = 24000
    private fun rms(x:FloatArray):Double = sqrt(x.sumOf{it.toDouble()*it}/max(1,x.size))
    private fun peak(x:FloatArray):Double = x.maxOfOrNull{abs(it.toDouble())}?:0.0
    private fun norm(x:FloatArray, target:Double=.13, limit:Double=.86):FloatArray {
        val gain = min(target/max(rms(x),1e-8),limit/max(peak(x),1e-8))
        return FloatArray(x.size){(x[it]*gain).toFloat()}
    }
    private fun filter(x:FloatArray, hz:Double, high:Boolean, rate:Int=SR):FloatArray {
        val w=2*PI*hz.coerceIn(20.0,rate*.45)/rate
        val co=cos(w); val a=sin(w)/sqrt(2.0); val den=1+a
        val b0=(if(high)(1+co)/2 else (1-co)/2)/den
        val b1=(if(high)-(1+co) else 1-co)/den;val b2=b0
        val a1=-2*co/den;val a2=(1-a)/den
        var z1=0.0;var z2=0.0
        return FloatArray(x.size){i-> val v=x[i];val y=b0*v+z1;z1=b1*v-a1*y+z2;z2=b2*v-a2*y;y.toFloat()}
    }
    private fun band(x:FloatArray, low:Double, high:Double)=filter(filter(x,low,true),high,false)

    /** Robust, voiced-frame median autocorrelation. Used to target a pitch register,
     * not to identify a person. Returns null for a clip without reliable periodicity. */
    fun estimatePitch(input:MonoAudio):Double? {
        val fs=8000
        val down=ReferenceResampler.convert(input.samples,input.rate,fs)
        val x=filter(filter(down,35.0,true,fs),1800.0,false,fs)
        val win=480;val minLag=fs/400;val maxLag=fs/38
        val results=mutableListOf<Double>()
        if(x.size<win+maxLag)return null
        val gate=max(.001, rms(x)*.20)
        val hop=160
        for(start in 0..(x.size-win-maxLag) step hop){
            var energy=0.0;for(i in 0 until win)energy+=x[start+i].toDouble()*x[start+i]
            if(sqrt(energy/win)<gate)continue
            val c=DoubleArray(maxLag+2)
            for(lag in minLag-1..maxLag+1){
                var ab=0.0;var bb=0.0
                for(i in 0 until win){val a=x[start+i].toDouble();val b=x[start+i+lag].toDouble();ab+=a*b;bb+=b*b}
                c[lag]=ab/sqrt(max(energy*bb,1e-15))
            }
            val peaks=(minLag..maxLag).filter{c[it]>c[it-1]&&c[it]>=c[it+1]}
            val best=peaks.maxOfOrNull{c[it]}?:0.0
            if(best<.68)continue
            val lag=peaks.firstOrNull{c[it]>=max(.66,best*.94)}?:continue
            val denom=c[lag-1]-2*c[lag]+c[lag+1]
            val frac=if(abs(denom)<1e-10)0.0 else (.5*(c[lag-1]-c[lag+1])/denom).coerceIn(-.5,.5)
            val hz=fs/(lag+frac)
            if(hz in 38.0..400.0)results+=hz
        }
        if(results.size<3)return null
        results.sort();return results[results.size/2]
    }

    /** Sonic's speech-specific pitch/rate algorithm, pinned upstream Java source.
     * Speed=1 preserves duration, unlike an asetrate-only effect. */
    private fun pitch(x:FloatArray,ratio:Double):FloatArray {
        if(abs(ratio-1.0)<.002)return x.copyOf()
        require(ratio in .25..1.5)
        val sonic=Sonic(SR,1)
        sonic.setSpeed(1f);sonic.setPitch(ratio.toFloat());sonic.setRate(1f);sonic.setQuality(1)
        // Bound each buffer to avoid unnecessary allocation in long utterances.
        val out=FloatArray(x.size+SR);var used=0;var at=0
        fun drain(){while(sonic.samplesAvailable()>0){val tmp=FloatArray(min(8192,sonic.samplesAvailable()));val n=sonic.readFloatFromStream(tmp,tmp.size);check(n>0&&used+n<=out.size){"Sonic duration overflow"};tmp.copyInto(out,used,0,n);used+=n}}
        while(at<x.size){val n=min(8192,x.size-at);sonic.writeFloatToStream(x.copyOfRange(at,at+n),n);at+=n;drain()}
        sonic.flushStream();drain()
        require(abs(used-x.size)<=max(SR/12,(x.size*.03).roundToInt())){"Sonic duration mismatch: $used vs ${x.size}"}
        val copy=out.copyOf(x.size)
        val edge=min(copy.size/2,SR/100)
        for(i in 0 until edge){val g=i.toFloat()/max(1,edge);copy[i]*=g;copy[copy.lastIndex-i]*=g}
        return copy
    }

    fun transform(input:MonoAudio,profile:CharacterVoice,strength:Double=1.0):MonoAudio {
        require(strength in 0.0..1.0)
        if(profile==CharacterVoice.NONE||strength==0.0)return input
        require(profile!=CharacterVoice.VENOM_RVC){"Neural RVC requires the bundled ONNX converter"}
        require(input.samples.size<=input.rate*60L){"Character phrase too long"}
        val raw=ReferenceResampler.convert(input.samples,input.rate,SR)
        if(rms(raw)<1e-7)return MonoAudio(raw,SR)
        if(profile==CharacterVoice.ABYSS){
            val calibrated=AbyssReference.apply(raw,strength,::pitch){filter(it,35.0,true)}
            return MonoAudio(norm(calibrated,.13,.88),SR)
        }
        if(profile==CharacterVoice.GIANT||profile==CharacterVoice.GRANITE){
            val calibrated=DeepReference.apply(raw,profile,strength,::pitch){x,hz->filter(x,hz,true)}
            return MonoAudio(norm(calibrated,.13,.88),SR)
        }
        val source=norm(filter(raw,45.0,true),.13,.75)
        profile.localEffect?.let { return MonoAudio(norm(LocalEffects.apply(source,it,strength,::pitch),.13,.88),SR) }
        val f0=estimatePitch(MonoAudio(source,SR))?:if(profile==CharacterVoice.ABYSS)115.0 else 130.0
        val target=if(profile==CharacterVoice.ABYSS)52.0 else 85.0
        val fullRatio=(target/f0).coerceIn(.25,1.0)
        val ratio=fullRatio.pow(strength)
        val shifted=norm(pitch(source,ratio),.13,.78)
        val body=band(shifted,55.0,410.0)
        val lead=filter(filter(shifted,30.0,true),if(profile==CharacterVoice.ABYSS)5100.0 else 6200.0,false)
        val consonants=band(source,2700.0,9000.0)
        val shadow=if(profile==CharacterVoice.VENOM_DSP)band(norm(pitch(source,(ratio*.72.pow(strength)).coerceAtLeast(.25)),.13,.78),40.0,1900.0)else null
        val delay=(SR*.014).toInt()
        val y=FloatArray(lead.size)
        for(i in y.indices){
            val t=i.toDouble()/SR
            var v=lead[i]+body[i]*(if(profile==CharacterVoice.ABYSS).36 else .22)*strength
            if(shadow!=null){
                if(i>=delay)v+=shadow[i-delay]*.24*strength
                val grit=tanh(v*(1.0+2.2*strength))/(1.0+2.2*strength)
                v=v*(1.0-.55*strength)+grit*.55*strength
                v+=body[i]*(.11*sin(2*PI*27*t)+.06*sin(2*PI*39*t))*strength
            }else{
                val driven=tanh(v*(1.0+.45*strength))/(1.0+.45*strength)
                v=v*(1.0-.35*strength)+driven*.35*strength
            }
            v+=consonants[i]*(if(profile==CharacterVoice.ABYSS).24 else .18)*strength
            y[i]=v.toFloat()
        }
        val result=norm(filter(y,28.0,true),.13,.88)
        require(result.all{it.isFinite()})
        return MonoAudio(result,SR)
    }

    /** Voice-only mode: no music, no scene EQ, no fake sub-bass oscillator. */
    fun dryStereo(lead:MonoAudio,secondary:MonoAudio?=null,manualPitch:Double=0.0):StereoAudio {
        require(manualPitch in -5.0..5.0)
        val raw=ReferenceResampler.convert(lead.samples,lead.rate,SR)
        val main=pitch(raw,2.0.pow(manualPitch/12.0))
        val mixed=norm(main,.13,.86)
        if(secondary!=null){
            val b=norm(ReferenceResampler.convert(secondary.samples,secondary.rate,SR),.13,.86)
            val delay=SR*24/1000;val span=mixed.size-delay
            if(span>0){for(i in delay until mixed.size){val pos=(i-delay).toDouble()*(b.size-1)/max(1,span-1);val j=pos.toInt().coerceIn(0,b.lastIndex);val f=pos-j;mixed[i]+=(.14*(b[j]*(1-f)+b[min(j+1,b.lastIndex)]*f)).toFloat()}}
        }
        val v=norm(ReferenceResampler.convert(mixed,SR,OUTPUT_RATE),.13,.88)
        return StereoAudio(FloatArray(v.size*2){v[it/2]},OUTPUT_RATE)
    }
}
