import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

// Standalone host test. Input files are real 16-bit mono TTS WAVs.
fun readMono(f: File): MonoAudio {
    val bytes=f.readBytes(); val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(String(bytes,0,4)=="RIFF" && String(bytes,8,4)=="WAVE")
    var pos=12; var rate=0; var channels=0; var bits=0; var pcm:FloatArray?=null
    while(pos+8<=bytes.size){
        val tag=String(bytes,pos,4); val n=b.getInt(pos+4); require(n>=0 && pos+8L+n<=bytes.size)
        val start=pos+8
        if(tag=="fmt "){require(b.getShort(start).toInt()==1);channels=b.getShort(start+2).toInt();rate=b.getInt(start+4);bits=b.getShort(start+14).toInt()}
        if(tag=="data"){require(channels==1 && bits==16);pcm=FloatArray(n/2){b.getShort(start+it*2)/32768f}}
        pos=start+n+(n%2)
    }
    return MonoAudio(requireNotNull(pcm),rate)
}
fun valid(a:StereoAudio){check(a.rate==48000 && a.frames>0 && a.samples.all{it.isFinite()&&abs(it)<=.931f})}
fun writeAudio(f:File,a:StereoAudio){PcmWriter(f).use{it.write(a)}}
fun rms(a:FloatArray,from:Int=0,to:Int=a.size)=sqrt((from until to).sumOf{a[it].toDouble()*a[it]}/max(1,to-from))
fun main(args:Array<String>){
    val output=File(args[0]).apply{mkdirs()}
    val a=readMono(File(args[1]));val b=readMono(File(args[2]))
    val plan=ScriptDirector.analyse("The city was still. One explosion split the night. We are not leaving. Tomorrow belongs to us.",Language.EN,true,"cinematic_director",13,true)
    check(plan.segments.size==4 && plan.segments.map{it.presetId}.distinct().size>=3 && plan.layers>=2 && plan.voices>=2)
    check(plan.segments[0].sid==13 && plan.segments[1].presetId=="sub_impact")
    check(ScriptDirector.analyse("One explosion split the night.",Language.EN,false,"cold_intimate",13,false).segments.single().layerSid==null)
    val sq=ScriptDirector.analyse("Arti: Një shpërthim theu natën.\nBesa: Ne do të qëndrojmë.",Language.SQ,true,"cinematic_director",0,true)
    check(sq.voices==1 && sq.layers>=1)
    val multi=ScriptDirector.analyse("Narrator: The sky was still.\nAlex: Stay here.\nMia: I saw the explosion.\nAlex: Run!",Language.EN,true,"cinematic_director",13,true)
    check(multi.roles==3 && multi.segments[1].sid==multi.segments[3].sid)
    val cold=Presets.get("cold_intimate");val wide=Presets.get("wide_cinematic")
    val s=CinematicSession();val first=s.render(a,null,cold,500);val second=s.render(a,b,wide,500,finish=true)
    valid(first);valid(second)
    check(rms(first.samples,first.samples.size-4800,first.samples.size)>.001) {"Score stopped in pause"}
    check(abs(first.samples[first.samples.size-2]-second.samples[0])<.12f) {"Left-channel boundary discontinuity"}
    check(abs(first.samples.last()-second.samples[1])<.12f) {"Right-channel boundary discontinuity"}
    check(abs(second.samples.last())<.00001f)
    val base=CinematicSession().render(a,null,cold,300,finish=true)
    val repeat=CinematicSession().render(a,null,cold,300,finish=true)
    check(base.samples.contentEquals(repeat.samples)) {"Non-deterministic render"}
    val muted=CinematicSession(MixControls(music=0.0,space=0.0)).render(a,null,cold,300,finish=true)
    check(!base.samples.contentEquals(muted.samples));check(rms(muted.samples,muted.samples.size-4800,muted.samples.size)<1e-6)
    val single=CinematicSession().render(a,null,wide,300,finish=true)
    val layered=CinematicSession().render(a,b,wide,300,finish=true)
    check(single.frames==layered.frames && !single.samples.contentEquals(layered.samples))
    for(p in Presets.all){
        val audio=CinematicSession().render(a,null,p,300,finish=true)
        valid(audio);writeAudio(File(output,p.id+".pcm"),audio);println("PASS "+p.id)
    }
    val extremes=CinematicSession(MixControls(1.5,2.0,2.0,2.0,1.3f,-5.0)).render(a,b,wide,600,finish=true);valid(extremes)
    val outro=s.outro(3);valid(outro);check(outro.frames==144000)
    writeAudio(File(output,"layered.pcm"),layered);writeAudio(File(output,"no_layer.pcm"),single)
    PcmWriter(File(output,"continuity.pcm")).use{it.write(first);it.write(second)}
    println("PASS plan and role consistency, layers, deterministic output, controls, continuity, peak guard, outro")
}
