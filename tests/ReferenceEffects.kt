import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun main(args:Array<String>){
    require(args.size==2)
    val bytes=File(args[0]).readBytes();require(bytes.size%4==0)
    val x=FloatArray(bytes.size/4);ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x)
    val root=File(args[1]).apply{mkdirs()};val src=MonoAudio(x,24000)
    val profiles=CharacterVoice.inCategory("Effects");check(profiles.size==60)
    for(p in profiles){
        val y=CharacterVoiceEngine.transform(src,p,1.0);check(y.rate==24000&&y.samples.size==x.size&&y.samples.all{it.isFinite()})
        val b=ByteBuffer.allocate(y.samples.size*4).order(ByteOrder.LITTLE_ENDIAN);b.asFloatBuffer().put(y.samples)
        File(root,p.name.lowercase().replace('_','-')+".f32").writeBytes(b.array())
    }
    println("Rendered ${profiles.size} local effects from the identical input fixture")
}
