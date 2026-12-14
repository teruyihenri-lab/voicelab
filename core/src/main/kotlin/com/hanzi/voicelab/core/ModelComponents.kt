package com.hanzi.voicelab.core

import java.io.File
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Data-only model components. Expected bytes and hashes come from the APK's trusted manifest. */
data class ComponentFile(val path:String,val bytes:Long,val sha256:String)
class ComponentManifest private constructor(val files:Map<String,List<ComponentFile>>) {
    fun size(id:String)=required(id).sumOf{it.bytes}
    fun required(id:String)=requireNotNull(files[id]){"Unknown model component: $id"}
    fun fingerprint(id:String)=ModelComponents.hashText(required(id).joinToString("\n"){"${it.sha256}\t${it.bytes}\t${it.path}"})
    companion object {
        fun read(input:InputStream):ComponentManifest {
            val bytes=input.use{ModelComponents.readBounded(it,2*1024*1024)}
            require(bytes.size<=2*1024*1024){"Component manifest too large"}
            val text=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
            val rows=linkedMapOf<String,MutableList<ComponentFile>>();val seen=mutableSetOf<String>()
            for(line in text.lineSequence().filter{it.isNotBlank()}){
                require(seen.size<5000){"Too many model files"}
                val f=line.split('\t');require(f.size==3&&ModelComponents.isHash(f[0])){"Invalid component manifest row"}
                val size=f[1].toLong();require(size in 0..1024L*1024*1024){"Invalid model file size"}
                val full=f[2];val id=full.substringBefore('/');val path=full.substringAfter('/',"")
                require(id in ModelComponents.ids&&ModelComponents.safePath(path)&&seen.add(full)){"Invalid/duplicate model path"}
                rows.getOrPut(id){mutableListOf()}.add(ComponentFile(path,size,f[0]))
            }
            require(rows.keys==ModelComponents.ids.toSet()){"Incomplete model manifest"}
            for((id,files) in rows){
                require(files.sumOf{it.bytes} in 1..1024L*1024*1024){"Component too large: $id"}
                val paths=files.map{it.path}.toSet()
                for(path in paths){var parent=path.substringBeforeLast('/',"");while(parent.isNotEmpty()){require(parent !in paths){"File/directory conflict"};parent=parent.substringBeforeLast('/',"")}}
            }
            return ComponentManifest(rows.mapValues{(_,v)->v.sortedBy{it.path}})
        }
    }
}
object ModelComponents {
    val ids=listOf("kokoro","sq","pocket","contentvec","rmvpe","venom","coldmix")
    private val hashRegex=Regex("[0-9a-f]{64}")
    internal fun isHash(s:String)=hashRegex.matches(s)
    internal fun safePath(s:String)=s.isNotEmpty()&&s.length<=512&&s.split('/').all{it.isNotEmpty()&&it!="."&&it!=".."&&!it.startsWith('.')&&it.none{c->c.isISOControl()||c=='\\'||c==':'}}
    internal fun readBounded(input:InputStream,limit:Int):ByteArray {
        val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=limit){"Input exceeds size limit"};out.write(buffer,0,n)}
        return out.toByteArray()
    }
    private fun ByteArray.hex()=joinToString(""){"%02x".format(it.toInt() and 255)}
    internal fun hashText(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).hex()
    fun ready(root:File,manifest:ComponentManifest,id:String):Boolean=runCatching{
        val required=manifest.required(id);val dir=File(root,id)
        dir.isDirectory&&File(dir,".verified").readText()==manifest.fingerprint(id)&&required.all{f->File(dir,f.path).let{it.isFile&&it.length()==f.bytes}}
    }.getOrDefault(false)
    fun requireInstalled(root:File,manifest:ComponentManifest,id:String):File {
        require(ready(root,manifest,id)){"Install model component: $id"};return File(root,id)
    }
    /** Stage a bounded ZIP on private storage; validate every file before atomic publication. */
    fun install(input:InputStream,root:File,manifest:ComponentManifest,id:String,active:()->Unit={},progress:(Int,Int)->Unit={_,_->}):File {
        val required=manifest.required(id);val total=manifest.size(id);val expected=required.associateBy{"payload/${it.path}"}
        require(root.isDirectory||root.mkdirs()){ "Cannot create component storage" }
        val dest=File(root,id);require(!dest.exists()){ "Component already exists; remove it before reinstalling" }
        val archiveLimit=total+16L*1024*1024
        require(root.usableSpace>total+archiveLimit+32L*1024*1024){"Insufficient free space for verified import"}
        val stage=Files.createTempDirectory(root.toPath(),".component-").toFile()
        try{
            val archive=File(stage,".download.zip");val data=File(stage,"data");check(data.mkdir())
            input.buffered().use{src->archive.outputStream().use{out->val b=ByteArray(131072);var received=0L;while(true){active();val n=src.read(b);if(n<0)break;received+=n;require(received<=archiveLimit){"Component ZIP too large"};out.write(b,0,n)}}}
            ZipFile(archive).use{zip->
                require(zip.size()==required.size+1){"Unexpected component entries"}
                val seen=mutableSetOf<String>();val entries=zip.entries();var count=0
                while(entries.hasMoreElements()){
                    active();val e=entries.nextElement();require(!e.isDirectory&&seen.add(e.name)){"Duplicate/directory entry"}
                    require(e.method==java.util.zip.ZipEntry.STORED||e.method==java.util.zip.ZipEntry.DEFLATED){"Unsupported ZIP method"}
                    if(e.name=="component.id"){
                        require(e.size in 1..64){"Invalid component identity"}
                        val identity=zip.getInputStream(e).use{readBounded(it,64)};require(identity.size.toLong()==e.size&&String(identity,Charsets.UTF_8)=="$id\n"){"Wrong component identity"};val crc=CRC32();crc.update(identity);require(crc.value==e.crc){"Identity CRC mismatch"};continue
                    }
                    val f=requireNotNull(expected[e.name]){"Unknown component file: ${e.name}"}
                    require(e.size==f.bytes&&e.crc>=0){"Unexpected file size"}
                    val file=File(data,f.path);require(file.parentFile!!.isDirectory||file.parentFile!!.mkdirs())
                    val md=MessageDigest.getInstance("SHA-256");val crc=CRC32();var written=0L
                    zip.getInputStream(e).use{src->file.outputStream().use{out->val b=ByteArray(131072);while(true){active();val n=src.read(b);if(n<0)break;written+=n;require(written<=f.bytes){"File exceeds manifest"};md.update(b,0,n);crc.update(b,0,n);out.write(b,0,n)}}}
                    require(written==f.bytes&&crc.value==e.crc&&md.digest().hex()==f.sha256){"Component integrity failed: ${f.path}"}
                    count++;progress(count,required.size)
                }
                require(seen==expected.keys+"component.id"){"Incomplete component"}
            }
            active();check(archive.delete());File(data,".verified").writeText(manifest.fingerprint(id));active()
            check(!dest.exists()&&data.renameTo(dest)){"Could not publish verified component"}
            return dest
        }finally{stage.deleteRecursively()}
    }
    fun remove(root:File,id:String){
        require(id in ids);val dest=File(root,id);require(dest.isDirectory){"Component not installed"}
        val tomb=File(root,".removed-"+UUID.randomUUID());check(dest.renameTo(tomb));check(tomb.deleteRecursively()){ "Removed from library; temporary files remain" }
    }
}
