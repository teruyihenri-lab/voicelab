package com.hanzi.voicelab.core

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Numerical port of docs/original_cold_mix/mix_voice.py. The original source is preserved.
 * Exact Butterworth coefficients, PCG64 phases/noise, and sparse reflection impulses are generated
 * by NumPy/SciPy at build time. The Kotlin implementation has its own numerical equivalence test.
 * The tables contain synthetic noise/coefficients only, never sampled soundtrack or dialogue. */
const val REFERENCE_RATE = 44100
const val REFERENCE_MAX_FRAMES = REFERENCE_RATE * 20

object ReferenceProfiles {
    val spoken = listOf("cold_intimate", "sub_impact", "dark_authority", "wide_cinematic")
    val choices = listOf(Presets.get("cinematic_director")) + spoken.map { Presets.get(it) }
    fun canonical(id: String): String = when (id) {
        in spoken, "dark_outro" -> id
        "horror", "warm_story", "soft_intimate", "dream" -> "cold_intimate"
        "epic" -> "sub_impact"
        else -> "dark_authority"
    }
    fun preset(id: String): Preset = if (id == "dark_outro") Preset(
        "dark_outro", "Dark Outro", "Original instrumental tail", 90.0, 5000.0,
        0.0, 0.0, -20.0, 2.0, 0.0, 0.0, 1.4, 170.0, 0.0,
        .51, -18.49, -4.67, 1100.0, 0.0, 1.0
    ) else Presets.get(canonical(id))
    fun filename(id: String): String = "%02d_%s.bin".format(java.util.Locale.ROOT,
        (spoken + "dark_outro").indexOf(canonical(id)) + 1, canonical(id))
    /** Auto uses the three bundled reference timbres by atmosphere, while manual choice is retained.
     * Explicit dialogue retains a consistent role assignment, rather than switching at every word. */
    fun direct(plan: ScriptPlan, automatic: Boolean, director: Boolean): ScriptPlan {
        val segments = plan.segments.mapIndexed { i, s ->
            val id = canonical(s.presetId)
            val profile = if (automatic && director && s.role.equals("Narrator", true) && s.reason in listOf("cinematic arc", "strukturë / zgjedhje bazë")) {
                when { plan.segments.size == 1 -> "dark_authority"; i == 0 -> "cold_intimate"; i == plan.segments.lastIndex -> "wide_cinematic"; else -> id }
            } else id
            val sid = if (automatic && director && plan.language == Language.POCKET && s.role.equals("Narrator", true))
                when (profile) { "cold_intimate" -> 0; "wide_cinematic" -> 2; else -> 1 }
            else s.sid
            s.copy(sid = sid, presetId = profile, layerSid = s.layerSid?.let { if (plan.language == Language.POCKET && it == sid) (sid+1)%3 else it })
        }
        // Bound individual neural phrases to a practical region length without dropping words.
        val pieces = segments.flatMap { s ->
            val out = mutableListOf<Segment>(); var rest = s.text
            while (rest.length > 150) { val cut = rest.lastIndexOf(' ', 150).let { if (it > 0) it else 150 }
                out += s.copy(text = rest.take(cut)); rest = rest.drop(cut).trimStart() }
            if (rest.isNotBlank()) out += s.copy(text=rest); out
        }
        return plan.copy(segments = pieces)
    }
}

