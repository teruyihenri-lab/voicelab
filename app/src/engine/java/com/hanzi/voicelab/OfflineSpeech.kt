package com.hanzi.voicelab

import android.content.Context
import com.hanzi.voicelab.core.*
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

class OfflineSpeech(context:Context,private val language:Language,private val cancel:AtomicBoolean,progress:(String)->Unit):LocalSpeech {
    private val tts:OfflineTts
    private val references:List<FloatArray>
    init {
        val root=ModelStore.ensure(context,language,cancel,progress)
        references=if(language==Language.POCKET)listOf("A_intimate.wav","B_authority.wav","C_wide.wav").map{readReferenceWave(File(root,"refs/$it"))}else emptyList()
        val model=when(language){
            Language.POCKET -> OfflineTtsModelConfig(pocket=OfflineTtsPocketModelConfig(
                lmFlow=File(root,"lm_flow.int8.onnx").path,
                lmMain=File(root,"lm_main.int8.onnx").path,
                encoder=File(root,"encoder.onnx").path,
                decoder=File(root,"decoder.int8.onnx").path,
                textConditioner=File(root,"text_conditioner.onnx").path,
                vocabJson=File(root,"vocab.json").path,
                tokenScoresJson=File(root,"token_scores.json").path,
                voiceEmbeddingCacheCapacity=3),numThreads=4,provider="cpu")
            Language.EN -> OfflineTtsModelConfig(kokoro=OfflineTtsKokoroModelConfig(
            model=File(root,"model.onnx").path,voices=File(root,"voices.bin").path,tokens=File(root,"tokens.txt").path,
            dataDir=File(root,"espeak-ng-data").path,lexicon=File(root,"lexicon-us-en.txt").path+","+File(root,"lexicon-zh.txt").path),numThreads=4,provider="cpu")
        Language.SQ -> OfflineTtsModelConfig(vits=OfflineTtsVitsModelConfig(model=File(root,"model.onnx").path,tokens=File(root,"tokens.txt").path,dataDir=File(root,"espeak-ng-data").path),numThreads=4,provider="cpu")
        }
        progress("Po hap modelin lokal…")
        tts=OfflineTts(config=OfflineTtsConfig(model=model,maxNumSentences=1))
        try{require(language==Language.POCKET||tts.numSpeakers()>=Voices.list(language).size){"Modeli nuk përmban zërat e deklaruar."};require(tts.sampleRate() in 8000..96000)}catch(t:Throwable){tts.free();throw t}
    }
    override fun synthesize(text:String,sid:Int,speed:Float):MonoAudio {
        check(!cancel.get()){ "U anulua." }
        require(Voices.list(language).any{it.sid==sid})
        val generated=if(language==Language.POCKET) tts.generateWithConfigAndCallback(text,GenerationConfig(
            speed=speed,sid=0,referenceAudio=references[sid],referenceSampleRate=24000,numSteps=8),
            { if(cancel.get())0 else 1 }) else tts.generate(text,sid,speed)
        check(!cancel.get()){ "U anulua." };return MonoAudio(generated.samples,generated.sampleRate)
    }
    override fun close(){tts.free()}
}

/** Read the three bundled research references: PCM16, mono, 24 kHz. No audio from
 * these files is written directly into the generated narration. */
private fun readReferenceWave(file:File):FloatArray {
    val bytes=file.readBytes();require(bytes.size in 44..2_000_000)
    val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun tag():String { val a=ByteArray(4);b.get(a);return String(a,Charsets.US_ASCII) }
    require(tag()=="RIFF");b.int;require(tag()=="WAVE")
    var fmt=false;var data:FloatArray?=null
    while(b.remaining()>=8){val name=tag();val n=b.int;require(n>=0&&n<=b.remaining());val end=b.position()+n
        if(name=="fmt "){require(n>=16);val format=b.short.toInt() and 65535;val channels=b.short.toInt() and 65535;val rate=b.int;b.int;b.short;val bits=b.short.toInt() and 65535;require(format==1&&channels==1&&rate==24000&&bits==16);fmt=true}
        if(name=="data"){require(n%2==0&&n>=48000);data=FloatArray(n/2){b.short.toFloat()/32768f}}
        b.position(end+if(n%2==1&&end<b.limit())1 else 0)
    }
    require(fmt);return requireNotNull(data)
}
