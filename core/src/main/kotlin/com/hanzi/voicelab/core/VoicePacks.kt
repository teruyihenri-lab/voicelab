package com.hanzi.voicelab.core

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile
import java.util.zip.CRC32

/** Local, versioned, self-contained RVC v2/f0 pack. Common encoder and pitch models stay in the app. */
data class VoicePack(val id:String,val title:String,val category:String,val modelBytes:Long,val sha256:String,val sampleRate:Int,val targetPitchHz:Double,val speakerId:Long,val source:String,val license:String,val model:File)
object VoicePacks {
    val categories=listOf("Original voices","Effects","Natural","Cartoons","Movies & TV","Games","Anime","VTubers","Singers & rappers","Latin music","K-pop","Virtual singers","Famous people","Instruments","Other")
    const val SCHEMA="hanzi-rvc-v2-f0-768-v1"
    private const val MAX_MODEL=512L*1024*1024
    private const val MAX_MANIFEST=16384L
    private const val MAX_ARCHIVE=MAX_MODEL+MAX_MANIFEST+1024*1024
    private val idPattern=Regex("[a-z0-9][a-z0-9_-]{0,63}")
    private val hashPattern=Regex("[0-9a-f]{64}")
    private val names=setOf("voice.properties","voice.onnx")
    private val keys=setOf("schema","id","title","category","model_bytes","sha256","sample_rate","target_pitch_hz","speaker_id","source","license")
    private fun digest(file:File,active:()->Unit):String {val md=MessageDigest.getInstance("SHA-256");file.inputStream().use{val b=ByteArray(131072);while(true){active();val n=it.read(b);if(n<0)break;md.update(b,0,n)}};return md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}}
    private fun parse(file:File,model:File):VoicePack {
        require(file.isFile&&file.length() in 1..MAX_MANIFEST){"Invalid pack manifest"}
        val p=Properties();file.reader(Charsets.UTF_8).use{p.load(it)};require(p.stringPropertyNames()==keys){"Unexpected or missing manifest fields"}
        fun field(k:String,limit:Int=256):String {val v=p.getProperty(k).trim();require(v.isNotEmpty()&&v.length<=limit&&v.none{it.isISOControl()}){"Invalid $k"};return v}
        require(field("schema")==SCHEMA){"Unsupported model architecture"}
        val id=field("id",64);require(idPattern.matches(id)&&id!="venom") {"Invalid or reserved pack ID"}
        val title=field("title",96);val category=field("category");require(category in categories){"Unknown category"}
        val size=field("model_bytes").toLong();require(size in 1..MAX_MODEL){"Model exceeds supported file size"}
        val hash=field("sha256");require(hashPattern.matches(hash)){"Invalid SHA-256"}
        val rate=field("sample_rate").toInt();require(rate in setOf(32000,40000,48000)){"Unsupported sample rate"}
        val target=field("target_pitch_hz").toDouble();require(target in 40.0..450.0){"Invalid target pitch"}
        val sid=field("speaker_id").toLong();require(sid in 0..65535){"Invalid speaker ID"}
        return VoicePack(id,title,category,size,hash,rate,target,sid,field("source",512),field("license",256),model)
    }
    fun installed(root:File):List<VoicePack> = root.listFiles()?.filter{it.isDirectory&&idPattern.matches(it.name)}?.mapNotNull{dir->
        runCatching {val p=parse(File(dir,"voice.properties"),File(dir,"voice.onnx"));require(p.id==dir.name&&p.model.isFile&&p.model.length()==p.modelBytes&&File(dir,".ready").readText()==p.sha256);p}.getOrNull()
    }?.sortedWith(compareBy<VoicePack>{categories.indexOf(it.category)}.thenBy{it.title.lowercase()}.thenBy{it.id})?:emptyList()
    /** Remove only a selected installed pack. Never touch shared or bundled models. */
    fun remove(root:File,id:String){
        require(idPattern.matches(id)&&installed(root).any{it.id==id}){"Pack is not installed"}
        val source=File(root,id);val tomb=File(root,".removed-"+java.util.UUID.randomUUID())
        require(source.renameTo(tomb)){"Could not remove selected pack"}
        require(tomb.deleteRecursively()){"Pack removed from library; some temporary files could not be deleted"}
    }
    /** Never extract untrusted paths. Validate digest and actual inference before atomic publication. */
    fun install(input:InputStream,root:File,active:()->Unit={},validate:(VoicePack)->Unit):VoicePack {
        require(root.isDirectory||root.mkdirs());val temp=Files.createTempDirectory(root.toPath(),".import-").toFile()
        try {
            // GitHub artifact ZIPs can use STORED entries with data descriptors.
            // ZipInputStream rejects them; a bounded on-disk ZIP and central directory work.
            val archive=File(temp,".download.zip")
            input.buffered().use{src->archive.outputStream().use{out->
                val buf=ByteArray(131072);var received=0L
                while(true){active();val n=src.read(buf);if(n<0)break;received+=n;require(received<=MAX_ARCHIVE){"ZIP archive exceeds size limit"};out.write(buf,0,n)}
                require(received>0){"Empty ZIP archive"}
            }}
            val seen=mutableSetOf<String>();var total=0L
            ZipFile(archive).use{zip->
                require(zip.size()==names.size){"Pack must contain exactly two files"}
                val entries=zip.entries()
                while(entries.hasMoreElements()){
                    active();val entry=entries.nextElement()
                    require(!entry.isDirectory&&entry.name in names&&seen.add(entry.name)){"Invalid or duplicate pack entry"}
                    val limit=if(entry.name=="voice.onnx")MAX_MODEL else MAX_MANIFEST
                    require(entry.size in 1..limit&&entry.crc>=0){"Invalid pack entry size or CRC"}
                    require(entry.method==java.util.zip.ZipEntry.STORED||entry.method==java.util.zip.ZipEntry.DEFLATED){"Unsupported ZIP compression"}
                    var size=0L;val crc=CRC32();val output=File(temp,entry.name)
                    zip.getInputStream(entry).use{src->output.outputStream().use{out->
                        val buf=ByteArray(131072)
                        while(true){active();val n=src.read(buf);if(n<0)break;size+=n;total+=n;require(size<=limit&&size<=entry.size&&total<=MAX_MODEL+MAX_MANIFEST){"Pack exceeds file size limit"};crc.update(buf,0,n);out.write(buf,0,n)}
                    }}
                    require(size==entry.size&&crc.value==entry.crc){"ZIP entry CRC or size mismatch"}
                }
            }
            require(seen==names){"Pack must contain voice.properties and voice.onnx"}
            require(archive.delete()){"Could not remove temporary archive"}
            val p=parse(File(temp,"voice.properties"),File(temp,"voice.onnx"));val dest=File(root,p.id)
            require(!dest.exists()){"Pack ID already installed; no files replaced"}
            require(p.model.length()==p.modelBytes&&digest(p.model,active)==p.sha256){"Model SHA-256 or size mismatch"}
            active();validate(p);active();File(temp,".ready").writeText(p.sha256)
            require(!dest.exists()&&temp.renameTo(dest)){"Could not publish verified pack"}
            return p.copy(model=File(dest,"voice.onnx"))
        }finally{temp.deleteRecursively()}
    }
}
