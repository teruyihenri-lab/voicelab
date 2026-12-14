import com.hanzi.voicelab.core.*
import java.io.File
fun main(args:Array<String>){
    val cat=File(args[0]).inputStream().use{VoiceCatalogue.read(it)}
    val root=kotlin.io.path.createTempDirectory("vl-real-artifact").toFile()
    try{
        var validated=false
        val pack=File(args[1]).inputStream().use{input->VoicePacks.install(input,root){VoiceCatalogue.verify(it,cat);validated=true}}
        check(validated && pack.id=="mr-krabs-community" && VoicePacks.installed(root).single().id==pack.id)
        println("PASS actual per-voice downloadable artifact ${pack.id} ${pack.modelBytes} bytes SHA-256 ${pack.sha256}; no inference claim")
    }finally{root.deleteRecursively()}
}
