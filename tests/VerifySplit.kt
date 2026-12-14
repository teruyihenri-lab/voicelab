import com.hanzi.voicelab.core.*
import java.io.File
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

/** Actual V1.5 bytes, all seven components. Structure/hash test, not neural inference. */
fun main(args:Array<String>){
    val packageRoot=File(args[0]);val manifest=File(args[1]).inputStream().use{ComponentManifest.read(it)}
    val root=kotlin.io.path.createTempDirectory("verify-real-components").toFile()
    try{
        for(id in ModelComponents.ids){
            val zip=File(root,"test.zip")
            ZipOutputStream(zip.outputStream()).use{z->z.setLevel(0);val dir=File(packageRoot,id)
                for(file in dir.walkTopDown().filter{it.isFile}){z.putNextEntry(ZipEntry(file.relativeTo(dir).invariantSeparatorsPath));file.inputStream().use{it.copyTo(z)};z.closeEntry()}
            }
            zip.inputStream().use{ModelComponents.install(it,root,manifest,id)}
            check(ModelComponents.ready(root,manifest,id));zip.delete()
            println("PASS actual component $id: "+manifest.required(id).size+" files, "+manifest.size(id)+" bytes")
            ModelComponents.remove(root,id);check(!ModelComponents.ready(root,manifest,id))
        }
        println("PASS all seven original components; hashes, ZIP structure, independent installation and deletion")
    }finally{root.deleteRecursively()}
}
