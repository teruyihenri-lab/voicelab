import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.*
import java.security.MessageDigest
import kotlin.math.*
fun main(args:Array<String>){
 val cases=File(args[0]).listFiles()!!.filter{it.extension=="f32"}.sortedBy{it.name}
 check(cases.size==4)
 val profiles=CharacterVoice.inCategory("Effects");check(profiles.size==60)
 for(f in cases){
  val b=f.readBytes();val x=FloatArray(b.size/4);ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x)
  val hashes=mutableSetOf<String>();val input=MonoAudio(x,24000)
  for(p in profiles){
   val y=CharacterVoiceEngine.transform(input,p);check(y.rate==24000 && y.samples.size==x.size && y.samples.all{it.isFinite()}){"${f.name} $p format"}
   check(y.samples.maxOf{abs(it)}<=.88001f && sqrt(y.samples.sumOf{it.toDouble()*it}/y.samples.size)>.001){"${f.name} $p signal"}
   val bytes=ByteBuffer.allocate(y.samples.size*4).order(ByteOrder.LITTLE_ENDIAN);bytes.asFloatBuffer().put(y.samples)
   val h=MessageDigest.getInstance("SHA-256").digest(bytes.array()).joinToString(""){"%02x".format(it)};check(hashes.add(h)){"duplicate ${f.name} $p"}
  }
  println("PASS ${f.name}: ${profiles.size} distinct, finite, duration-preserving local outputs")
 }
 println("PASS 240/240 local speech/effect signal checks. No original equivalence implied.")
}
