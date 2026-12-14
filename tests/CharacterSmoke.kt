import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

private fun readRaw(path:File):MonoAudio {
    val b=ByteBuffer.wrap(path.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    require(b.remaining()%4==0)
    val x=FloatArray(b.remaining()/4);b.asFloatBuffer().get(x)
    return MonoAudio(x,24000)
}
private fun peak(x:FloatArray)=x.maxOf{abs(it)}
private fun rms(x:FloatArray)=sqrt(x.sumOf{it.toDouble()*it}/x.size)
fun main(args:Array<String>){
    val input=readRaw(File(args[0]));val dir=File(args[1]).apply{mkdirs()}
    check(CharacterVoiceEngine.transform(input,CharacterVoice.NONE)===input)
    for(hz in listOf(120.0,210.0)){
        val sine=MonoAudio(FloatArray(24000*2){(.20*sin(2*PI*hz*it/24000)).toFloat()},24000)
        val estimate=requireNotNull(CharacterVoiceEngine.estimatePitch(sine))
        check(abs(estimate-hz)<2.0){"F0 estimator: $estimate vs $hz"}
        val y=CharacterVoiceEngine.transform(sine,CharacterVoice.ABYSS)
        val measured=requireNotNull(CharacterVoiceEngine.estimatePitch(y))
        check(abs(measured-52)<4.0){"Abyss target not reached: $measured"}
        check(y.samples.size==sine.samples.size)
        println("SINE $hz -> $measured Hz PASS")
    }
    for(profile in CharacterVoice.entries.filter{it!=CharacterVoice.VENOM_RVC}){
        val start=System.nanoTime();val y=CharacterVoiceEngine.transform(input,profile)
        check(y.samples.size==input.samples.size);check(peak(y.samples)<=1.0);check(rms(y.samples)>.005)
        val stereo=CharacterVoiceEngine.dryStereo(y)
        check(stereo.frames==input.samples.size*2);check(peak(stereo.samples)<=.89)
        PcmWriter(File(dir,profile.name.lowercase()+".pcm")).use{it.write(stereo)}
        val f0=CharacterVoiceEngine.estimatePitch(y)
        println("PROFILE ${profile.name} frames=${y.samples.size} f0=$f0 rms=${rms(y.samples)} peak=${peak(y.samples)} ms=${(System.nanoTime()-start)/1000000}")
    }
    for(profile in listOf(CharacterVoice.ABYSS,CharacterVoice.VENOM_DSP)){
        check(CharacterVoiceEngine.transform(input,profile,0.0)===input)
        val quiet=MonoAudio(FloatArray(24000),24000);check(CharacterVoiceEngine.transform(quiet,profile).samples.all{it==0f})
    }
    println("CHARACTER_SMOKE_PASS")
}
