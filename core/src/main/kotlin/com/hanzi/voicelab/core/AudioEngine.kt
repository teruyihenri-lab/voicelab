package com.hanzi.voicelab.core

import java.io.*
import java.util.Random
import kotlin.math.*

const val OUTPUT_RATE=48000
private fun amp(db:Double)=10.0.pow(db/20.0)
private fun rms(x:FloatArray):Double=sqrt(x.fold(0.0){a,b->a+b.toDouble()*b}/max(1,x.size))
private fun scaled(x:FloatArray,level:Double):FloatArray {val g=level/max(rms(x),1e-8);return FloatArray(x.size){(x[it]*g).toFloat()}}
private fun peak(x:FloatArray):Double=x.maxOfOrNull{abs(it).toDouble()}?:0.0

interface LocalSpeech:AutoCloseable { fun synthesize(text:String,sid:Int,speed:Float):MonoAudio; override fun close(){} }
data class MonoAudio(val samples:FloatArray,val rate:Int) { init{require(rate in 8000..96000);require(samples.isNotEmpty());require(samples.all{it.isFinite()})} }
data class StereoAudio(val samples:FloatArray,val rate:Int=OUTPUT_RATE) { init{require(samples.size%2==0);require(samples.isNotEmpty());require(samples.all{it.isFinite()})}; val frames get()=samples.size/2 }

