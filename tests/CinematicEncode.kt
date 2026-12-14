import com.hanzi.voicelab.core.*
import java.io.File
fun main(args:Array<String>){
    val src=File(args[0]); val out=File(args[1]).apply{mkdirs()}
    for (f in src.listFiles().orEmpty().filter{it.extension=="pcm"}.sortedBy{it.name}) {
        val bitrates=if(f.name=="demo.pcm") listOf(128,192,256,320) else listOf(320)
        for (rate in bitrates) {
            val m=File(out,"${f.nameWithoutExtension}-$rate.mp3");m.delete();NativeMp3.encode(f,m,rate)
            check(m.length()>1000);println("PASS ${m.name} ${m.length()} bytes")
        }
    }
}
