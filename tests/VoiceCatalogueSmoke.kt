import com.hanzi.voicelab.core.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun main(){
    val hash="a".repeat(64)
    val row="test-community\tCartoons\tTest (community)\t1000\t$hash\thttps://github.com/owner/repo/actions/runs/1/artifacts/2\t2026-12-21T00:00:00Z"
    fun parse(s:String)=VoiceCatalogue.read(ByteArrayInputStream((VoiceCatalogue.HEADER+"\n"+s+"\n").toByteArray()))
    val a=parse(row).single();check(a.id=="test-community"&&a.isAvailable(Instant.parse("2026-12-20T00:00:00Z")))
    check(!a.isAvailable(Instant.parse("2026-12-21T00:00:00Z")))
    val changed=a.copy(url="https://github.com/owner/repo/actions/runs/3/artifacts/4")
    check(VoiceCatalogue.merge(listOf(a),listOf(changed)).single()==changed)
    val bytes=VoiceCatalogue.encode(listOf(a));check(VoiceCatalogue.read(bytes.inputStream()).single()==a)
    fun zip(name:String,extra:Boolean=false):ByteArray{val out=ByteArrayOutputStream();ZipOutputStream(out).use{z->z.putNextEntry(ZipEntry(name));z.write(bytes);z.closeEntry();if(extra){z.putNextEntry(ZipEntry("extra.txt"));z.write(1);z.closeEntry()}};return out.toByteArray()}
    check(VoiceCatalogue.read(zip("voice-catalog.tsv").inputStream()).single()==a)
    val bad=listOf(row+"\n"+row,row.replace("https://","http://"),row.replace("https://github.com","https://user@github.com"),row.replace("/2\t","/2?token=secret\t"),row.replace("test-community","../escape"),row.replace("Cartoons","Wrong"),row.replace(hash,"bad"),row.replace("1000","9999999999"),row.replace("2026-12-21T00:00:00Z","bad"))
    for(x in bad)check(runCatching{parse(x)}.isFailure)
    for(z in listOf(zip("../voice-catalog.tsv"),zip("voice-catalog.tsv",true)))check(runCatching{VoiceCatalogue.read(z.inputStream())}.isFailure)
    val pack=VoicePack(a.id,a.title,a.category,a.modelBytes,a.modelSha256,40000,120.0,0,"source","license",File("unused"))
    VoiceCatalogue.verify(pack,listOf(a));check(runCatching{VoiceCatalogue.verify(pack.copy(sha256="b".repeat(64)),listOf(a))}.isFailure)
    val root=kotlin.io.path.createTempDirectory("vl-catalog-test").toFile()
    try{
        val installed=File(root,"test-community").apply{mkdirs()}
        File(installed,"voice.properties").writeText("schema=hanzi-rvc-v2-f0-768-v1\nid=test-community\ntitle=Test (community)\ncategory=Cartoons\nmodel_bytes=1000\nsha256=$hash\nsample_rate=40000\ntarget_pitch_hz=120\nspeaker_id=0\nsource=source\nlicense=license\n")
        File(installed,"voice.onnx").writeBytes(ByteArray(1000));File(installed,".ready").writeText(hash)
        val shared=File(root,"shared").apply{mkdirs()};File(shared,"keep").writeText("keep")
        check(VoicePacks.installed(root).size==1);VoicePacks.remove(root,"test-community");check(VoicePacks.installed(root).isEmpty()&&File(shared,"keep").isFile)
        check(runCatching{VoicePacks.remove(root,"../shared")}.isFailure)
    }finally{root.deleteRecursively()}
    println("PASS catalogue TSV/ZIP, merge, expiry, 11 rejection cases, model binding and safe individual deletion")
}
