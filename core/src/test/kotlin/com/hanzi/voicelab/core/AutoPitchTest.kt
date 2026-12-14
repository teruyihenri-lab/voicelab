package com.hanzi.voicelab.core

import kotlin.math.*
import kotlin.test.Test
import kotlin.test.assertEquals

class AutoPitchTest {
    @Test fun documentedPitchBehavior(){
        fun near(a:Double,b:Double){assertEquals(b,a,1e-8)}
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
    }
}