private data class RefTap(val delay: Int, val gain: Float)
private class RefTables(path: File) {
    val seed: Int
    val phase: DoubleArray
    val sos: Array<Array<DoubleArray>>
    val taps: Array<List<RefTap>>
    val noise: FloatArray
    init {
        val b = ByteBuffer.wrap(path.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(8); b.get(magic); require(String(magic, Charsets.US_ASCII) == "COLDMIX1")
        require(b.int == REFERENCE_RATE && b.int == REFERENCE_MAX_FRAMES)
        val count = b.int; require(count == 2*REFERENCE_MAX_FRAMES+2*(REFERENCE_RATE*1.65).toInt())
        seed = b.int; require(seed in 83..87); require(b.int == 8)
        phase = DoubleArray(8) { b.double }
        sos = Array(8) { val n = b.int; require(n in 0..4); Array(n) { DoubleArray(6) { b.double } } }
        taps = Array(2) { val n = b.int; require(n in 1..75); List(n) { RefTap(b.int, b.float) } }
        require(b.remaining() == count * 4); noise = FloatArray(count); b.asFloatBuffer().get(noise)
        require(noise.all { it.isFinite() })
    }
}

/** Same Kaiser-window polyphase FIR recipe as scipy.signal.resample_poly (beta=5, 10 lobes). */
object ReferenceResampler {
    private fun gcd(a: Int,b: Int): Int = if (b == 0) a else gcd(b,a%b)
    private fun i0(x: Double): Double {
        var sum=1.0; var term=1.0; val z=x*x/4
        for (k in 1..40) { term*=z/(k.toDouble()*k); sum+=term; if(term < sum*1e-16)break }
        return sum
    }
    fun convert(x: FloatArray, from: Int, to: Int): FloatArray {
        require(from in 8000..96000 && to in 8000..96000 && x.isNotEmpty())
        if(from==to)return x.copyOf()
        val g=gcd(from,to);val up=to/g;val down=from/g;val maxRate=max(up,down);val half=10*maxRate
        val h=DoubleArray(2*half+1){i-> val t=(i-half).toDouble()/maxRate; val sinc=if(t==0.0)1.0 else sin(PI*t)/(PI*t)
            val w=i0(5*sqrt(max(0.0,1.0-((i-half).toDouble()/half).pow(2))))/i0(5.0);sinc*w/maxRate }
        val sum=h.sum(); val kernel=FloatArray(h.size){(h[it]/sum*up).toFloat()}
        val nPrePad=down-half%down;val remove=(half+nPrePad)/down
        val n=((x.size.toLong()*up+down-1)/down).toInt()
        return FloatArray(n){m->
            val q=(m.toLong()+remove)*down-nPrePad
            val first=max(0L, (q-(kernel.size-1)+up-1)/up).toInt(); val last=min(x.lastIndex.toLong(), q/up).toInt()
            var v=0.0;for(i in first..last){ val idx=(q-i.toLong()*up).toInt();if(idx in kernel.indices)v+=x[i].toDouble()*kernel[idx] };v.toFloat()
        }
    }
}

private fun refAmp(db: Double) = 10.0.pow(db/20)
private fun refRms(x: FloatArray): Double { var s=0.0;for(v in x)s+=v.toDouble()*v;return sqrt(s/max(1,x.size)+1e-16) }
private fun refPeak(x: FloatArray): Double { var p=0.0; for(v in x)p=max(p,abs(v.toDouble()));return p }
private fun refNorm(x: FloatArray, db: Double): FloatArray {val g=(refAmp(db)/max(refRms(x),1e-8)).toFloat();return FloatArray(x.size){x[it]*g}}
private fun refFilter(x: FloatArray, sos: Array<DoubleArray>): FloatArray {
    val z1=DoubleArray(sos.size);val z2=DoubleArray(sos.size)
    return FloatArray(x.size){i->var y=x[i].toDouble();for(j in sos.indices){val c=sos[j];val v=y;y=c[0]*v+z1[j];z1[j]=c[1]*v-c[4]*y+z2[j];z2[j]=c[2]*v-c[5]*y};y.toFloat()}
}
private fun refMid(l: FloatArray,r: FloatArray)=FloatArray(l.size){(l[it]+r[it])*.5f}
private fun refStereo(l: FloatArray,r: FloatArray)=FloatArray(l.size*2){if(it%2==0)l[it/2] else r[it/2]}
private fun refEdge(x: FloatArray,seconds: Double) { val k=min(x.size/2,(REFERENCE_RATE*seconds).toInt());if(k>1)for(i in 0 until k){val g=i.toFloat()/(k-1);x[i]*=g;x[x.lastIndex-i]*=g} }

/** Welch periodic-Hann, mean detrend, 4096 bins, 50% overlap, one-sided sum.
 * Common density scale cancels in the band's power ratio and gain solution. */
object ReferenceWelch {
    private const val N=4096
    private val reverse=IntArray(N){Integer.reverse(it) ushr 20}
    private val window=DoubleArray(N){.5-.5*cos(2*PI*it/N)}
    private val co=DoubleArray(N/2){cos(2*PI*it/N)}
    private val si=DoubleArray(N/2){-sin(2*PI*it/N)}
    data class Power(val all: Double,val low: Double)
    fun power(x: FloatArray): Power {
        require(x.size>=N){"Reference region too short"}
        val re=DoubleArray(N);val im=DoubleArray(N);var total=0.0;var low=0.0
        for(start in 0..x.size-N step N/2){
            var mean=0.0;for(i in 0 until N)mean+=x[start+i];mean/=N
            for(i in 0 until N){re[reverse[i]]=(x[start+i]-mean)*window[i];im[reverse[i]]=0.0}
            var size=2
            while(size<=N){val h=size/2;val stride=N/size;for(base in 0 until N step size)for(j in 0 until h){val k=j*stride;val a=base+j;val b=a+h;val u=re[b]*co[k]-im[b]*si[k];val v=re[b]*si[k]+im[b]*co[k];val ar=re[a];val ai=im[a];re[a]=ar+u;im[a]=ai+v;re[b]=ar-u;im[b]=ai-v};size*=2}
            for(k in 0..N/2){val p=(re[k]*re[k]+im[k]*im[k])*(if(k==0||k==N/2)1 else 2);total+=p;val hz=k.toDouble()*REFERENCE_RATE/N;if(hz>=35&&hz<120)low+=p}
        }
        return Power(total,low)
    }
}

data class ReferenceResult(val audio: StereoAudio, val voice: StereoAudio, val music: StereoAudio)
class ReferenceMixer(private val tableDir: File) {
    private val sr=REFERENCE_RATE
    private fun voiceFx(input: FloatArray,p: Preset,c: MixControls,t: RefTables): Pair<FloatArray,FloatArray> {
        if(refRms(input)<1e-6)return FloatArray(input.size) to FloatArray(input.size)
        var v=refFilter(input,t.sos[0]);val body=refFilter(v,t.sos[1]);val pres=refFilter(v,t.sos[2]);val bg=(refAmp(p.body*c.intensity)-1).toFloat();val pg=(refAmp(p.presence*c.intensity)-1).toFloat()
        for(i in v.indices)v[i]=v[i]+bg*body[i]+pg*pres[i]
        v=refNorm(v,-22.0)
        val hop=(sr*.008).toInt();val blocks=(v.size+hop-1)/hop;val gains=DoubleArray(blocks);var env=0.0
        for(i in 0 until blocks){var a=0.0;for(j in i*hop until min(v.size,(i+1)*hop))a=max(a,abs(v[j].toDouble()));env+=(a-env)*if(a>env).68 else .11
            val e=env.toFloat().toDouble();val over=max(20*log10(max(e,1e-5))-p.threshold,0.0);gains[i]=refAmp(-over*(1-1/p.ratio))}
        val drive=(1+3*p.saturation*c.intensity).toFloat()
        for(i in v.indices){val j=i/hop;val f=(i%hop).toDouble()/hop;val g=(gains[j]*(1-f)+gains[min(j+1,gains.lastIndex)]*f).toFloat();v[i]=(tanh((v[i]*g*drive).toDouble())/drive).toFloat()}
        v=refNorm(v,-24.0)
        val wet=refFilter(v,t.sos[3]);val result=Array(2){v.copyOf()}
        for(ch in 0..1){val rev=FloatArray(v.size)
            for(tap in t.taps[ch]){val d=tap.delay;for(i in d until v.size)rev[i]+=wet[i-d]*tap.gain}
            val echo=(sr*(p.delayMs+ch*31)/1000).toInt();val rv=(p.reverb*c.space*c.intensity).toFloat();val dw=(p.delayWet*c.space*c.intensity).toFloat()
            for(i in v.indices)result[ch][i]=v[i]+rv*rev[i]+dw*(if(i>=echo)wet[i-echo]else 0f)
        }
        return result[0] to result[1]
    }
    private data class Bed(val sub:FloatArray,val l:FloatArray,val r:FloatArray)
    private fun bed(n:Int,p:Preset,t:RefTables): Bed {
        val duration=n.toDouble()/sr;val sub=FloatArray(n);val pads=Array(2){FloatArray(n)}
        val roots=doubleArrayOf(55.0,49.0,65.406,55.0);val intervals=doubleArrayOf(1.0,1.5,2.378414,3.0)
        val count=max(1,ceil(duration/4).toInt());val phase=t.phase
        for(k in 0 until count){val start=max(0,((k*4-.6)*sr).toInt());val end=min(n,(((k+1)*4+.6)*sr).toInt());if(end<=start)continue
            val root=roots[(k+t.seed)%roots.size];val edge=(.6*sr).toInt()
            for(i in start until end){val tt=(i.toFloat()/sr-k*4).toDouble();val a=((tt+.6)/1.2).coerceIn(0.0,1.0);val b=((4.6-tt)/1.2).coerceIn(0.0,1.0)
                var e=(sin(PI*a/2).pow(2)*sin(PI*b/2).pow(2)).toFloat();if(k==0&&i-start<edge)e=1f;if(k==count-1&&end-i<=edge)e=max(e,.7f)
                sub[i]+=(e*(.75*sin(2*PI*root*tt+phase[0])+.14*sin(2*PI*root*2*tt+phase[1]))).toFloat()
                for(ch in 0..1)for(j in intervals.indices){val hz=root*intervals[j];val detune=1+(if(ch==1).0015 else -.0015)*(j+1);val ph=2*PI*hz*detune*tt+phase[j+2]+ch*.8;val mod=1+.1*sin(2*PI*(.10+.037*j)*tt+phase[j]);val a1=.30/(1+j*.35);pads[ch][i]+=(e*a1*mod*(sin(ph)+.28*sin(2*ph+.5)+.08*sin(3*ph))).toFloat()}
            }
        }
        val noise=Array(2){ch->refFilter(FloatArray(n){t.noise[2*it+ch]},t.sos[4])}
        val noiseScale=(.025/max(refRms(refStereo(noise[0],noise[1])),1e-6)).toFloat()
        for(ch in 0..1){for(i in 0 until n)pads[ch][i]+=noise[ch][i]*noiseScale;pads[ch]=refFilter(pads[ch],t.sos[5]);if(t.sos[6].isNotEmpty())pads[ch]=refFilter(pads[ch],t.sos[6])}
        for(i in 0 until n){val tt=i.toFloat()/sr;val e=(.58+.42*(1-cos(2*PI*tt/max(duration,1.0)))/2).toFloat();sub[i]*=e;pads[0][i]*=e;pads[1][i]*=e}
        if(p.impact>0){val hits=if(p.impact>.5)listOf(.40,4.35)else listOf(max(.2,duration*.72));var at=2*n
            for(hit in hits){val start=(hit*sr).toInt();if(start>=n)continue;val len=min((sr*1.65).toInt(),n-start)
                val burst=refFilter(t.noise.copyOfRange(at,at+len),t.sos[7]);at+=len
                for(i in 0 until len){val tt=(i.toFloat()/sr).toDouble();val ph=2*PI*(47*tt+53*.13*(1-exp(-tt/.13)));val a=min(tt/.012,1.0)*exp(-tt/.55);sub[start+i]+=(sin(ph)*a*1.8*p.impact).toFloat()
                    val b=(burst[i]*min(tt/.006,1.0)*exp(-tt/.16)*.35*p.impact).toFloat();pads[0][start+i]+=b;pads[1][start+i]+=b}
            }
        }
        return Bed(sub,pads[0],pads[1])
    }
    fun mix(input: FloatArray, id: String, c: MixControls=MixControls()): ReferenceResult {
        require(input.size in 4410..REFERENCE_MAX_FRAMES && input.all { it.isFinite() })
        val p=ReferenceProfiles.preset(id);val t=RefTables(File(tableDir,ReferenceProfiles.filename(id)));val n=input.size
        val (vl,vr)=voiceFx(if(id=="dark_outro")FloatArray(n)else input,p,c,t)
        val present=refRms(refStereo(vl,vr))>1e-5
        val bl=FloatArray(n);val br=FloatArray(n)
        if(c.music>0){val b=bed(n,p,t);val sub=refNorm(b.sub,-25.0);val padScale=(refAmp(-30.0)/max(refRms(refStereo(b.l,b.r)),1e-8)).toFloat()
            for(i in 0 until n){b.l[i]*=padScale;b.r[i]*=padScale}
            val vm=refMid(vl,vr);val pmid=refMid(b.l,b.r);val bp=ReferenceWelch.power(sub);val target=(p.bassFraction*c.bass*c.intensity).coerceIn(0.0,.95)
            var penalty=Double.POSITIVE_INFINITY;var chosen=1.0;var subGain=0.0
            for(pm in if(present)listOf(.6,1.0,1.5,2.0)else listOf(2.0)){
                val level=(pm*p.music*c.music).toFloat();val ap=ReferenceWelch.power(FloatArray(n){vm[it]+pmid[it]*level})
                val g2=(target*ap.all-ap.low)/max(bp.low-target*bp.all,1e-12);val sg=if(c.bass==0.0)0.0 else sqrt(max(g2,0.0)).coerceIn(.18,7.0)
                val pred=(ap.low+sg*sg*bp.low)/max(ap.all+sg*sg*bp.all,1e-12);val score=abs(pred-target)+.035*abs(ln(pm))
                if(score<penalty){penalty=score;chosen=pm;subGain=sg}
            }
            val lev=(chosen*p.music*c.music).toFloat();val sg=subGain.toFloat()
            for(i in 0 until n){bl[i]=b.l[i]*lev+sub[i]*sg;br[i]=b.r[i]*lev+sub[i]*sg}
        }
        val l=FloatArray(n){vl[it]+bl[it]};val r=FloatArray(n){vr[it]+br[it]};val mid=refMid(l,r);val side=FloatArray(n){(l[it]-r[it])*.5f};val sw=(refRms(mid)*refAmp(p.sideDb)/max(refRms(side),1e-7)).coerceIn(.20,7.0).toFloat()
        fun width(left: FloatArray,right: FloatArray){for(i in 0 until n){val m=(left[i]+right[i])*.5f;val s=(left[i]-right[i])*.5f*sw;left[i]=m+s;right[i]=m-s}}
        width(l,r);width(vl,vr);width(bl,br)
        val y=refStereo(l,r);val gain=min(refAmp(p.targetRms)/max(refRms(y),1e-8),.93/max(refPeak(y),1e-8)).toFloat()
        for(a in listOf(vl,vr,bl,br)){for(i in a.indices)a[i]*=gain;refEdge(a,.05)}
        if(id=="dark_outro"){val k=min(n,(.65*sr).toInt());for(i in 0 until k){val g=(1.0-i.toDouble()/max(1,k-1)).pow(1.2).toFloat();bl[n-k+i]*=g;br[n-k+i]*=g}}
        val voice=refStereo(vl,vr);val music=refStereo(bl,br);val mixed=FloatArray(voice.size){voice[it]+music[it]}
        require(refPeak(mixed)<=.931&&mixed.all{it.isFinite()})
        return ReferenceResult(StereoAudio(mixed,sr),StereoAudio(voice,sr),StereoAudio(music,sr))
    }
    /** Prepare new neural phrase with the same active RMS normalization as the research demo. */
    fun preparePhrase(a:MonoAudio,pitch:Double=0.0): FloatArray {
        val x=a.samples;val hop=max(1,a.rate/50);val blocks=max(1,x.size/hop);val levels=DoubleArray(blocks){i->refRms(x.copyOfRange(i*hop,min(x.size,(i+1)*hop)))}
        val limit=max(.001,(levels.maxOrNull()?:0.0)*.10);val active=levels.filter{it>limit};require(active.isNotEmpty()){ "Silent speech" }
        val g=min(.095/max(sqrt(active.sumOf{it*it}/active.size),1e-8),.85/max(refPeak(x),1e-8)).toFloat();val v=FloatArray(x.size){x[it]*g}
        val res=if(abs(pitch)>.01)ReferenceResampler.convert(AudioEngine.pitchShift(ReferenceResampler.convert(v,a.rate,OUTPUT_RATE),pitch),OUTPUT_RATE,sr)else ReferenceResampler.convert(v,a.rate,sr)
        refEdge(res,.01);return res
    }
    fun layer(lead:FloatArray,secondary:FloatArray): FloatArray {
        val delay=(sr*.035).toInt();val y=lead.copyOf();val len=min(lead.size-delay,secondary.size)
        if(len<=0)return y
        // Low-level, duration-fitted second neural performance, never the source reference playback.
        for(i in delay until y.size){val pos=(i-delay).toDouble()*(secondary.size-1)/max(1,y.size-delay-1);val j=pos.toInt().coerceIn(0,secondary.lastIndex);val f=pos-j;val v=secondary[j]*(1-f)+secondary[min(j+1,secondary.lastIndex)]*f;y[i]=(y[i]+v*.16).toFloat()}
        return y
    }
}

/** Groups neighbouring phrases in the same scene so the original bed continues under pauses.
 * Bounds memory by splitting at phrase boundaries; no speech is cut or silently discarded. */
class ReferenceRegions(private val mixer:ReferenceMixer,private val controls:MixControls,private val sink:(StereoAudio)->Unit) {
    private var id:String?=null;private var data=FloatArray(REFERENCE_MAX_FRAMES);private var used=0
    private val lead=(REFERENCE_RATE*.28).toInt();private val tail=(REFERENCE_RATE*.55).toInt()
    fun append(style:String,phrase:FloatArray,gapMs:Int){val name=ReferenceProfiles.canonical(style);val gap=(REFERENCE_RATE*gapMs/1000).coerceIn(0,REFERENCE_RATE*2)
        require(phrase.size+lead+tail<=REFERENCE_MAX_FRAMES){"Fraza eshte shume e gjate per miksimin origjinal. Ndaje ne dy fjali."}
        if(id!=name||used+phrase.size+gap+tail>REFERENCE_MAX_FRAMES)flush()
        if(id==null){id=name;used=lead}
        phrase.copyInto(data,used);used+=phrase.size;used=min(REFERENCE_MAX_FRAMES-tail,used+gap)
    }
    fun flush(){val name=id?:return;val n=min(REFERENCE_MAX_FRAMES,max(4410,used+tail));sink(mixer.mix(data.copyOf(n),name,controls).audio);data=FloatArray(REFERENCE_MAX_FRAMES);used=0;id=null}
    fun outro(seconds:Int){flush();if(seconds>0)sink(mixer.mix(FloatArray(seconds*REFERENCE_RATE),"dark_outro",controls).audio)}
}
