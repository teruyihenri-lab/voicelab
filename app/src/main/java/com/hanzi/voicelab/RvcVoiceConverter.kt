package com.hanzi.voicelab

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.hanzi.voicelab.core.AutoPitch
import com.hanzi.voicelab.core.MonoAudio
import com.hanzi.voicelab.core.ReferenceResampler
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*

/** Private evaluation of the community VenomMovieV8 model. No network or fallback.
 * Pipeline follows the CPU-tested research: ContentVec, RMVPE, pitch-conditioned RVC. */
class RvcVoiceConverter(root: File, private val cancel: AtomicBoolean, private val model:File=File(root,"venom.onnx"), private val sampleRate:Int=32000, private val targetHz:Double=85.0, private val speakerId:Long=0L): AutoCloseable {
    private val env=OrtEnvironment.getEnvironment()
    private val sessions=mutableListOf<OrtSession>()
    private val content:OrtSession
    private val pitch:OrtSession
    private val synth:OrtSession
    init {
        require(sampleRate in setOf(32000,40000,48000)&&targetHz in 40.0..450.0&&speakerId in 0..65535)
        fun load(file:File):OrtSession {
            active()
            require(file.isFile){"RVC model missing: ${file.name}"}
            return OrtSession.SessionOptions().use{ o ->
                o.setIntraOpNumThreads(4);o.setInterOpNumThreads(1)
                env.createSession(file.absolutePath,o).also{sessions.add(it)}
            }
        }
        try {
            content=load(File(root,"contentvec.onnx"));pitch=load(File(root,"rmvpe.onnx"));synth=load(model)
            check(content.inputNames.contains("audio")&&content.outputNames.contains("unit12"))
            check(pitch.inputNames.containsAll(setOf("waveform","threshold"))&&pitch.outputNames.contains("pitchf"))
            check(synth.inputNames.containsAll(setOf("feats","p_len","pitch","pitchf","sid"))&&synth.outputNames.contains("audio"))
        }catch(t:Throwable){close();throw t}
    }
    private fun active(){check(!cancel.get()){ "U anulua." }}
    private fun floats(x:FloatArray,vararg shape:Long)=OnnxTensor.createTensor(env,FloatBuffer.wrap(x),shape)
    private fun longs(x:LongArray,vararg shape:Long)=OnnxTensor.createTensor(env,LongBuffer.wrap(x),shape)
    private data class ArrayResult(val data:FloatArray,val shape:LongArray)
    private fun run(session:OrtSession,inputs:Map<String,OnnxTensor>,name:String):ArrayResult {
        try {
            active()
            return session.run(inputs,setOf(name)).use{result->
                active();val tensor=result.get(name).orElseThrow{IllegalStateException("Missing RVC output: $name")} as OnnxTensor
                val buffer=tensor.floatBuffer;val values=FloatArray(buffer.remaining());buffer.get(values)
                require(values.isNotEmpty()&&values.all{it.isFinite()}){"Invalid RVC output: $name"}
                ArrayResult(values,(tensor.info as TensorInfo).shape.copyOf())
            }
        }finally{inputs.values.forEach{it.close()}}
    }
    fun convert(input:MonoAudio,strength:Double):MonoAudio {
        require(strength in 0.0..1.0); if(strength==0.0)return input
        val source=ReferenceResampler.convert(input.samples,input.rate,16000)
        require(source.size in 1600..960000){"RVC phrase length outside 0.1-60 seconds"}
        val pad=8000
        // Reflect padding works even for an utterance shorter than the pad.
        fun reflect(i:Int):Int{val period=2*(source.size-1);val p=Math.floorMod(i,period);return if(p<source.size)p else period-p}
        val wave=FloatArray(source.size+2*pad){source[reflect(it-pad)]}
        val enc=run(content,mapOf("audio" to floats(wave,1L,wave.size.toLong())),"unit12")
        val f0=run(pitch,mapOf("waveform" to floats(wave,1L,wave.size.toLong()),"threshold" to floats(floatArrayOf(.3f),1L)),"pitchf").data
        require(enc.shape.size==3&&enc.shape[0]==1L&&enc.shape[2]==768L&&enc.data.size==enc.shape[1].toInt()*768){"Unexpected ContentVec dimensions"}
        val n=min(enc.shape[1].toInt()*2,f0.size);require(n>100)
        val voiced=f0.take(n).filter{it in 50f..600f}.sorted()
        val median=if(voiced.isEmpty())targetHz else voiced[voiced.size/2].toDouble()
        val shift=AutoPitch.semitones(median,targetHz,strength)
        val ratio=2.0.pow(shift/12.0)
        val fine=FloatArray(n){(f0[it].coerceAtLeast(0f)*ratio).toFloat()}
        val lo=1127.0*ln(1+50.0/700);val hi=1127.0*ln(1+1100.0/700)
        val coarse=LongArray(n){i-> if(fine[i]<=0f)1L else ((1127.0*ln(1+fine[i]/700.0)-lo)*254/(hi-lo)+1).coerceIn(1.0,255.0).roundToLong()}
        val feats=FloatArray(n*768){i->enc.data[((i/768)/2)*768+i%768]}
        val len=n.toLong()
        val generated=run(synth,mapOf("feats" to floats(feats,1L,len,768L),"p_len" to longs(longArrayOf(len),1L),"pitch" to longs(coarse,1L,len),"pitchf" to floats(fine,1L,len),"sid" to longs(longArrayOf(speakerId),1L)),"audio").data
        val offset=sampleRate/2;val expected=(source.size.toDouble()*sampleRate/16000).roundToInt()
        val end=min(generated.size-offset,offset+expected)
        require(end>offset){"RVC audio too short"}
        val out=generated.copyOfRange(offset,end)
        require(out.size>=expected*.90){"RVC audio truncated"}
        val peak=out.maxOf{abs(it)};require(peak>1e-6f){"RVC produced silence"}
        val gain=.86f/peak;val fade=min(out.size/2,sampleRate/100)
        for(i in out.indices){val g=min(1f,min(i.toFloat()/max(1,fade),(out.lastIndex-i).toFloat()/max(1,fade)));out[i]*=gain*g}
        return MonoAudio(out,sampleRate)
    }
    override fun close(){sessions.asReversed().forEach{try{it.close()}catch(_:Exception){}};sessions.clear()}
}