object AudioEngine {
    private fun resample(x:FloatArray,from:Int,to:Int):FloatArray {
        if(from==to)return x.copyOf()
        require(x.isNotEmpty())
        val n=max(1,(x.size.toLong()*to/from).toInt());return FloatArray(n){i->val at=i.toDouble()*from/to;val j=at.toInt().coerceAtMost(x.lastIndex);val f=at-j; (x[j]*(1-f)+x[min(j+1,x.lastIndex)]*f).toFloat()}
    }
    private fun filter(x:FloatArray,cut:Double,high:Boolean,sr:Int=OUTPUT_RATE):FloatArray {
        val w=2*PI*cut.coerceIn(25.0,sr*.46)/sr;val co=cos(w);val a=sin(w)/sqrt(2.0);val den=1+a
        val b0=(if(high)(1+co)/2 else (1-co)/2)/den
        val b1=(if(high)-(1+co) else 1-co)/den;val b2=b0;val a1=-2*co/den;val a2=(1-a)/den
        var z1=0.0;var z2=0.0
        return FloatArray(x.size){i->val v=x[i];val y=b0*v+z1;z1=b1*v-a1*y+z2;z2=b2*v-a2*y;y.toFloat()}
    }
    private fun band(x:FloatArray,lo:Double,hi:Double)=filter(filter(x,lo,true),hi,false)
    /** Approximate WSOLA pitch shift: resample, then stretch with correlation-aligned overlapping grains.
     * Exact output length. Not a formant-preserving neural voice changer. */
    fun pitchShift(x:FloatArray,semitones:Double):FloatArray {
        require(semitones in -5.0..5.0)
        if(abs(semitones)<.01||x.size<OUTPUT_RATE/8)return x.copyOf()
        val factor=2.0.pow(semitones/12.0);val shifted=resample(x,(OUTPUT_RATE*factor).roundToInt(),OUTPUT_RATE)
        val win=OUTPUT_RATE*35/1000;val hop=win/2;val search=OUTPUT_RATE*6/1000
        val y=FloatArray(x.size);val weights=FloatArray(x.size)
        val window=FloatArray(win){i->(.5-.5*cos(2*PI*i/(win-1))).toFloat().coerceAtLeast(.0001f)}
        var out=0;var previous=0
        while(out<y.size){
            val expected=(out/factor).roundToInt().coerceIn(0,max(0,shifted.size-win));var best=expected
            if(out>0){var bestScore=Double.NEGATIVE_INFINITY;val overlap=min(hop,y.size-out)
                for(pos in max(0,expected-search)..min(max(0,shifted.size-win),expected+search) step 8){
                    var ab=0.0;var aa=0.0;var bb=0.0
                    for(k in 0 until overlap step 8){val old=if(weights[out+k]>1e-6)y[out+k]/weights[out+k] else 0f;val v=shifted[pos+k];ab+=old*v;aa+=old*old;bb+=v*v}
                    val score=ab/sqrt(aa*bb+1e-12)-.03*abs(pos-expected)/max(1,search)
                    if(score>bestScore){bestScore=score;best=pos}
                }
            }
            previous=best
            for(k in 0 until min(win,min(y.size-out,shifted.size-previous))){y[out+k]+=shifted[previous+k]*window[k];weights[out+k]+=window[k]}
            out+=hop
        }
        return FloatArray(y.size){i->if(weights[i]>1e-7)y[i]/weights[i] else 0f}
    }
    fun mix(input:MonoAudio,p:Preset,c:MixControls=MixControls(),seed:Long=83, instrumental:Boolean=false):StereoAudio {
        require(input.samples.size.toLong()<=input.rate*60L){"Segment exceeds 60 seconds"}
        require(instrumental||rms(input.samples)>1e-6){"Silent TTS segment"}
        val source=pitchShift(resample(input.samples,input.rate,OUTPUT_RATE),if(instrumental)0.0 else c.pitchSemitones)
        val tailSec=if(instrumental)0.0 else max(.10,p.tail*.30*c.space*c.intensity).coerceAtMost(1.3)
        val n=source.size+(tailSec*OUTPUT_RATE).roundToInt();val raw=source.copyOf(n)
        val rng=Random(seed);val v=scaled(band(raw,p.hp,p.lp),amp(-22.0));val body=band(v,130.0,330.0);val presence=band(v,1700.0,3900.0)
        var envelope=0.0;val drive=1+3*p.saturation*c.intensity;val attack=exp(-1.0/(OUTPUT_RATE*.012));val release=exp(-1.0/(OUTPUT_RATE*.065));val bodyGain=amp(p.body*c.intensity)-1;val presenceGain=amp(p.presence*c.intensity)-1
        val bitLevels=2.0.pow((p.bitDepth-1).toDouble())
        for(i in v.indices){var s=v[i]+bodyGain*body[i]+presenceGain*presence[i];val a=abs(s);val coeff=if(a>envelope)attack else release;envelope=coeff*envelope+(1-coeff)*a
            s*=amp(-max(0.0,20*log10(max(envelope,1e-8))-p.threshold)*(1-1/p.ratio))
            s=tanh(s*drive)/drive
            if(p.modulation>0)s*=1-p.modulation*c.intensity+p.modulation*c.intensity*sin(2*PI*65*i/OUTPUT_RATE)
            if(p.bitDepth<16)s=round(s*bitLevels)/bitLevels
            v[i]=s.toFloat()
        }
        val vocal=if(instrumental)FloatArray(n) else scaled(v,amp(-23.0));val wet=band(vocal,180.0,4200.0)
        val out=FloatArray(n*2)
        for(ch in 0..1){
            val taps=IntArray(22){j->((.020+(p.tail*.95-.020)*j/21+rng.nextDouble()*.009)*OUTPUT_RATE).roundToInt().coerceAtLeast(1)}
            val gains=DoubleArray(22){j->(if(rng.nextBoolean())1 else -1)*exp(-5.0*taps[j]/(OUTPUT_RATE*p.tail))}
            val norm=sqrt(gains.sumOf{it*it}).coerceAtLeast(1e-8)
            val echo=((p.delayMs+31*ch)*OUTPUT_RATE/1000).roundToInt()
            for(i in 0 until n){var r=0.0
                if(p.reverb*c.space*c.intensity>0)for(j in taps.indices){val at=i-taps[j];if(at>=0)r+=wet[at]*gains[j]/norm}
                val d=if(i>=echo)wet[i-echo] else 0f
                out[i*2+ch]=(vocal[i]+p.reverb*c.space*c.intensity*r+p.delayWet*c.space*c.intensity*d).toFloat()
            }
        }
        val bedOn=(p.music*c.music)>0||instrumental
        if(bedOn){
            val sub=FloatArray(n);val pads=Array(2){FloatArray(n)};val roots=doubleArrayOf(55.0,49.0,65.406,55.0);val intervals=doubleArrayOf(1.0,1.5,2.378414,3.0);val phases=DoubleArray(5){rng.nextDouble()*2*PI}
            for(i in 0 until n){val t=i.toDouble()/OUTPUT_RATE;val block=floor(t/4).toInt();val q=t%4;val root=roots[(block+((seed and 3).toInt()))%4];val next=roots[(block+1+((seed and 3).toInt()))%4];val blend=((q-3.5)/.5).coerceIn(0.0,1.0);val env=.65+.35*sin(PI*i/max(1,n-1));
                // Continuous phase within chord blocks; fade between roots to avoid a hard boundary.
                fun wave(hz:Double,ph:Double)=sin(2*PI*hz*t+ph)
                sub[i]=(env*((1-blend)*wave(root,phases[0])+blend*wave(next,phases[0]))).toFloat()
                for(ch in 0..1){var pad=0.0;for(j in intervals.indices){val detune=1+(ch-.5)*.003*(j+1);val f=root*intervals[j]*detune;val fn=next*intervals[j]*detune;pad+=((1-blend)*wave(f,phases[j+1]+ch*.8)+blend*wave(fn,phases[j+1]+ch*.8))/(1+j*.35)};pads[ch][i]=(env*(pad*.2+rng.nextGaussian()*.012)).toFloat()}
            }
            if(p.impact>0){val hits=listOf(.28, max(.3,source.size.toDouble()/OUTPUT_RATE*.72));for(hit in hits){val start=(hit*OUTPUT_RATE).toInt();for(i in start until min(n,start+OUTPUT_RATE*2)){val t=(i-start).toDouble()/OUTPUT_RATE;sub[i]+=(sin(2*PI*(47*t+53*.13*(1-exp(-t/.13))))*min(t/.012,1.0)*exp(-t/.55)*p.impact*2.8).toFloat()}}}
            val bass=scaled(sub,amp(-25.0));val mid=FloatArray(n){i->(out[2*i]+out[2*i+1])/2};val voiceEnergy=rms(mid).pow(2);val lowVoice=rms(band(mid,35.0,120.0)).pow(2)
            val target=(p.bassFraction*c.bass*c.intensity).coerceIn(.02,.86);val bPower=rms(bass).pow(2);val lowBass=rms(band(bass,35.0,120.0)).pow(2)
            val predicted=sqrt(max(0.0,(target*voiceEnergy-lowVoice)/max(lowBass-target*bPower,1e-9)))
            val bassGain=if(instrumental)1.3*c.bass else predicted.coerceIn(.15,if(p.id=="sub_impact")4.5 else 2.4)*c.music
            val a=Array(2){ch->scaled(filter(pads[ch],p.musicLp,false),amp(-32.0))};val music=if(instrumental)max(.5,c.music) else p.music*c.music
            for(i in 0 until n)for(ch in 0..1){val k=2*i+ch;out[k]+=(bass[i]*bassGain+a[ch][i]*music).toFloat()}
        }
        val mid=FloatArray(n){i->(out[i*2]+out[i*2+1])/2};val side=FloatArray(n){i->(out[i*2]-out[i*2+1])/2};val sideGain=(rms(mid)*amp(p.sideDb)/max(rms(side),1e-8)).coerceIn(.2,5.0)
        for(i in 0 until n){out[i*2]=(mid[i]+side[i]*sideGain).toFloat();out[i*2+1]=(mid[i]-side[i]*sideGain).toFloat()}
        val gain=min(amp(p.targetRms)/max(rms(out),1e-8),.91/max(peak(out),1e-8));val fade=min(n/2,OUTPUT_RATE*35/1000)
        for(i in 0 until n){val envelopeEdge=if(fade==0)1.0 else min(1.0,min(i.toDouble()/fade,(n-1-i).toDouble()/fade));for(ch in 0..1)out[i*2+ch]=(out[i*2+ch]*gain*envelopeEdge).toFloat()}
        require(rms(out)>1e-6);require(peak(out)<=.92)
        return StereoAudio(out)
    }
    fun outro(seconds:Int,c:MixControls=MixControls()):StereoAudio {
        require(seconds in 1..8)
        val p=Preset("outro","Dark Outro","Instrumental",music=1.0,musicLp=1100.0,bassFraction=.51,targetRms=-18.49,sideDb=-4.67)
        return mix(MonoAudio(FloatArray(seconds*OUTPUT_RATE),OUTPUT_RATE),p,c,instrumental=true)
    }
}

