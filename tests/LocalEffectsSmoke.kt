import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.*

private fun digest(x:FloatArray):String {val b=ByteBuffer.allocate(x.size*4).order(ByteOrder.LITTLE_ENDIAN);b.asFloatBuffer().put(x);return MessageDigest.getInstance("SHA-256").digest(b.array()).joinToString(""){"%02x".format(it)}}
fun main(args:Array<String>){
    val b=ByteBuffer.wrap(File(args[0]).readBytes()).order(ByteOrder.LITTLE_ENDIAN);val x=FloatArray(b.remaining()/4);b.asFloatBuffer().get(x)
    val input=MonoAudio(x,24000);val silence=MonoAudio(FloatArray(24000),24000);val dir=File(args[1]).apply{mkdirs()}
    val profiles=CharacterVoice.inCategory("Effects");check(profiles.size==60);check(profiles.map{it.title}.distinct().size==60)
    val hashes=mutableSetOf<String>();val orig=digest(x)
    for(p in profiles){
        val start=System.nanoTime();val y=CharacterVoiceEngine.transform(input,p);val hash=digest(y.samples)
        check(y.rate==input.rate&&y.samples.size==x.size);check(y.samples.all{it.isFinite()&&abs(it)<=.881f});val rms=sqrt(y.samples.sumOf{it.toDouble()*it}/y.samples.size);check(rms>.005);check(hash!=orig&&hashes.add(hash)){"Duplicate output $p"}
        check(digest(CharacterVoiceEngine.transform(input,p).samples)==hash){"Non-deterministic $p"}
        check(CharacterVoiceEngine.transform(input,p,0.0)===input);check(CharacterVoiceEngine.transform(silence,p).samples.all{it==0f})
        val half=CharacterVoiceEngine.transform(input,p,.5);check(half.samples.size==x.size&&half.samples.all{it.isFinite()});check(digest(half.samples)!=hash)
        val stereo=CharacterVoiceEngine.dryStereo(y);check(stereo.frames==x.size*2);PcmWriter(File(dir,p.name.lowercase()+".pcm")).use{it.write(stereo)}
        println("PASS ${p.name} samples=${y.samples.size} rms=$rms sha256=$hash ms=${(System.nanoTime()-start)/1000000}")
    }
    check(hashes.size==60);println("LOCAL_EFFECTS_SMOKE_PASS 60 distinct host DSP outputs; no site equivalence or Android listening claim")
}
