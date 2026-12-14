import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
fun readFloats(file:File):FloatArray {val b=ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();return FloatArray(b.remaining()).also{b.get(it)}}
fun writeFloats(file:File,x:FloatArray){val b=ByteBuffer.allocate(x.size*4).order(ByteOrder.LITTLE_ENDIAN);b.asFloatBuffer().put(x);file.writeBytes(b.array())}
fun main(args:Array<String>){
    val mixer=ReferenceMixer(File(args[0]));val dir=File(args[1]);val out=File(args[2]).apply{mkdirs()}
    for(id in ReferenceProfiles.spoken+"dark_outro"){
        val x=readFloats(File(dir,"$id.f32"));val y=mixer.mix(x,id);writeFloats(File(out,"$id.f32"),y.audio.samples)
        check(y.audio.rate==REFERENCE_RATE&&y.audio.frames==x.size)
        check(y.audio.samples.indices.all{abs(y.audio.samples[it]-y.voice.samples[it]-y.music.samples[it])<1e-6f})
        println("REFERENCE $id frames=${y.audio.frames} finite=true")
    }
    val p=ScriptDirector.analyse("The room was silent. An explosion changed everything. We understood. The last light faded.",Language.POCKET,true,"cinematic_director",0,true)
    val plan=ReferenceProfiles.direct(p,true,true);check(plan.segments.all{it.sid in 0..2&&it.presetId in ReferenceProfiles.spoken});println(plan)
    check(ReferenceProfiles.direct(ScriptDirector.analyse("Hello.",Language.POCKET,false,"cold_intimate",2),false,false).segments.single().sid==2)
    val dry=readFloats(File(dir,"dry24.f32"));val res=ReferenceResampler.convert(dry,24000,44100);writeFloats(File(out,"resampled.f32"),res)
    val quiet=mixer.mix(readFloats(File(dir,"cold_intimate.f32")),"cold_intimate",MixControls(music=0.0));check(quiet.music.samples.all{it==0f})
    val pieces=mutableListOf<StereoAudio>();val regions=ReferenceRegions(mixer,MixControls(),{pieces.add(it)})
    val phrase=mixer.preparePhrase(MonoAudio(dry,24000));regions.append("cold_intimate",phrase,500);regions.append("cold_intimate",phrase,400);regions.append("wide_cinematic",phrase,400);regions.outro(3);check(pieces.size==3);println("REGIONS PASS ${pieces.map{it.frames}}")
    PcmWriter(File(out,"preview.pcm"),REFERENCE_RATE).use { writer->pieces.forEach{writer.write(it)} }
    println("PASS original mixer port, 5 profiles, reference voices, resampling, grouping and music off")
}
