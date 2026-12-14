package com.hanzi.voicelab.core

import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.util.Base64
import kotlin.test.Test

/** Non-seekable Python ZIP_STORED fixture uses data descriptors like real Actions artifacts.
 * The tiny payload is intentionally NOT an ONNX model; this is a storage regression test. */
class StoredDescriptorTest {
    private val fixture=Base64.getDecoder().decode("UEsDBBQACAAAAG6ijl0AAAAAAAAAAAAAAAAKAAAAdm9pY2Uub25ueFN0b3JlZCBkZXNjcmlwdG9yIGZpeHR1cmUgb25seSwgbm90IGEgbmV1cmFsIG1vZGVsUEsHCOabNigyAAAAMgAAAFBLAwQUAAgAAABuoo5dAAAAAAAAAAAAAAAAEAAAAHZvaWNlLnByb3BlcnRpZXNzY2hlbWE9aGFuemktcnZjLXYyLWYwLTc2OC12MQppZD1zdG9yZWQtZGVzY3JpcHRvci10ZXN0CnRpdGxlPVN0b3JlZCBEZXNjcmlwdG9yIFRlc3QKY2F0ZWdvcnk9Q2FydG9vbnMKbW9kZWxfYnl0ZXM9NTAKc2hhMjU2PWFhYTFkYWY1NjFmOWY5ZmQ1ZjQ3ZGM1ZjZlMTE3ZWI0ZjVlMGY0MTVhY2MyNTE3MDZhZWQxMTg5Yzg0OWQxZTMKc2FtcGxlX3JhdGU9NDAwMDAKdGFyZ2V0X3BpdGNoX2h6PTEyMC4wCnNwZWFrZXJfaWQ9MApzb3VyY2U9U3RydWN0dXJhbCBmaXh0dXJlIG9ubHkKbGljZW5zZT1UZXN0IG9ubHkKUEsHCCuODVckAQAAJAEAAFBLAQIUAxQACAAAAG6ijl3mmzYoMgAAADIAAAAKAAAAAAAAAAAAAACAAQAAAAB2b2ljZS5vbm54UEsBAhQDFAAIAAAAbqKOXSuODVckAQAAJAEAABAAAAAAAAAAAAAAAIABagAAAHZvaWNlLnByb3BlcnRpZXNQSwUGAAAAAAIAAgB2AAAAzAEAAAAA")
    @Test fun importStoredDescriptorAndRejectCorruption(){
        val root=Files.createTempDirectory("stored-descriptor").toFile()
        try{
            val corrupted=fixture.clone();corrupted[40]=(corrupted[40].toInt() xor 1).toByte()
            var calls=0
            check(runCatching{VoicePacks.install(ByteArrayInputStream(corrupted),root){calls++}}.isFailure)
            check(calls==0&&root.listFiles()!!.isEmpty())
            val pack=VoicePacks.install(ByteArrayInputStream(fixture),root){calls++;check(it.modelBytes==50L)}
            check(calls==1&&pack.id=="stored-descriptor-test"&&VoicePacks.installed(root).size==1)
            check(!java.io.File(pack.model.parentFile,".download.zip").exists())
            VoicePacks.remove(root,pack.id);check(root.listFiles()!!.isEmpty())
        }finally{root.deleteRecursively()}
    }
}
