import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

fun readWav(f:File):MonoAudio {
    val bytes=f.readBytes();val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(String(bytes,0,4)=="RIFF"&&String(bytes,8,4)=="WAVE")
    var pos=12;var rate=0;var channels=0;var bits=0;var pcm:FloatArray?=null
    while(pos+8<=bytes.size){val tag=String(bytes,pos,4);val n=b.getInt(pos+4);require(n>=0&&pos+8L+n<=bytes.size);val start=pos+8
        if(tag=="fmt "){require(b.getShort(start).toInt()==1);channels=b.getShort(start+2).toInt();rate=b.getInt(start+4);bits=b.getShort(start+14).toInt()}
        if(tag=="data"){require(channels==1&&bits==16);pcm=FloatArray(n/2){b.getShort(start+it*2)/32768f}}
        pos=start+n+(n%2)
    };return MonoAudio(requireNotNull(pcm),rate)
}
fun main(args:Array<String>){
    val a=readWav(File(args[0]));val b=readWav(File(args[1]));val dest=File(args[2]).apply{mkdirs()}
    check(Presets.all.size==16&&Presets.all.map{it.id}.distinct().size==16)
    val plan=ScriptDirector.analyse("Narrator: The night was silent.\nAlex: Did you hear that?\nMia: It was only the wind.\nAlex: There was an explosion!",Language.EN,true,"cold_intimate",17)
    check(plan.segments.size==4&&plan.voices==3&&plan.segments[1].sid==plan.segments[3].sid&&plan.segments[3].presetId=="sub_impact")
    val sq=ScriptDirector.analyse("Arti: Përshëndetje.\nBesa: Mirëmëngjes!",Language.SQ,true,"clean",0);check(sq.roles==2&&sq.voices==1)
    check(runCatching{ScriptDirector.analyse(" ",Language.EN,true,"clean",17)}.isFailure)
    check(runCatching{ScriptDirector.analyse("x".repeat(6001),Language.EN,true,"clean",17)}.isFailure)
    val manual=ScriptDirector.analyse("Hello!",Language.EN,false,"robot",3);check(manual.segments.single().sid==3&&manual.segments.single().presetId=="robot")
    val raw=File(dest,"combined.pcm");val mp3=File(dest,"combined.mp3");mp3.delete()
    PcmWriter(raw).use{w->
        for(p in Presets.all){val audio=AudioEngine.mix(a,p);check(audio.rate==48000&&audio.frames>0&&audio.samples.all{it.isFinite()&&abs(it)<=.92});val f=File(dest,p.id+".pcm");PcmWriter(f).use{it.write(audio)};val m=File(dest,p.id+".mp3");m.delete();NativeMp3.encode(f,m);check(m.length()>1000);f.delete();println("PASS "+p.id)}
        w.write(AudioEngine.mix(a,Presets.get("cold_intimate")));w.gap(180);w.write(AudioEngine.mix(b,Presets.get("wide_cinematic"),MixControls(pitchSemitones=-2.0)));w.write(AudioEngine.outro(3));check(w.frames>OUTPUT_RATE*8)
    }
    for(k in listOf(128,192,256,320)){val f=if(k==256)mp3 else File(dest,"combined-$k.mp3");f.delete();NativeMp3.encode(raw,f,k);check(f.length()>1000)}
    raw.delete();println("HOST_PASS recognition, 16 DSP presets, pitch, outro, JNI LAME 4 bitrates")
}
