package app.meridian.mobile

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

class AppUpdateValidationTest{
 @Test fun releaseDigestIsParsedAndMalformedDigestsStayUnavailable(){
  val digest="ab".repeat(32)
  assertEquals(digest,updateSha256("sha256:"+digest.uppercase()))
  assertNull(updateSha256("sha256:123"));assertNull(updateSha256(""))
  val raw=JSONObject().put("tag_name","v0.75.0-preview").put("assets",JSONArray().put(JSONObject().put("name","Meridian-v0.75-preview.apk").put("size",100).put("digest","sha256:$digest").put("browser_download_url",APP_REPOSITORY+"/releases/download/v0.75.0-preview/a.apk")))
  assertEquals(digest,parseAppReleases(JSONArray().put(raw)).single().assets.single().sha256)
 }
 @Test fun exactSizeIsRequiredAndUnboundedPackagesAreRejected(){
  assertTrue(updateBytesValid(100,100));assertFalse(updateBytesValid(99,100));assertFalse(updateBytesValid(101,100))
  assertFalse(updateBytesValid(0,0));assertFalse(updateBytesValid(MAX_UPDATE_BYTES+1,MAX_UPDATE_BYTES+1))
 }
 @Test fun certificateChecksRejectForeignAndPartiallyMatchingMultiSigners(){
  assertFalse(updateCertificatesMatch(setOf("installed"),setOf("foreign"),emptySet()))
  assertTrue(updateCertificatesMatch(setOf("same"),setOf("same"),emptySet()))
  assertFalse(updateCertificatesMatch(setOf("a","b"),setOf("a"),setOf("b")))
  assertTrue(updateCertificatesMatch(setOf("a","b"),setOf("b","a"),emptySet()))
  assertFalse(updateCertificatesMatch(emptySet(),emptySet(),emptySet()))
 }
 @Test fun signedCertificateRotationRetainsInstalledSigner(){
  assertTrue(updateCertificatesMatch(setOf("old"),setOf("new"),setOf("old","new")))
  assertFalse(updateCertificatesMatch(setOf("old"),setOf("new"),setOf("unrelated")))
 }
 @Test fun downloadedBytesAreActuallyHashed()=runBlocking{
  val file=File.createTempFile("meridian-update-test-",".apk")
  try{file.writeText("abc");assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",updateFileSha256(file))}finally{file.delete()}
 }
}
