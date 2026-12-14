package com.hanzi.voicelab.core
import java.util.Locale

enum class Language(val label:String) { POCKET("English • Pocket TTS (Reference)"), EN("English • Kokoro"), SQ("Shqip • Piper Edon") }
data class Voice(val sid:Int,val name:String)
object Voices {
    // IDs 0–27 from official Kokoro v1.0 model mapping.
    val english = listOf("af_alloy","af_aoede","af_bella","af_heart","af_jessica","af_kore","af_nicole","af_nova","af_river","af_sarah","af_sky","am_adam","am_echo","am_eric","am_fenrir","am_liam","am_michael","am_onyx","am_puck","am_santa","bf_alice","bf_emma","bf_isabella","bf_lily","bm_daniel","bm_fable","bm_george","bm_lewis").mapIndexed{ i,n -> Voice(i,n) }
    val pocket = listOf(Voice(0,"Reference A · Intimate"),Voice(1,"Reference B · Authority"),Voice(2,"Reference C · Wide"))
    fun list(lang:Language)=when(lang){Language.POCKET->pocket;Language.EN->english;Language.SQ->listOf(Voice(0,"Edon"))}
}
data class Segment(val text:String,val role:String,val sid:Int,val presetId:String,val reason:String,val layerSid:Int?=null,val character:CharacterVoice=CharacterVoice.NONE,val voicePackId:String?=null)
data class ScriptPlan(val language:Language,val segments:List<Segment>) {
    val voices:Int get()=segments.flatMap{listOfNotNull(it.sid,it.layerSid)}.distinct().size
    val layers:Int get()=segments.count{it.layerSid!=null}
    val roles:Int get()=segments.map{it.role.lowercase(Locale.ROOT)}.distinct().size
    val styles:Int get()=segments.map{it.presetId}.distinct().size
}
object ScriptDirector {
    const val MAX_CHARS=6000
    private val label = Regex("^([\\p{L}][\\p{L}\\p{N} _-]{0,23}):\\s+(.+)$")
    private val metadata=setOf("title","note","subject","warning","example","chapter","summary","titulli","shënim","kapitulli","përmbledhje")
    private val rolePool=listOf(13,3,14,9,17,7,25,21,18,0,26,2,16,5,15,4,12,23,19,1,24,10,11,20,27,6,8,22)
    private val moods=listOf(
        Triple("horror",Regex("\\b(horror|terrified|ghost|haunted|nightmare|terror|frikë|tmerr|fantazmë|makth)\\b",RegexOption.IGNORE_CASE),"tension"),
        Triple("sub_impact",Regex("\\b(explosion|impact|thunder|boom|shpërthim|goditje|bubullimë)\\b",RegexOption.IGNORE_CASE),"impact"),
        Triple("cold_intimate",Regex("\\b(secret|silence|silent|darkness|whisper|alone|heshtje|sekret|vetëm|errësirë|pëshpërit)\\b",RegexOption.IGNORE_CASE),"mister"),
        Triple("epic",Regex("\\b(victory|rise|battle|courage|unstoppable|fitorja|guxim|ngrihu|betejë)\\b",RegexOption.IGNORE_CASE),"dramë"),
        Triple("warm_story",Regex("\\b(love|remember|home|hope|family|friend|dashuri|kujtoj|familje|shpresë|shtëpi)\\b",RegexOption.IGNORE_CASE),"emocion"),
        Triple("bright",Regex("\\b(discover|learn|amazing|why|how|zbuloni|mëso|pse|si)\\b",RegexOption.IGNORE_CASE),"shpjegim"))
    /** Deterministic local recognition: explicit roles and lexical cues, not a semantic LLM. */
    fun analyse(text:String,language:Language,auto:Boolean,manualPreset:String,manualSid:Int,layering:Boolean=false):ScriptPlan {
        require(text.isNotBlank()){ "Shkruaj tekstin." }
        require(text.length<=MAX_CHARS){ "Maksimumi $MAX_CHARS karaktere për gjenerim." }
        require(Voices.list(language).any{it.sid==manualSid}){"Zë i pavlefshëm."}
        Presets.get(manualPreset)
        val lines=text.replace("\r\n","\n").replace('\r','\n').lineSequence().map{it.trim()}.filter{it.isNotBlank()}.toList()
        val validLabels=lines.mapNotNull{label.matchEntire(it)?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT)}.filter{it !in metadata}
        // A single colon could be prose. Require two labelled lines or an explicit narrator label.
        val dialogue = validLabels.size>=2 || validLabels.any{it in listOf("narrator","narratori","narration")}
        val pool=if(language==Language.POCKET)listOf(0,1,2)else rolePool
        val roleIds=linkedMapOf<String,Int>()
        var quoteIndex=0
        val result=mutableListOf<Segment>()
        for(line in lines){
            val m=if(auto&&dialogue) label.matchEntire(line) else null
            val key=m?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT)
            val hasRole=m!=null&&key !in metadata
            val quoted=auto&&!hasRole&&(line.startsWith('"')||line.startsWith('“')||line.startsWith('—'))
            val role=when{hasRole->m!!.groupValues[1].trim(); quoted->"Dialog ${(++quoteIndex-1)%2+1}";else->"Narrator"}
            val raw=when{hasRole->m!!.groupValues[2].trim();quoted->line.trim('"','“','”','—',' ');else->line}
            if(raw.isBlank())continue
            val normalized=role.lowercase(Locale.ROOT).let{if(it in listOf("narratori","narration"))"narrator" else it}
            val sid=if(!auto||language==Language.SQ)manualSid else roleIds.getOrPut(normalized){
                if(language==Language.EN)require(roleIds.size<rolePool.size){"Shumë folës; maksimumi ${rolePool.size}."}
                if(normalized=="narrator"&&!roleIds.containsValue(manualSid))manualSid
                else pool.firstOrNull{it !in roleIds.values}?:pool[roleIds.size%pool.size]
            }
            for(chunk in chunks(raw)){
                val mood=if(auto)moods.firstOrNull{it.second.containsMatchIn(chunk)} else null
                val basePreset=if(manualPreset=="cinematic_director")"dark_authority" else manualPreset
                val style=when{!auto->basePreset;mood!=null->mood.first;hasRole||quoted->"dialogue";chunk.endsWith('!')->"bright";else->basePreset}
                result.add(Segment(chunk,role,sid,style,mood?.third?:if(auto)"strukturë / zgjedhje bazë" else "manual"))
            }
        }
        require(result.isNotEmpty()){ "Nuk u gjet tekst për lexim." }
        require(result.size<=180){ "Shumë segmente. Shkurto tekstin." }
        val directed=result.mapIndexed { i,s ->
            val style=if(auto&&manualPreset=="cinematic_director"&&s.reason=="strukturë / zgjedhje bazë") {
                when { result.size==1 -> "dark_authority"; i==0 -> "cold_intimate"; i==result.lastIndex -> "wide_cinematic"; i==result.lastIndex-1&&result.size>=4&&s.role.lowercase(Locale.ROOT) in listOf("narrator","narratori","narration") -> "epic"; else -> "dark_authority" }
            } else s.presetId
            val layer=if(layering&&style in setOf("sub_impact","epic","wide_cinematic","dark_authority")&&s.text.length<=150) {
                when(language){Language.SQ->0;Language.POCKET->(s.sid+1)%3;Language.EN->listOf(14,3,13,25,17).first{it!=s.sid}}
            } else null
            s.copy(presetId=style,layerSid=layer,reason=if(style!=s.presetId)"cinematic arc" else s.reason)
        }
        return ScriptPlan(language,directed)
    }
    private fun chunks(s:String):List<String>{
        val sentences=s.split(Regex("(?<=[.!?…])\\s+")).filter{it.isNotBlank()}
        return sentences.flatMap{ sentence ->
            if(sentence.length<=240)listOf(sentence) else {
                val out=mutableListOf<String>();var rest=sentence
                while(rest.length>240){ val cut=rest.lastIndexOf(' ',240).let{if(it>=1)it else 240}; out+=rest.take(cut);rest=rest.drop(cut).trimStart() }
                if(rest.isNotBlank())out+=rest;out
            }
        }
    }
}
