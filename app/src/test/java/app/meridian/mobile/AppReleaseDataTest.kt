package app.meridian.mobile

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppReleaseDataTest{
 private fun release(tag:String,draft:Boolean=false)=JSONObject().put("tag_name",tag).put("name",tag).put("draft",draft).put("prerelease",true).put("assets",JSONArray())
 @Test fun versionComparisonIsNumericAndUnderstandsPreviewTags(){
  assertTrue(appVersion("v0.73.0-preview")!!>appVersion("0.9.0-preview")!!)
  assertTrue(appVersion("1.0.0")!!>appVersion("1.0.0-preview")!!)
  assertTrue(appVersion("1.0.0-preview.10")!!>appVersion("1.0.0-preview.2")!!)
  assertEquals(0,appVersion("v1.0.0+build.4")!!.compareTo(appVersion("1.0.0")!!))
  assertNull(appVersion("latest"));assertNull(appVersion("v1.0.0-preview..1"));assertNull(appVersion("999999999999999999999999.0.0"))
 }
 @Test fun draftsAndUnknownTagsNeverBecomeUpdates(){
  val values=JSONArray().put(release("v0.99.0",true)).put(release("latest")).put(release("v0.9.0")).put(release("v0.73.0-preview"))
  assertEquals(listOf("v0.73.0-preview","v0.9.0"),parseAppReleases(values).map{it.tag})
 }
 @Test fun assetMatchesDeviceAbiAndUsesOnlyRepositoryDownloads(){
  val base=APP_REPOSITORY+"/releases/download/v0.73.0-preview/"
  val assets=listOf(AppReleaseAsset("Meridian-v0.73-preview.apk",base+"a.apk",1),AppReleaseAsset("Meridian-v0.73-armeabi-v7a-preview.apk",base+"b.apk",2))
  val r=AppRelease("v0.73.0-preview","title","","",true,assets)
  assertEquals(assets[0],appReleaseAsset(r,listOf("arm64-v8a","armeabi-v7a")))
  assertEquals(assets[1],appReleaseAsset(r,listOf("armeabi-v7a")))
  assertNull(appReleaseAsset(r,listOf("x86_64")))
  assertTrue(trustedAppDownload(base+"a.apk"))
  assertFalse(trustedAppDownload("https://evil.example/a.apk"))
  assertFalse(trustedAppDownload(base.replace("Meridian/","Other/")+"a.apk"))
  assertFalse(trustedAppDownload("http://github.com/zeyu8023/Meridian/releases/download/v1/a.apk"))
 }
 @Test fun maliciousAssetsAreIgnoredButReleaseNotesRemainReadable(){
  val raw=release("v0.73.0-preview").put("body","# 更新\n- 检查更新")
   .put("assets",JSONArray().put(JSONObject().put("name","test.apk").put("browser_download_url","https://evil.example/test.apk")))
  val r=parseAppReleases(JSONArray().put(raw)).single()
  assertTrue(r.assets.isEmpty());assertTrue(r.notes.contains("检查更新"))
 }
}
