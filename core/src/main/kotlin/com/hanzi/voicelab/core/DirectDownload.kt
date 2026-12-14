package com.hanzi.voicelab.core

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/**
 * Explicit model download only. GitHub's authenticated artifact endpoint is used instead of
 * browser links. Credentials are sent only to that endpoint, never to its storage redirect.
 * All callers must still validate model identity, size and SHA-256 before installation.
 */
object DirectDownload {
    private const val REPO = "/teruyihenri-lab/voicelab"
    private val browserArtifact = Regex(REPO + "/actions/runs/[0-9]+/artifacts/([0-9]+)")
    private val apiArtifact = Regex("/repos" + REPO + "/actions/artifacts/([0-9]+)/zip")
    private val release = Regex(REPO + "/releases/download/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+")
    class AuthorizationRequired : IOException("GitHub requires Actions: read access for this download.")
    class DownloadFailed(message:String) : IOException(message)

    // GitHub credentials are opaque; do not assume prefixes or fixed lengths.
    // Reject whitespace/control characters and bound the HTTP header size.
    fun validToken(token:String) = token.length in 16..8192 && token.all{it in '!'..'~'}
    fun endpoint(raw:String):URI {
        require(raw.length<=2048){"Download link is too long"}
        val u=URI(raw)
        require(u.scheme=="https"&&u.rawUserInfo==null&&u.port==-1&&u.rawQuery==null&&u.rawFragment==null){"Untrusted download link"}
        val path=u.rawPath?:error("Missing download path")
        if(u.host=="github.com") {
            val match=browserArtifact.matchEntire(path)
            if(match!=null)return URI("https://api.github.com/repos"+REPO+"/actions/artifacts/"+match.groupValues[1]+"/zip")
            if(release.matches(path))return u
        }
        if(u.host=="api.github.com"&&apiArtifact.matches(path))return u
        error("Unsupported download source")
    }
    private fun isArtifact(u:URI)=u.host=="api.github.com"&&apiArtifact.matches(u.rawPath?:"")
    private fun redirectTarget(from:URI,raw:String):URI{
        require(raw.length<=16384){"Oversized download redirect"}
        val u=from.resolve(raw)
        val host=u.host?:""
        require(u.scheme=="https"&&u.rawUserInfo==null&&u.port==-1&&u.rawFragment==null&&
            (host=="github.com"||host=="api.github.com"||host.endsWith(".githubusercontent.com")||
            host.endsWith(".actions.githubusercontent.com")||host.endsWith(".blob.core.windows.net"))){"Untrusted download redirect"}
        return u
    }
    interface Response:Closeable {
        val status:Int
        val location:String?
        val length:Long
        fun body():InputStream
    }
    fun interface Transport { fun open(uri:URI,bearer:String?):Response }
    object HttpsTransport:Transport {
        override fun open(uri:URI,bearer:String?):Response{
            val conn=uri.toURL().openConnection() as HttpsURLConnection
            conn.instanceFollowRedirects=false
            conn.connectTimeout=20000;conn.readTimeout=25000
            conn.requestMethod="GET"
            conn.useCaches=false
            conn.setRequestProperty("Accept-Encoding","identity")
            conn.setRequestProperty("User-Agent","Hanzi-VoiceLab/1.7")
            if(uri.host=="api.github.com"){
                conn.setRequestProperty("Accept","application/vnd.github+json")
                conn.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
            }
            if(bearer!=null){
                check(isArtifact(uri))
                conn.setRequestProperty("Authorization","Bearer "+bearer)
            }
            return try{
                val code=conn.responseCode
                object:Response{
                    override val status=code
                    override val location=conn.getHeaderField("Location")
                    override val length=conn.getHeaderFieldLong("Content-Length",-1)
                    override fun body()=conn.inputStream
                    override fun close(){conn.disconnect()}
                }
            }catch(t:Throwable){conn.disconnect();throw t}
        }
    }

    /** Streaming transfer: no second complete copy is needed before the verified ZIP importer. */
    fun <T> read(link:String,token:String?,maxBytes:Long,active:()->Unit,
                 progress:(Long,Long)->Unit,transport:Transport=HttpsTransport,consume:(InputStream)->T):T {
        require(maxBytes in 1..(1100L*1024*1024)){"Invalid download limit"}
        require(token==null||validToken(token)){"Invalid GitHub access token format"}
        val start=endpoint(link)
        var current=start
        for(hop in 0..5){
            active()
            val bearer=if(hop==0&&isArtifact(current))token else null
            val response=try{transport.open(current,bearer)}catch(e:IOException){throw DownloadFailed("Could not connect to download server. Retry when connected.")}
            response.use { r ->
                if(r.status in listOf(301,302,303,307,308)){
                    require(hop<5){"Too many redirects"}
                    current=redirectTarget(current,requireNotNull(r.location){"Missing download redirect"})
                }else{
                    if(hop==0&&isArtifact(start)&&r.status in listOf(401,403,404))throw AuthorizationRequired()
                    if(r.status==410)throw DownloadFailed("Download expired. Refresh the catalogue.")
                    if(r.status!=200)throw DownloadFailed("Download unavailable (HTTP "+r.status+").")
                    require(r.length==-1L||r.length in 1..maxBytes){"Download exceeds expected size"}
                    val guarded=LimitedStream(r.body(),maxBytes,r.length,active,progress)
                    guarded.use{ stream ->
                        val result=consume(stream)
                        require(stream.finished){"Download was not consumed completely"}
                        return result
                    }
                }
            }
        }
        throw DownloadFailed("Download redirect limit exceeded.")
    }
    private class LimitedStream(
        private val source:InputStream,private val maximum:Long,private val expected:Long,
        private val active:()->Unit,private val progress:(Long,Long)->Unit
    ):InputStream(){
        private var count=0L
        private var last=0L
        var finished=false;private set
        private fun record(n:Int):Int{
            if(n<0){
                require(count>0&&(expected<0||count==expected)){"Incomplete download"}
                if(!finished){finished=true;progress(count,if(expected>0)expected else count)}
            }else if(n>0){
                count+=n
                require(count<=maximum&&(expected<0||count<=expected)){"Download size limit exceeded"}
                if(count-last>=512*1024||count==expected){last=count;progress(count,expected)}
            }
            return n
        }
        private fun guardedRead(block:()->Int):Int{
            active()
            return try{record(block())}catch(e:IOException){throw DownloadFailed("Download interrupted. No incomplete model was activated.")}
        }
        override fun read():Int{
            active()
            val v=try{source.read()}catch(e:IOException){throw DownloadFailed("Download interrupted.")}
            record(if(v<0)-1 else 1);return v
        }
        override fun read(b:ByteArray,off:Int,len:Int)=guardedRead{source.read(b,off,len)}
        override fun close(){source.close()}
    }
}
