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

object RenderJob {
    fun generate(context:Context,plan:ScriptPlan,controls:MixControls,kbps:Int,outro:Int,referenceMix:Boolean,voiceOnly:Boolean,characterStrength:Double,cancel:AtomicBoolean,progress:(Int,String)->Unit):RenderResult {
        val outputs=File(context.filesDir,"exports").apply{mkdirs()};val id=UUID.randomUUID().toString().take(12)
        val raw=File(outputs,".$id.pcm.partial");val mp3=File(outputs,".$id.mp3.partial");val final=File(outputs,"hanzi-$id.mp3")
        require(outputs.usableSpace>180L*1024*1024){"Nevojitet hapësirë e lirë për audion."}
        fun active(){check(!cancel.get()){ "U anulua." }}
        val useReference=referenceMix&&!voiceOnly
        val rate=if(useReference)REFERENCE_RATE else OUTPUT_RATE
        var converter:RvcVoiceConverter?=null;var converterId:String?=null
        val packs=VoicePacks.installed(File(context.filesDir,"voice-packs")).associateBy{it.id}
        var contentModel:File?=null;var pitchModel:File?=null
        fun effect(input:MonoAudio,segment:Segment):MonoAudio {
            val pack=segment.voicePackId?.let{requireNotNull(packs[it]){"Voice pack missing: $it"}}
            if(characterStrength==0.0)return input
            if(pack==null&&segment.character!=CharacterVoice.VENOM_RVC)return CharacterVoiceEngine.transform(input,segment.character,characterStrength)
            val key=pack?.id?:"venom"
            if(converter==null||converterId!=key){
                converter?.close();converter=null;converterId=null;active()
                progress(0,"Po hap modelin lokal RVC: ${pack?.title?:"Venom"}")
                val content=contentModel?:File(ModelStore.ensureFolder(context,"contentvec",cancel){progress(0,it)},"contentvec.onnx").also{contentModel=it}
                val pitch=pitchModel?:File(ModelStore.ensureFolder(context,"rmvpe",cancel){progress(0,it)},"rmvpe.onnx").also{pitchModel=it}
                converter=if(pack==null)RvcVoiceConverter(content,pitch,cancel,File(ModelStore.ensureFolder(context,"venom",cancel){progress(0,it)},"venom.onnx"))else RvcVoiceConverter(content,pitch,cancel,pack.model,pack.sampleRate,pack.targetPitchHz,pack.speakerId)
                converterId=key
            }
            return requireNotNull(converter).convert(input,characterStrength)
        }
        try{
            var frames=0L
            val original=if(useReference)ReferenceMixer(ModelStore.ensureFolder(context,"coldmix",cancel){progress(0,it)})else null
            OfflineSpeech(context,plan.language,cancel){progress(0,it)}.use{speech->
                PcmWriter(raw,rate).use{writer->
                    val session=if(!useReference&&!voiceOnly)CinematicSession(controls)else null
                    val regions=original?.let{ mixer -> ReferenceRegions(mixer,controls){audio->
                        active();writer.write(audio);require(writer.frames<=rate*600L){"Maksimumi 10 minuta audio për projekt."}
                    }}
                    plan.segments.forEachIndexed{i,s->
                        active();progress(5+i*80/plan.segments.size,"Segmenti ${i+1}/${plan.segments.size} · ${s.role}")
                        val p=Presets.get(s.presetId)
                        // Pocket research used native speed (1.0); the original mix did not retime speech.
                        val speed=(if(useReference||voiceOnly)controls.speed else p.speed*controls.speed).coerceIn(.7f,1.3f)
                        val voice=effect(speech.synthesize(s.text,s.sid,speed),s);active()
                        val secondary=s.layerSid?.let{sid->active();if(sid==s.sid)voice else effect(speech.synthesize(s.text,sid,speed),s)}
                        active()
                        if(voiceOnly){
                            writer.write(CharacterVoiceEngine.dryStereo(voice,secondary,controls.pitchSemitones));if(i<plan.segments.lastIndex)writer.gap(if(plan.segments[i+1].role==s.role)150 else 250)
                        }else if(original!=null&&regions!=null){
                            var phrase=original.preparePhrase(voice,controls.pitchSemitones)
                            if(secondary!=null)phrase=original.layer(phrase,original.preparePhrase(secondary,if(s.layerSid==s.sid)-2.0 else controls.pitchSemitones))
                            val next=plan.segments.getOrNull(i+1)
                            val gap=when{next==null->450;next.role!=s.role->650;s.text.endsWith('?')->700;p.impact>.5->1000;else->650}
                            regions.append(s.presetId,phrase,gap)
                        }else{
                            val gap=if(i==plan.segments.lastIndex)620 else if(plan.segments[i+1].role!=s.role)300 else if(p.impact>.5)430 else 210
                            writer.write(requireNotNull(session).render(voice,secondary,p,gap,s.layerSid==s.sid,finish=i==plan.segments.lastIndex&&outro==0,accent=i==0||plan.segments[i-1].presetId!=s.presetId||p.impact>.5))
                        }
                        require(writer.frames<=rate*600L){"Maksimumi 10 minuta audio për projekt."}
                    }
                    active();if(regions!=null){regions.outro(if(controls.music>0.0)outro else 0)}else if(outro>0&&!voiceOnly){writer.write(requireNotNull(session).outro(outro))}
                    frames=writer.frames
                }
            }
            active();progress(88,"Po kodoj MP3 me LAME…");NativeMp3.encode(raw,mp3,kbps,rate);active();progress(94,"Po dekodoj MP3 për kontroll…")
            val expected=frames.toDouble()/rate;validateMp3(mp3,expected,cancel,rate)
            active();check(mp3.renameTo(final)){"Nuk u ruajt eksporti."};progress(100,"MP3 gati");return RenderResult(final,expected,plan.segments.size,plan.voices,plan.styles)
        }finally{converter?.close();raw.delete();mp3.delete()}
    }
    /** Real full MediaCodec decode, not just file existence. Detect bad tracks, stalls and truncated audio. */
    fun validateMp3(file:File,expected:Double,cancel:AtomicBoolean,rate:Int=OUTPUT_RATE){
        val extractor=MediaExtractor();var decoder:MediaCodec?=null
        try{
            extractor.setDataSource(file.path);require(extractor.trackCount>=1)
            val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)=="audio/mpeg"}?:error("MP3 nuk përmban pistë audio/mpeg")
            extractor.selectTrack(track);val format=extractor.getTrackFormat(track);require(format.getInteger(MediaFormat.KEY_SAMPLE_RATE)==rate)
            require(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==2)
            if(format.containsKey(MediaFormat.KEY_DURATION)){val seconds=format.getLong(MediaFormat.KEY_DURATION)/1e6;require(abs(seconds-expected)<max(.18,expected*.015)){"Kohëzgjatja e MP3 nuk përputhet."}}
            val codec=MediaCodec.createDecoderByType("audio/mpeg");decoder=codec;codec.configure(format,null,null,0);codec.start()
            val info=MediaCodec.BufferInfo();var inputDone=false;var outputDone=false;var lastProgress=System.nanoTime();var bytes=0L
            while(!outputDone){check(!cancel.get()){ "U anulua." };check((System.nanoTime()-lastProgress)/1e9<15){"Dekoduesi ngeci."}
                if(!inputDone){val index=codec.dequeueInputBuffer(10000);if(index>=0){val buffer=codec.getInputBuffer(index)?:error("Decoder input buffer missing");buffer.clear();val n=extractor.readSampleData(buffer,0);if(n<0){codec.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}else{codec.queueInputBuffer(index,0,n,extractor.sampleTime,0);extractor.advance()};lastProgress=System.nanoTime()}}
                val out=codec.dequeueOutputBuffer(info,10000);if(out>=0){bytes+=info.size;outputDone=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0;codec.releaseOutputBuffer(out,false);lastProgress=System.nanoTime()}else if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){lastProgress=System.nanoTime()}
            }
            require(bytes>0&&bytes.toDouble()/(4*rate)>=expected*.95){"MP3 i dekoduar është i paplotë."}
        }finally{try{decoder?.stop()}catch(_:Exception){};try{decoder?.release()}catch(_:Exception){};extractor.release()}
    }
}
