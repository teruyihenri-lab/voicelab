import com.hanzi.voicelab.core.AutoPitch
import kotlin.math.*
fun main(){
    fun near(a:Double,b:Double){check(abs(a-b)<1e-8){"$a != $b"}}
    near(AutoPitch.semitones(120.0,150.0),0.0)
    near(AutoPitch.semitones(120.0,120.0),0.0)
    near(AutoPitch.semitones(120.0,85.0),12*ln(85.0/120)/ln(2.0))
    near(AutoPitch.semitones(210.0,85.0),-12.0)
    near(AutoPitch.semitones(120.0,320.0),12.0)
    near(AutoPitch.semitones(210.0,150.0),12*ln(150.0/210)/ln(2.0))
    near(AutoPitch.semitones(100.0,100*2.0.pow(4.0/12)),4.0)
    near(AutoPitch.semitones(100.0,100*2.0.pow(-4.0/12)),-4.0)
    near(AutoPitch.semitones(100.0,100*2.0.pow(3.99/12)),0.0)
    near(AutoPitch.semitones(210.0,85.0,.5),-6.0)
    near(AutoPitch.semitones(null,85.0),0.0)
    near(AutoPitch.semitones(Double.NaN,85.0),0.0)
    near(AutoPitch.semitones(0.0,85.0),0.0)
    near(AutoPitch.semitones(210.0,85.0,0.0),0.0)
    check(runCatching{AutoPitch.semitones(120.0,-85.0)}.isFailure)
    check(runCatching{AutoPitch.semitones(120.0,85.0,1.1)}.isFailure)
    println("PASS: 16 auto-pitch policy checks; no acoustic equivalence claim")
}
