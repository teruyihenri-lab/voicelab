import com.hanzi.voicelab.core.*
import java.io.File

private val script="""Narrator: The city was still.
Voice: You heard nothing. But something was coming.
Narrator: Then an explosion tore through the night.
Guardian: I will not leave you behind.
Narrator: And for one moment, the whole world held its breath."""
fun main(args:Array<String>){
    val plan=ScriptDirector.analyse(script,Language.EN,true,"cinematic_director",13,true)
    val out=File(args[0]).apply{mkdirs()}
    if(args.size==1){
        val rows=plan.segments.mapIndexed{i,s->listOf(i+1,s.role,Voices.english[s.sid].name,s.layerSid?.let{Voices.english[it].name}?:"-",s.presetId,Presets.get(s.presetId).speed,s.text).joinToString("\t")}
        File(out,"plan.tsv").writeText(rows.joinToString("\n")+"\n")
        println("${plan.segments.size} segments, ${plan.roles} roles, ${plan.voices} voices, ${plan.styles} styles, ${plan.layers} layered phrases")
        return
    }
    val input=File(args[1]);val session=CinematicSession();val raw=File(out,"demo.pcm")
    PcmWriter(raw).use{writer->
        var voiceIndex=1
        for((i,s) in plan.segments.withIndex()){
            val p=Presets.get(s.presetId)
            val primary=readMono(File(input,"%02d.wav".format(voiceIndex++)))
            val layer=s.layerSid?.let{if(it==s.sid)primary else readMono(File(input,"%02d.wav".format(voiceIndex++)))}
            val gap=if(i==plan.segments.lastIndex)620 else if(plan.segments[i+1].role!=s.role)300 else if(p.impact>.5)430 else 210
            val audio=session.render(primary,layer,p,gap,s.layerSid==s.sid,accent=i==0||plan.segments[i-1].presetId!=s.presetId||p.impact>.5)
            valid(audio);println("${s.role} ${s.presetId} layer=${s.layerSid} ${writer.frames/48000.0}s -> ${(writer.frames+audio.frames)/48000.0}s")
            writer.write(audio)
        }
        writer.write(session.outro(3));println("${writer.frames/48000.0} seconds")
    }
}
