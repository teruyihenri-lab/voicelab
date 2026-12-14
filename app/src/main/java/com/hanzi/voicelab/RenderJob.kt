package com.hanzi.voicelab
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaCodec
import com.hanzi.voicelab.core.*
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*

data class RenderResult(val file:File,val seconds:Double,val segments:Int,val voices:Int,val styles:Int)
object RenderJob {
    fun generate(context:Context,plan:ScriptPlan,controls:MixControls,kbps:Int,outro:Int,cancel:AtomicBoolean,progress:(Int,String)->Unit):RenderResult {
        val outputs=File(context.filesDir,"exports").apply{mkdirs()};val id=UUID.randomUUID().toString().take(12)
        val raw=File(outputs,".$id.pcm.partial");val mp3=File(outputs,".$id.mp3.partial");val final=File(outputs,"hanzi-$id.mp3")
        require(outputs.usableSpace>180L*1024*1024){"Nevojitet hapësirë e lirë për audion."}
        fun active(){check(!cancel.get()){ "U anulua." }}
        try{
            var frames=0L
            OfflineSpeech(context,plan.language,cancel){progress(0,it)}.use{speech->
                val session=CinematicSession(controls)
                PcmWriter(raw).use{writer->
                    plan.segments.forEachIndexed{i,s->active();progress(5+i*80/plan.segments.size,"Segmenti ${i+1}/${plan.segments.size} · ${s.role}")
                        val p=Presets.get(s.presetId);val voice=speech.synthesize(s.text,s.sid,(p.speed*controls.speed).coerceIn(.7f,1.3f));active()
                        val secondary=s.layerSid?.let{ sid ->
                            active(); if(sid==s.sid) voice else speech.synthesize(s.text,sid,(p.speed*controls.speed).coerceIn(.7f,1.3f))
                        }
                        active()
                        val gap=if(i==plan.segments.lastIndex) 620 else if(plan.segments[i+1].role!=s.role) 300 else if(p.impact>.5) 430 else 210
                        writer.write(session.render(voice,secondary,p,gap,s.layerSid==s.sid,finish=i==plan.segments.lastIndex&&outro==0,accent=i==0||plan.segments[i-1].presetId!=s.presetId||p.impact>.5))
                        require(writer.frames<=OUTPUT_RATE*600L){"Maksimumi 10 minuta audio për projekt."}
                    }
                    if(outro>0){active();writer.write(session.outro(outro))};frames=writer.frames
                }
            }
            active();progress(88,"Po kodoj MP3 me LAME…");NativeMp3.encode(raw,mp3,kbps);active();progress(94,"Po dekodoj MP3 për kontroll…")
            val expected=frames.toDouble()/OUTPUT_RATE;validateMp3(mp3,expected,cancel)
            active();check(mp3.renameTo(final)){"Nuk u ruajt eksporti."};progress(100,"MP3 gati");return RenderResult(final,expected,plan.segments.size,plan.voices,plan.styles)
        }finally{raw.delete();mp3.delete()}
    }
    /** Real full MediaCodec decode, not just file existence. Detect bad tracks, stalls and truncated audio. */
    fun validateMp3(file:File,expected:Double,cancel:AtomicBoolean){
        val extractor=MediaExtractor();var decoder:MediaCodec?=null
        try{
            extractor.setDataSource(file.path);require(extractor.trackCount>=1)
            val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)=="audio/mpeg"}?:error("MP3 nuk përmban pistë audio/mpeg")
            extractor.selectTrack(track);val format=extractor.getTrackFormat(track);require(format.getInteger(MediaFormat.KEY_SAMPLE_RATE)==OUTPUT_RATE)
            require(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==2)
            if(format.containsKey(MediaFormat.KEY_DURATION)){val seconds=format.getLong(MediaFormat.KEY_DURATION)/1e6;require(abs(seconds-expected)<max(.18,expected*.015)){"Kohëzgjatja e MP3 nuk përputhet."}}
            val codec=MediaCodec.createDecoderByType("audio/mpeg");decoder=codec;codec.configure(format,null,null,0);codec.start()
            val info=MediaCodec.BufferInfo();var inputDone=false;var outputDone=false;var lastProgress=System.nanoTime();var bytes=0L
            while(!outputDone){check(!cancel.get()){ "U anulua." };check((System.nanoTime()-lastProgress)/1e9<15){"Dekoduesi ngeci."}
                if(!inputDone){val index=codec.dequeueInputBuffer(10000);if(index>=0){val buffer=codec.getInputBuffer(index)?:error("Decoder input buffer missing");buffer.clear();val n=extractor.readSampleData(buffer,0);if(n<0){codec.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}else{codec.queueInputBuffer(index,0,n,extractor.sampleTime,0);extractor.advance()};lastProgress=System.nanoTime()}}
                val out=codec.dequeueOutputBuffer(info,10000);if(out>=0){bytes+=info.size;outputDone=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0;codec.releaseOutputBuffer(out,false);lastProgress=System.nanoTime()}else if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){lastProgress=System.nanoTime()}
            }
            require(bytes>0&&bytes.toDouble()/(4*OUTPUT_RATE)>=expected*.95){"MP3 i dekoduar është i paplotë."}
        }finally{try{decoder?.stop()}catch(_:Exception){};try{decoder?.release()}catch(_:Exception){};extractor.release()}
    }
}
