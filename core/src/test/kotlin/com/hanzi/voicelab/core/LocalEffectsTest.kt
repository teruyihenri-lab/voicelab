package com.hanzi.voicelab.core

import kotlin.math.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalEffectsTest {
    @Test fun allSixtyEffectsAreDistinctBoundedDeterministicAndBypassable(){
        val n=48000;val x=FloatArray(n){i->val t=i/24000.0;val env=if(i in 600..(n-601))(.35+.65*sin(PI*t).pow(2)) else 0.0; (env*(.15*sin(2*PI*135*t)+.06*sin(2*PI*270*t)+.025*sin(2*PI*810*t)+.01*sin(2*PI*2400*t))).toFloat()}
        val input=MonoAudio(x,24000);val silence=MonoAudio(FloatArray(24000),24000)
        val profiles=CharacterVoice.inCategory("Effects");assertEquals(60,profiles.size)
        val seen=HashSet<Int>()
        for(p in profiles){
            val y=CharacterVoiceEngine.transform(input,p);assertEquals(24000,y.rate);assertEquals(n,y.samples.size)
            assertTrue(y.samples.all{it.isFinite()&&abs(it)<=.881f},p.name)
            assertTrue(sqrt(y.samples.sumOf{it.toDouble()*it}/n)>.005,p.name)
            assertTrue(!y.samples.contentEquals(x)&&seen.add(y.samples.contentHashCode()),"Duplicate: "+p.name)
            assertTrue(y.samples.contentEquals(CharacterVoiceEngine.transform(input,p).samples),p.name)
            assertTrue(CharacterVoiceEngine.transform(input,p,0.0)===input,p.name)
            assertTrue(CharacterVoiceEngine.transform(silence,p).samples.all{it==0f},p.name)
            assertTrue(!CharacterVoiceEngine.transform(input,p,.5).samples.contentEquals(y.samples),p.name)
        }
        assertEquals(60,seen.size)
        assertEquals(CharacterVoice.entries.toSet(),CharacterVoice.categories.flatMap{CharacterVoice.inCategory(it)}.toSet())
    }
}
