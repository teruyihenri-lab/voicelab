package com.hanzi.voicelab.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.time.Instant
import java.util.zip.ZipInputStream

/** Download metadata only. A listing is not an installed or acoustically approved voice. */
data class VoiceListing(val id:String,val title:String,val category:String,val modelBytes:Long,val modelSha256:String,val url:String,val expiresAt:Instant?) {
    fun isAvailable(now:Instant=Instant.now())=expiresAt==null||now.isBefore(expiresAt)
}
object VoiceCatalogue {
    const val HEADER="HANZI_VOICE_CATALOG_V1"
    private const val LIMIT=2*1024*1024
    private val idPattern=Regex("[a-z0-9][a-z0-9_-]{0,63}")
    private val hashPattern=Regex("[0-9a-f]{64}")
    private fun bounded(input:InputStream):ByteArray {
        val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=LIMIT){"Catalogue too large"};out.write(buffer,0,n)}
        return out.toByteArray()
    }
    fun read(input:InputStream):List<VoiceListing>{
        val raw=bounded(input)
        val bytes=if(raw.size>=4&&raw[0]==80.toByte()&&raw[1]==75.toByte()){
            ZipInputStream(ByteArrayInputStream(raw)).use{zip->
                val entry=requireNotNull(zip.nextEntry){"Empty catalogue archive"}
                require(!entry.isDirectory&&entry.name=="voice-catalog.tsv"){"Invalid catalogue entry"}
                val data=bounded(zip);zip.closeEntry();require(zip.nextEntry==null){"Unexpected catalogue entries"};data
            }
        }else raw
        val text=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        val lines=text.lineSequence().toList();require(lines.firstOrNull()==HEADER){"Invalid catalogue version"}
        val seen=mutableSetOf<String>();val out=mutableListOf<VoiceListing>()
        for(line in lines.drop(1).filter{it.isNotEmpty()}){
            require(out.size<5000){"Too many catalogue entries"}
            val f=line.split('\t');require(f.size==7){"Invalid catalogue row"}
            val (id,category,title)=f
            require(idPattern.matches(id)&&id!="venom"&&seen.add(id)){"Invalid or duplicate catalogue ID"}
            require(category in VoicePacks.categories&&title.isNotBlank()&&title.length<=96&&title.none{it.isISOControl()}){"Invalid catalogue title/category"}
            val size=f[3].toLong();require(size in 1..512L*1024*1024&&hashPattern.matches(f[4])){"Invalid model size/hash"}
            val url=URI(f[5]);require(f[5].length<=1024&&url.scheme=="https"&&url.host!=null&&url.rawUserInfo==null&&url.rawQuery==null&&url.rawFragment==null&&(url.port==-1||url.port==443)&&!url.rawPath.isNullOrBlank()){"Invalid HTTPS download URL"}
            val expiry=if(f[6]=="-")null else Instant.parse(f[6])
            out.add(VoiceListing(id,title,category,size,f[4],f[5],expiry))
        }
        return out.sortedWith(compareBy<VoiceListing>{VoicePacks.categories.indexOf(it.category)}.thenBy{it.title.lowercase()}.thenBy{it.id})
    }
    fun encode(entries:List<VoiceListing>):ByteArray {
        val text=buildString{append(HEADER).append('\n');for(e in entries)append(listOf(e.id,e.category,e.title,e.modelBytes.toString(),e.modelSha256,e.url,e.expiresAt?.toString()?:"-").joinToString("\t")).append('\n')}
        val bytes=text.toByteArray(Charsets.UTF_8);read(ByteArrayInputStream(bytes));return bytes
    }
    fun merge(old:List<VoiceListing>,fresh:List<VoiceListing>):List<VoiceListing> = read(ByteArrayInputStream(encode((old+fresh).associateBy{it.id}.values.toList())))
    fun verify(pack:VoicePack,entries:List<VoiceListing>){
        entries.firstOrNull{it.id==pack.id}?.let{e->require(pack.sha256==e.modelSha256&&pack.modelBytes==e.modelBytes&&pack.category==e.category&&pack.title==e.title){"Pack differs from the catalogue; use the matching ZIP"}}
    }
}
