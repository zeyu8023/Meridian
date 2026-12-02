package app.meridian.mobile

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val MAX_UPDATE_BYTES=256L*1024*1024
internal fun updateSha256(value:String):String?=value.lowercase().removePrefix("sha256:").takeIf{it.matches(Regex("[0-9a-f]{64}"))}
internal fun updateBytesValid(actual:Long,expected:Long)=expected in 1..MAX_UPDATE_BYTES&&actual==expected
internal fun updateCertificatesMatch(installed:Set<String>,incoming:Set<String>,history:Set<String>):Boolean {
 if(installed.isEmpty()||incoming.isEmpty())return false
 return if(installed.size==1&&incoming.size==1)installed.single() in (incoming+history)else installed==incoming
}
internal suspend fun updateFileSha256(file:File):String {
 val hash=MessageDigest.getInstance("SHA-256")
 file.inputStream().buffered().use{input->
  val buffer=ByteArray(64*1024)
  while(true){currentCoroutineContext().ensureActive();val count=input.read(buffer);if(count<0)break;hash.update(buffer,0,count)}
 }
 return hash.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
}
