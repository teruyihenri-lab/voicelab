package com.hanzi.voicelab.core
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URI
import kotlin.test.*

class DirectDownloadTest {
    private val url="https://github.com/teruyihenri-lab/voicelab/actions/runs/123/artifacts/456"
    private val credential="github_pat_"+ "a".repeat(40)
    private data class Reply(val code:Int,val redirect:String?=null,val data:ByteArray=byteArrayOf(),val size:Long=data.size.toLong())
    private class Fake(private val replies:List<Reply>):DirectDownload.Transport{
        val requests=mutableListOf<Pair<URI,String?>>()
        override fun open(uri:URI,bearer:String?):DirectDownload.Response{
            val r=replies[requests.size];requests.add(uri to bearer)
            return object:DirectDownload.Response{
                override val status=r.code;override val location=r.redirect;override val length=r.size
                override fun body()=ByteArrayInputStream(r.data)
                override fun close(){}
            }
        }
    }
    @Test fun directRedirectNoCredentialLeak(){
        val payload=ByteArray(600000){(it*7).toByte()}
        val fake=Fake(listOf(Reply(302,"https://productionresultssa0.blob.core.windows.net/results/archive?sig=temporary"),Reply(200,data=payload)))
        val progress=mutableListOf<Long>()
        val result=DirectDownload.read(url,credential,700000,{}, {n,_->progress.add(n)},fake){it.readBytes()}
        assertContentEquals(payload,result)
        assertEquals("https://api.github.com/repos/teruyihenri-lab/voicelab/actions/artifacts/456/zip",fake.requests[0].first.toString())
        assertEquals(credential,fake.requests[0].second)
        assertNull(fake.requests[1].second)
        assertEquals(payload.size.toLong(),progress.last())
    }
    @Test fun rejectsBadLinksAndRedirects(){
        for(link in listOf(url.replace("https:","http:"),url.replace("github.com","github.com.evil.test"),url.replace("voicelab","other"),url+"?token=bad",url.replace("github.com","alice@github.com"))) assertFails{DirectDownload.endpoint(link)}
        for(target in listOf("https://evil.test/file","http://production.blob.core.windows.net/file","https://production.blob.core.windows.net.evil.test/file","https://alice@production.blob.core.windows.net/file")){
            val f=Fake(listOf(Reply(302,target)))
            assertFails{DirectDownload.read(url,credential,1000,{}, {_,_->},f){it.readBytes()}}
            assertEquals(1,f.requests.size)
        }
    }
    @Test fun opaqueTokenFormatAndHeaderSafety(){
        assertTrue(DirectDownload.validToken("opaque.workflow."+"a".repeat(512)))
        assertFalse(DirectDownload.validToken("bad\r\nAuthorization: other"))
        assertFalse(DirectDownload.validToken("a".repeat(8193)))
        assertFalse(DirectDownload.validToken("short"))
        assertFalse(DirectDownload.validToken("some token with spaces"))
    }
    @Test fun authAndExpired(){
        for(code in listOf(401,403,404)){
            val f=Fake(listOf(Reply(code)))
            assertFailsWith<DirectDownload.AuthorizationRequired>{DirectDownload.read(url,null,1000,{}, {_,_->},f){it.readBytes()}}
        }
        val f=Fake(listOf(Reply(410)))
        assertFailsWith<DirectDownload.DownloadFailed>{DirectDownload.read(url,null,1000,{}, {_,_->},f){it.readBytes()}}
    }
    @Test fun boundsAndTruncationAndCancellation(){
        for(reply in listOf(Reply(200,data=ByteArray(2),size=3),Reply(200,data=ByteArray(200),size=-1),Reply(200,data=ByteArray(1),size=200))){
            assertFails{DirectDownload.read(url,null,100,{}, {_,_->},Fake(listOf(reply))){it.readBytes()}}
        }
        var active=0
        assertFails{DirectDownload.read(url,null,100,{if(++active>1)error("cancelled")},{_,_->},Fake(listOf(Reply(200,data=ByteArray(20))))){it.readBytes()}}
    }
    @Test fun actualAuthorizedArtifactToVerifiedComponent(){
        val token=System.getenv("VOICELAB_DOWNLOAD_TEST_TOKEN")?:return
        val dir=File(requireNotNull(System.getenv("VOICELAB_COMPONENT_META")))
        val manifest=File(dir,"components.sha256").inputStream().use{ComponentManifest.read(it)}
        val root=kotlin.io.path.createTempDirectory("real-direct-component").toFile()
        try{
            val link="https://github.com/teruyihenri-lab/voicelab/actions/runs/49387569748/artifacts/16805723795"
            val installed=DirectDownload.read(link,token,manifest.size("coldmix")+16*1024*1024,{}, {_,_->}){
                ModelComponents.install(it,root,manifest,"coldmix")
            }
            assertTrue(installed.isDirectory)
            assertTrue(ModelComponents.ready(root,manifest,"coldmix"))
            println("REAL AUTHORIZED DIRECT DOWNLOAD + SHA256 VERIFIED COMPONENT PASS")
        }finally{root.deleteRecursively()}
    }
}
