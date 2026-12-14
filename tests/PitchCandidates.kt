import com.hanzi.voicelab.core.*
import java.io.File
import java.nio.*
fun main(args:Array<String>){
 val root=File(args[0]);val b=File(root,"input.f32").readBytes();val x=FloatArray(b.size/4);ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x)
 val pitch=CharacterVoiceEngine::class.java.getDeclaredMethod("pitch",FloatArray::class.java,Double::class.javaPrimitiveType);pitch.isAccessible=true
 for(st in listOf(-14.0,-13.0,-12.0,-11.5,-11.0,-10.5,-10.0,-9.5,-9.0,-8.5,-8.0,-7.0,-6.0)){
 val ratio=Math.pow(2.0,st/12);val y=pitch.invoke(CharacterVoiceEngine,x,ratio) as FloatArray;val bb=ByteBuffer.allocate(y.size*4).order(ByteOrder.LITTLE_ENDIAN);bb.asFloatBuffer().put(y);File(root,"pitch-$st.f32").writeBytes(bb.array());println("$st ${y.size}")
 }
}
