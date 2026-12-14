import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.*
import kotlin.math.*
fun main(args:Array<String>){
 val root=File(args[0]);val b=File(root,"input.f32").readBytes();val x=FloatArray(b.size/4);ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x)
 val input=MonoAudio(x,24000)
 val y=CharacterVoiceEngine.transform(input,CharacterVoice.ABYSS,1.0)
 check(y.rate==24000 && y.samples.size==x.size && y.samples.all{it.isFinite()}); check(y.samples.maxOf{abs(it)}<=.88001f)
 val bb=ByteBuffer.allocate(y.samples.size*4).order(ByteOrder.LITTLE_ENDIAN);bb.asFloatBuffer().put(y.samples);File(root,"candidate-abyss.f32").writeBytes(bb.array())
 val sample=MonoAudio(x.copyOfRange(0,24000*5),24000)
 for(strength in listOf(0.0,.25,.5,.75,1.0)){
  val z=CharacterVoiceEngine.transform(sample,CharacterVoice.ABYSS,strength);check(z.samples.size==sample.samples.size&&z.samples.all{it.isFinite()});if(strength==0.0)check(z.samples.contentEquals(sample.samples))
 }
 for(rate in listOf(16000,22050,24000,44100,48000)){
  for(hz in listOf(80.0,110.0,220.0,330.0)){
   val a=MonoAudio(FloatArray(rate*2){i->(.15*sin(2*PI*hz*i/rate)+.05*sin(4*PI*hz*i/rate)).toFloat()},rate)
   val z=CharacterVoiceEngine.transform(a,CharacterVoice.ABYSS,1.0);check(z.samples.size==48000&&z.samples.all{it.isFinite()}&&z.samples.maxOf{abs(it)}<=.88001f)
  }
 }
 val silent=CharacterVoiceEngine.transform(MonoAudio(FloatArray(24000),24000),CharacterVoice.ABYSS);check(silent.samples.all{it==0f})
 println("PASS: reference fixture, 5 strengths, 20 rate/pitch combinations, silence; no Android or exact-match claim")
}
