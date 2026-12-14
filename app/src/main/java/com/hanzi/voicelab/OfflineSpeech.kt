package com.hanzi.voicelab

import android.content.Context
import com.hanzi.voicelab.core.*
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

object ModelStore {
    /** All model files are packaged in the APK. Extract to private storage, hash each file.
     * No network code and no Android platform TTS fallback. */
    fun ensure(context:Context,lang:Language,cancel:AtomicBoolean,progress:(String)->Unit):File {
        val folder=if(lang==Language.EN)"kokoro" else "sq"
        val lines=context.assets.open("models/manifest.sha256").bufferedReader().use{it.readLines()}
        val required=lines.filter{it.isNotBlank()}.map{val fields=it.split('\t');require(fields.size==3);Triple(fields[0],fields[1].toLong(),fields[2])}.filter{it.third.startsWith("$folder/")}
        require(required.isNotEmpty()){ "Modeli offline mungon në APK." }
        val root=File(context.filesDir,"model-v1").apply{mkdirs()}
        val dest=File(root,folder)
        val version=MessageDigest.getInstance("SHA-256").digest(required.joinToString("\n").toByteArray()).hex()
        val ready=File(dest,".verified")
        if(ready.isFile&&ready.readText()==version&&required.all{(_,size,path)->File(root,path).let{it.isFile&&it.length()==size}})return dest
        val needed=required.sumOf{it.second}
        require(root.usableSpace>needed+64*1024*1024L){"Nuk ka hapësirë të mjaftueshme për modelin offline."}
        val temp=File(root,"${folder}.partial");temp.deleteRecursively();temp.mkdirs()
        try{
            required.forEachIndexed{i,(hash,size,path)->
                check(!cancel.get()){ "U anulua." }
                require(path.startsWith("$folder/")&&!path.contains("..")&&!path.contains('\\'))
                val file=File(temp,path.removePrefix("$folder/"));file.parentFile!!.mkdirs()
                val md=MessageDigest.getInstance("SHA-256")
                context.assets.open("models/$path").use{input->file.outputStream().use{output->val buf=ByteArray(131072);while(true){check(!cancel.get()){ "U anulua." };val n=input.read(buf);if(n<0)break;md.update(buf,0,n);output.write(buf,0,n)}}}
                require(file.length()==size&&md.digest().hex()==hash){"Integriteti i modelit dështoi: $path"}
                if(i%20==0||i==required.lastIndex)progress("Po verifikoj modelin ${i+1}/${required.size}")
            }
            File(temp,".verified").writeText(version)
            if(dest.exists())dest.deleteRecursively()
            check(temp.renameTo(dest)){ "Nuk u ruajt modeli." }
        }finally{if(temp.exists())temp.deleteRecursively()}
        return dest
    }
    private fun ByteArray.hex()=joinToString(""){"%02x".format(it.toInt() and 255)}
}
class OfflineSpeech(context:Context,private val language:Language,private val cancel:AtomicBoolean,progress:(String)->Unit):LocalSpeech {
    private val tts:OfflineTts
    init {
        val root=ModelStore.ensure(context,language,cancel,progress)
        val model=if(language==Language.EN) OfflineTtsModelConfig(kokoro=OfflineTtsKokoroModelConfig(
            model=File(root,"model.onnx").path,voices=File(root,"voices.bin").path,tokens=File(root,"tokens.txt").path,
            dataDir=File(root,"espeak-ng-data").path,lexicon=File(root,"lexicon-us-en.txt").path+","+File(root,"lexicon-zh.txt").path),numThreads=4,provider="cpu")
        else OfflineTtsModelConfig(vits=OfflineTtsVitsModelConfig(model=File(root,"model.onnx").path,tokens=File(root,"tokens.txt").path,dataDir=File(root,"espeak-ng-data").path),numThreads=4,provider="cpu")
        progress("Po hap modelin lokal…")
        tts=OfflineTts(config=OfflineTtsConfig(model=model,maxNumSentences=1))
        try{require(tts.numSpeakers()>=Voices.list(language).size){"Modeli nuk përmban zërat e deklaruar."};require(tts.sampleRate() in 8000..96000)}catch(t:Throwable){tts.free();throw t}
    }
    override fun synthesize(text:String,sid:Int,speed:Float):MonoAudio {
        check(!cancel.get()){ "U anulua." };require(sid in 0 until tts.numSpeakers());val generated=tts.generate(text,sid,speed)
        check(!cancel.get()){ "U anulua." };return MonoAudio(generated.samples,generated.sampleRate)
    }
    override fun close(){tts.free()}
}
