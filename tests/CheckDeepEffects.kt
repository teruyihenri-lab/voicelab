import com.hanzi.voicelab.core.*
import kotlin.math.*
fun main(){
 for(p in listOf(CharacterVoice.GIANT,CharacterVoice.GRANITE)){
  for(rate in listOf(16000,22050,24000,44100,48000)){
   for(hz in listOf(80.0,110.0,220.0,330.0)){
    val a=MonoAudio(FloatArray(rate*2){i->(.15*sin(2*PI*hz*i/rate)+.05*sin(4*PI*hz*i/rate)).toFloat()},rate)
    for(strength in listOf(0.0,.25,.5,.75,1.0)){
     val y=CharacterVoiceEngine.transform(a,p,strength)
     check(y.samples.all{it.isFinite()})
     if(strength==0.0)check(y.rate==rate&&y.samples.contentEquals(a.samples))
     else check(y.rate==24000&&y.samples.size==48000&&y.samples.maxOf{abs(it)}<=.88001f)
    }
   }
  }
  val z=CharacterVoiceEngine.transform(MonoAudio(FloatArray(24000),24000),p);check(z.samples.all{it==0f})
 }
 println("PASS: 200 deep-profile strength/rate/pitch combinations plus silence. No acoustic parity claim.")
}
