package com.hanzi.voicelab
import android.content.Context
import com.hanzi.voicelab.core.*
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object RuntimeAvailability { const val installed=false }
/** The base APK deliberately contains no native inference libraries. */
class RvcVoiceConverter(content:File,pitch:File,cancel:AtomicBoolean,model:File,sampleRate:Int=32000,targetHz:Double=85.0,speakerId:Long=0):AutoCloseable {
    init { error("Install the signed VoiceLab engine APK first") }
    fun convert(input:MonoAudio,strength:Double):MonoAudio=error("Engine not installed")
    override fun close(){}
}
object RenderJob {
    fun generate(context:Context,plan:ScriptPlan,controls:MixControls,kbps:Int,outro:Int,referenceMix:Boolean,voiceOnly:Boolean,characterStrength:Double,cancel:AtomicBoolean,progress:(Int,String)->Unit):RenderResult=error("Engine not installed")
}
