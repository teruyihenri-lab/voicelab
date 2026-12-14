import com.hanzi.voicelab.core.*
import java.time.Instant

/** Synthetic metadata capacity fixture only; no model is represented as available in the real library. */
fun main(){
    val expiry=Instant.parse("2026-12-20T20:07:54Z")
    val rows=(1..3375).map { n ->
        VoiceListing("capacity-fixture-$n","Synthetic capacity fixture $n",VoicePacks.categories[(n-1)%VoicePacks.categories.size],115391369L,n.toString(16).padStart(64,'0'),"https://github.com/owner/repository/actions/runs/49379975806/artifacts/${16800000000L+n}",expiry)
    }
    val encoded=VoiceCatalogue.encode(rows)
    val decoded=VoiceCatalogue.read(encoded.inputStream())
    check(decoded.size==3375 && decoded.map{it.id}.toSet()==rows.map{it.id}.toSet())
    check(decoded.groupBy{it.category}.size==15)
    check(decoded.all{it.isAvailable(expiry.minusSeconds(1))} && decoded.none{it.isAvailable(expiry)})
    val newEntry=rows.first().copy(url="https://github.com/owner/repository/actions/runs/49379975807/artifacts/16805000001",expiresAt=expiry.plusSeconds(86400))
    val merged=VoiceCatalogue.merge(decoded,listOf(newEntry))
    check(merged.size==3375 && merged.single{it.id==newEntry.id}==newEntry)
    check(runCatching{VoiceCatalogue.encode(rows+rows.first())}.isFailure)
    val overflow=(3376..5001).map{n->rows.first().copy(id="capacity-fixture-$n",title="Synthetic capacity fixture $n")}
    check(runCatching{VoiceCatalogue.encode(rows+overflow)}.isFailure)
    println("PASS 3375 synthetic metadata rows; ${encoded.size} bytes; 15 categories; expiry, merge, duplicate and 5001-row rejection. No real voices claimed.")
}
