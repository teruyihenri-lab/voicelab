import com.hanzi.voicelab.core.*
import java.io.*
import java.security.MessageDigest
import java.util.zip.*
import kotlin.io.path.createTempDirectory
fun main(){
 val data=ByteArray(16384){(it*17).toByte()};val sha=MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it.toInt() and 255)}
 val rows=ModelComponents.ids.map{"$sha\t${data.size}\t$it/model.onnx"}
 val manifest=ComponentManifest.read(rows.joinToString("\n").byteInputStream())
 check(manifest.size("kokoro")==data.size.toLong())
 val root=createTempDirectory("components-test").toFile()
 fun zip(id:String,bytes:ByteArray=data,name:String="payload/model.onnx",extra:Boolean=false):ByteArray{
  val out=ByteArrayOutputStream();ZipOutputStream(out).use{z->fun put(n:String,v:ByteArray){z.putNextEntry(ZipEntry(n));z.write(v);z.closeEntry()};put("component.id","$id\n".toByteArray());put(name,bytes);if(extra)put("extra",data)};return out.toByteArray()
 }
 try{
  fun install(id:String,b:ByteArray=zip(id),active:()->Unit={})=ModelComponents.install(b.inputStream(),root,manifest,id,active)
  fun reject(block:()->Unit){check(runCatching(block).isFailure);check(root.listFiles()!!.none{it.name.startsWith(".component-")})}
  reject{install("kokoro",zip("sq"))};reject{install("kokoro",zip("kokoro",data.map{0.toByte()}.toByteArray()))};reject{install("kokoro",zip("kokoro",name="../outside"))};reject{install("kokoro",zip("kokoro",extra=true))};reject{install("kokoro",active={error("cancelled")})}
  val a=install("kokoro");val b=install("rmvpe");check(File(a,"model.onnx").readBytes().contentEquals(data));check(ModelComponents.ready(root,manifest,"kokoro")&&ModelComponents.ready(root,manifest,"rmvpe"));reject{install("kokoro")}
  ModelComponents.remove(root,"kokoro");check(!ModelComponents.ready(root,manifest,"kokoro")&&ModelComponents.ready(root,manifest,"rmvpe"));check(File(b,"model.onnx").isFile)
  reject{ModelComponents.remove(root,"../outside")};File(b,"model.onnx").writeBytes(byteArrayOf(1));check(!ModelComponents.ready(root,manifest,"rmvpe"))
  reject{ComponentManifest.read((rows+rows.first()).joinToString("\n").byteInputStream())};reject{ComponentManifest.read(rows.drop(1).joinToString("\n").byteInputStream())}
  println("PASS component staging, separate install/removal, hash mismatch, traversal, extra entries, duplicate, cancellation, corrupt length and manifest rejection")
 }finally{root.deleteRecursively()}
}
