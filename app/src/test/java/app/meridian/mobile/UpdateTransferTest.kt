package app.meridian.mobile
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
class UpdateTransferTest{
 @Test fun onlyTrustedHttpsRedirects(){
  assertTrue(trustedUpdateRedirect("https://release-assets.githubusercontent.com/github-production-release-asset/123?a=b"))
  for(url in listOf("http://github.com/a","https://github.com.evil.test/a","https://user@github.com/a","https://github.com:444/a","file:///tmp/a"))assertFalse(url,trustedUpdateRedirect(url))
 }
 @Test fun exactBytesAndProgress()=runBlocking{
  val bytes=ByteArray(150000){(it%251).toByte()};val out=ByteArrayOutputStream();val progress=mutableListOf<Long>()
  copyUpdateBytes(ByteArrayInputStream(bytes),out,bytes.size.toLong()){progress.add(it)}
  assertArrayEquals(bytes,out.toByteArray());assertEquals(bytes.size.toLong(),progress.last());assertTrue(progress.zipWithNext().all{it.first<=it.second})
 }
 @Test fun truncatedAndOversizedRejected()=runBlocking{
  for(size in listOf(9,11)){
   var failed=false
   try{copyUpdateBytes(ByteArrayInputStream(ByteArray(size)),ByteArrayOutputStream(),10){}}catch(_:IllegalStateException){failed=true}
   assertTrue(failed)
  }
 }
 @Test fun cancellationStopsCopy()=runBlocking{
  var failed=false
  try{copyUpdateBytes(ByteArrayInputStream(ByteArray(150000)),ByteArrayOutputStream(),150000){if(it>0)throw kotlinx.coroutines.CancellationException()}}catch(_:kotlinx.coroutines.CancellationException){failed=true}
  assertTrue(failed)
 }
}
