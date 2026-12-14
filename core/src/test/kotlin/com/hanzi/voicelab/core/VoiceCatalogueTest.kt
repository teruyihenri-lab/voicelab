package com.hanzi.voicelab.core

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.io.ByteArrayOutputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

class VoiceCatalogueTest {
    private val hash="a".repeat(64)
    private val row="sample-voice\tCartoons\tSample\t1024\t$hash\thttps://github.com/o/r/actions/runs/1/artifacts/2\t2026-12-21T00:00:00Z"
    private fun read(s:String)=VoiceCatalogue.read((VoiceCatalogue.HEADER+"\n"+s+"\n").byteInputStream())
    @Test fun roundTripAndRefresh(){
        val e=read(row).single()
        assertTrue(e.isAvailable(Instant.parse("2026-12-20T00:00:00Z")))
        assertFalse(e.isAvailable(Instant.parse("2026-12-21T00:00:00Z")))
        assertEquals(listOf(e),VoiceCatalogue.read(VoiceCatalogue.encode(listOf(e)).inputStream()))
        val fresh=e.copy(url="https://github.com/o/r/actions/runs/1/artifacts/3")
        assertEquals(listOf(fresh),VoiceCatalogue.merge(listOf(e),listOf(fresh)))
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use{it.putNextEntry(ZipEntry("voice-catalog.tsv"));it.write(VoiceCatalogue.encode(listOf(e)));it.closeEntry()}
        assertEquals(listOf(e),VoiceCatalogue.read(out.toByteArray().inputStream()))
    }
    @Test fun rejectUnsafeOrDuplicate(){
        listOf(row+"\n"+row,row.replace("https://","http://"),row.replace("github.com","user@github.com"),row.replace("/2\t","/2?x=1\t"),row.replace("sample-voice","../escape"),row.replace(hash,"bad")).forEach{assertFails{read(it)}}
    }
}
