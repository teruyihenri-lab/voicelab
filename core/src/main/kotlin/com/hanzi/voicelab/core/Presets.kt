package com.hanzi.voicelab.core

/** Values are authored DSP starting points, not a reconstruction of another speaker's identity. */
data class Preset(val id:String, val title:String, val description:String,
    val hp:Double=85.0, val lp:Double=7600.0, val body:Double=0.0, val presence:Double=0.0,
    val threshold:Double=-19.0, val ratio:Double=2.0, val saturation:Double=0.05,
    val reverb:Double=0.05, val tail:Double=0.5, val delayMs:Double=110.0, val delayWet:Double=0.02,
    val bassFraction:Double=0.08, val targetRms:Double=-20.0, val sideDb:Double=-13.0,
    val musicLp:Double=1300.0, val impact:Double=0.0, val music:Double=0.0,
    val speed:Float=1f, val modulation:Double=0.0, val bitDepth:Int=16)

object Presets {
    val all = listOf(
        Preset("clean","Clean Studio","Narracion e pastër, pa muzikë",reverb=0.0,delayWet=0.0,ratio=1.5),
        Preset("cold_intimate","Cold Intimate","Zë i afërt, atmosferë e errët",90.0,5200.0,2.0,-1.0,-18.0,1.8,.07,.10,.7,115.0,.035,.203,-22.95,-12.41,1150.0,0.0,.75,.93f),
        Preset("sub_impact","Sub Impact","Goditje bass kinematografike",90.0,5600.0,1.0,.5,-17.0,2.0,.09,.15,1.1,145.0,.045,.825,-16.18,-12.36,700.0,1.0,1.0,.96f),
        Preset("dark_authority","Dark Authority","Zë i thellë, i qartë, dominant",105.0,6800.0,1.5,1.8,-20.0,2.6,.12,.13,.9,105.0,.04,.178,-20.99,-10.1,1500.0,0.0,.85,.94f),
        Preset("wide_cinematic","Wide Cinematic","Hapësirë stereo dhe reverb",90.0,5000.0,2.8,-.8,-19.0,2.1,.10,.20,1.65,175.0,.065,.317,-18.66,-7.1,1500.0,.2,1.0,.92f),
        Preset("warm_story","Warm Story","Tregim i ngrohtë",hp=75.0,body=2.5,presence=1.0,reverb=.08,music=.2,speed=.98f),
        Preset("broadcast","Broadcast","Podcast dhe radio e pastër",hp=100.0,lp=9000.0,presence=3.5,threshold=-24.0,ratio=3.8,targetRms=-17.0,reverb=.015),
        Preset("soft_intimate","Soft Intimate","Ton i butë, i afërt",hp=95.0,lp=5800.0,body=1.5,presence=-2.0,ratio=1.4,reverb=.02,speed=.9f),
        Preset("telephone","Telephone","Zë telefonik",hp=350.0,lp=3300.0,presence=2.0,saturation=.22,reverb=0.0,delayWet=0.0,bitDepth=10),
        Preset("retro_radio","Retro Radio","Radio vintage",hp=230.0,lp=4200.0,saturation=.35,presence=2.5,reverb=.05,bitDepth=9),
        Preset("robot","Robot","Modulim sintetik",hp=150.0,lp=4200.0,modulation=.74,saturation=.22,bitDepth=10,delayWet=.1),
        Preset("horror","Horror","Tension, jehonë dhe dron",hp=80.0,lp=4200.0,body=4.0,reverb=.35,tail=2.1,delayMs=205.0,delayWet=.13,bassFraction=.35,sideDb=-7.0,music=.8,speed=.82f),
        Preset("epic","Epic Trailer","Dinamikë dramatike, impact",hp=90.0,lp=7600.0,body=3.0,presence=2.5,ratio=3.2,saturation=.14,reverb=.2,tail=1.3,impact=.65,music=.8,bassFraction=.36,targetRms=-18.0,speed=.92f),
        Preset("bright","Bright Explainer","Shpjegim i gjallë",hp=110.0,lp=10500.0,presence=3.0,ratio=2.2,speed=1.08f,targetRms=-19.0),
        Preset("dream","Dream Echo","Hapësirë dhe vonesë e butë",lp=6200.0,reverb=.32,tail=2.3,delayMs=280.0,delayWet=.17,music=.55,sideDb=-6.0,speed=.95f),
        Preset("dialogue","Dialogue","Dialog i qartë, pa efekte të rënda",hp=100.0,presence=1.5,reverb=.025,ratio=1.7),
        Preset("cinematic_director","Cinematic Director","Regji automatike e skenave, atmosferes dhe zerave",music=.85,body=1.5,reverb=.13,bassFraction=.18)
    )
    fun get(id:String):Preset = all.firstOrNull{it.id==id} ?: error("Unknown preset: $id")
}
data class MixControls(val intensity:Double=1.0, val bass:Double=1.0, val space:Double=1.0,
    val music:Double=1.0, val speed:Float=1f, val pitchSemitones:Double=0.0) {
    init { require(intensity in 0.0..1.5 && bass in 0.0..2.0 && space in 0.0..2.0 && music in 0.0..2.0 && speed in .7f..1.3f && pitchSemitones in -5.0..5.0) }
}
