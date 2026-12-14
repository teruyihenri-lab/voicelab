package com.hanzi.voicelab.core

import kotlin.test.Test
import com.hanzi.voicelab.core.*
import java.io.*
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.*
private val data="fake onnx bytes for storage test only".toByteArray()
private val hash=MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it.toInt() and 255)}
private fun manifest(id:String="test-voice",sha:String=hash,category:String="Anime",rate:Int=40000)="""schema=${VoicePacks.SCHEMA}
id=$id
title=Test Voice
category=$category
model_bytes=${data.size}
sha256=$sha
sample_rate=$rate
target_pitch_hz=170.5
speaker_id=2
source=Local fixture
license=Test only
"""
private fun archive(manifest:String=manifest(),modelName:String="voice.onnx",extra:Boolean=false):ByteArray {val b=ByteArrayOutputStream();ZipOutputStream(b).use{z->fun put(n:String,v:ByteArray){z.putNextEntry(ZipEntry(n));z.write(v);z.closeEntry()};put("voice.properties",manifest.toByteArray());put(modelName,data);if(extra)put("extra",data)};return b.toByteArray()}
class VoicePackStorageTest { @Test fun validatesAndPublishesAtomically(){val root=Files.createTempDirectory("pack-smoke").toFile();try{var calls=0
    fun install(bytes:ByteArray,validator:(VoicePack)->Unit={calls++;check(it.model.readBytes().contentEquals(data))})=VoicePacks.install(ByteArrayInputStream(bytes),root,validate=validator)
    fun reject(label:String,block:()->Unit){check(runCatching{block()}.isFailure){"Unexpected acceptance: $label"};check(root.listFiles()!!.none{it.name.startsWith(".import-")});println("PASS reject $label")}
    val p=install(archive());check(p.sampleRate==40000&&p.speakerId==2L&&p.targetPitchHz==170.5&&p.category=="Anime");check(VoicePacks.installed(root)==listOf(p)&&calls==1);println("PASS install/round-trip")
    reject("duplicate ID"){install(archive())};reject("bad hash"){install(archive(manifest("bad-hash","0".repeat(64))))};reject("traversal"){install(archive(manifest("../outside")))};reject("unknown category"){install(archive(manifest("bad-cat",category="Unknown")))};reject("sample rate"){install(archive(manifest("bad-rate",rate=44100)))};reject("unexpected ZIP entry"){install(archive(manifest("extra"),extra=true))};reject("zip slip"){install(archive(manifest("slip"),"../voice.onnx"))};reject("inference failure"){install(archive(manifest("failed"))){error("simulated model validation failure")}};reject("cancel"){VoicePacks.install(ByteArrayInputStream(archive(manifest("cancel"))),root,{error("cancelled")}){}}
    check(VoicePacks.installed(root)==listOf(p)&&calls==1);p.model.writeBytes(byteArrayOf(1));check(VoicePacks.installed(root).isEmpty());println("PASS corrupt-length hidden\nVOICE_PACK_STORAGE_SMOKE_PASS (mock model only; no ONNX inference claim)")
}finally{root.deleteRecursively()}}

}