/** Signed 16-bit stereo PCM, written in bounded blocks; no entire-program buffer. */
class PcmWriter(file:File, private val rate:Int=OUTPUT_RATE):Closeable {
    private val stream=BufferedOutputStream(FileOutputStream(file),65536)
    var frames:Long=0;private set
    fun write(audio:StereoAudio){require(audio.rate==rate);val buf=ByteArray(8192);var k=0
        for(v in audio.samples){require(v.isFinite());val s=(v.coerceIn(-1f,1f)*32767).roundToInt();buf[k++]=(s and 255).toByte();buf[k++]=((s shr 8) and 255).toByte();if(k==buf.size){stream.write(buf);k=0}}
        if(k>0)stream.write(buf,0,k);frames+=audio.frames
    }
    fun gap(ms:Int){require(ms in 0..2000);val n=rate*ms/1000;val zeros=ByteArray(4096);var bytes=n*4;while(bytes>0){val chunk=min(bytes,zeros.size);stream.write(zeros,0,chunk);bytes-=chunk};frames+=n}
    override fun close()=stream.close()
}

object NativeMp3 {
    init {System.loadLibrary("voicemix_lame")}
    private external fun encodeNative(raw:String,mp3:String,rate:Int,kbps:Int):Int
    fun encode(raw:File,mp3:File,kbps:Int=256,rate:Int=OUTPUT_RATE){require(rate==OUTPUT_RATE||rate==REFERENCE_RATE);require(kbps in listOf(128,192,256,320));require(raw.isFile&&raw.length()>0&&raw.length()%4==0L);require(!mp3.exists());val r=encodeNative(raw.absolutePath,mp3.absolutePath,rate,kbps);if(r!=0||!mp3.isFile||mp3.length()<100){mp3.delete();error("MP3 encoding failed: $r")}}
}
