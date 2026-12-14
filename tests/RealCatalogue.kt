import com.hanzi.voicelab.core.*
import java.io.File
import java.time.Instant

fun main(args:Array<String>){
    val cat=File(args[0]).inputStream().use{VoiceCatalogue.read(it)}
    check(cat.size==4 && cat.map{it.id}.toSet()==setOf("mr-krabs-community","minecraft-villager-community","french-narrator-community","gary-the-snail-community"))
    check(cat.all{it.isAvailable(Instant.parse("2026-12-14T20:10:00Z"))})
    check(cat.all{!it.isAvailable(Instant.parse("2026-12-22T00:00:00Z"))})
    val root=kotlin.io.path.createTempDirectory("real-pack-catalog").toFile()
    try{
        for(id in listOf("french-narrator-community","gary-the-snail-community")){
            val p=File(args[1],"$id.zip").inputStream().use{input->VoicePacks.install(input,root){VoiceCatalogue.verify(it,cat)}}
            check(p.id==id && p.model.isFile && p.model.length()==p.modelBytes)
            println("PASS actual pack structure and catalogue binding: $id ${p.modelBytes}")
        }
        check(VoicePacks.installed(root).size==2)
        VoicePacks.remove(root,"french-narrator-community")
        check(VoicePacks.installed(root).single().id=="gary-the-snail-community")
        println("PASS individual deletion leaves other real model installed")
    }finally{root.deleteRecursively()}
    println("PASS actual 4-entry catalogue; two real archived model imports; structure/hash only, no inference claim")
}
