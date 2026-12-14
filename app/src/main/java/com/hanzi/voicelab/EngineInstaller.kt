package com.hanzi.voicelab

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/** The only installable executable is the predeclared, same-signer Android APK. */
object EngineInstaller {
    private const val APK="Hanzi-VoiceLab-1.7-Engine-arm64.apk"
    private data class Expected(val bytes:Long,val sha:String)
    private fun expected(ctx:Context):Expected{
        val f=ctx.assets.open("engine-package.sha256").bufferedReader().use{it.readText().trim().split('\t')}
        require(f.size==2&&Regex("[0-9a-f]{64}").matches(f[0]))
        val size=f[1].toLong();require(size in 1..128L*1024*1024)
        return Expected(size,f[0])
    }
    fun expectedBytes(ctx:Context)=expected(ctx).bytes
    private fun root(ctx:Context)=File(ctx.cacheDir,"engine-install")
    fun readyFile(ctx:Context)=File(root(ctx),"engine.apk")
    fun uri(ctx:Context)=Uri.parse("content://"+ctx.packageName+".engine-install/engine.apk")
    fun prepare(ctx:Context,input:InputStream,active:()->Unit):File{
        val spec=expected(ctx);val root=root(ctx).apply{mkdirs()}
        require(root.usableSpace>spec.bytes*2+32L*1024*1024){"Nuk ka hapësirë për motorin."}
        val archive=File(root,".engine.zip");val tmp=File(root,".engine.apk")
        val dest=readyFile(ctx);archive.delete();tmp.delete();dest.delete()
        try{
            input.use{src->archive.outputStream().use{out->
                val b=ByteArray(131072);var size=0L
                while(true){active();val n=src.read(b);if(n<0)break;size+=n;require(size<=spec.bytes+2L*1024*1024){"Arkivi i motorit është tepër i madh."};out.write(b,0,n)}
            }}
            ZipFile(archive).use{zip->
                require(zip.size()==1){"Arkiv i papritur i motorit."}
                val entry=requireNotNull(zip.getEntry(APK));require(!entry.isDirectory&&entry.size==spec.bytes)
                val md=MessageDigest.getInstance("SHA-256")
                var written=0L
                zip.getInputStream(entry).use{src->tmp.outputStream().use{out->
                    val b=ByteArray(131072)
                    while(true){active();val n=src.read(b);if(n<0)break;written+=n;require(written<=spec.bytes);md.update(b,0,n);out.write(b,0,n)}
                }}
                val hash=md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
                require(written==spec.bytes&&hash==spec.sha){"SHA-256 i motorit nuk përputhet."}
            }
            val pm=ctx.packageManager
            val current=pm.getPackageInfo(ctx.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
            val candidate=requireNotNull(pm.getPackageArchiveInfo(tmp.path,PackageManager.GET_SIGNING_CERTIFICATES)){"APK e pavlefshme."}
            require(candidate.packageName==current.packageName&&candidate.longVersionCode>current.longVersionCode){"Paketa ose versioni i motorit nuk përputhet."}
            val a=requireNotNull(current.signingInfo).apkContentsSigners.map{it.toCharsString()}.toSet()
            val b=requireNotNull(candidate.signingInfo).apkContentsSigners.map{it.toCharsString()}.toSet()
            require(a.isNotEmpty()&&a==b){"Nënshkrimi i motorit nuk përputhet."}
            active();check(tmp.renameTo(dest)){"Nuk u ruajt motori."};return dest
        }finally{archive.delete();tmp.delete()}
    }
}
class EngineInstallProvider:ContentProvider(){
    override fun onCreate()=true
    private fun file(uri:Uri):File{
        val ctx=requireNotNull(context)
        require(uri==EngineInstaller.uri(ctx)){"Unknown engine URI"}
        return EngineInstaller.readyFile(ctx).also{require(it.isFile)}
    }
    override fun getType(uri:Uri):String{file(uri);return "application/vnd.android.package-archive"}
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor{
        val f=file(uri);val columns=projection?.toList()?.toTypedArray()?:arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns).apply{addRow(columns.map{when(it){OpenableColumns.DISPLAY_NAME->"Hanzi-VoiceLab-Engine.apk";OpenableColumns.SIZE->f.length();else->null}})}
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor{
        require(mode=="r");return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
}
