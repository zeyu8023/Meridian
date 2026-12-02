package app.meridian.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.HttpURLConnection
import kotlinx.coroutines.*

internal const val APP_REPOSITORY="https://github.com/zeyu8023/Meridian"
internal const val APP_RELEASES_URL="$APP_REPOSITORY/releases"
internal const val APP_RELEASE_CACHE="app:github-releases:v1"
internal data class AppVersion(val parts:List<Long>,val pre:List<String>):Comparable<AppVersion>{
 override fun compareTo(other:AppVersion):Int{
  for(i in 0..2){val d=parts[i].compareTo(other.parts[i]);if(d!=0)return d}
  if(pre.isEmpty()||other.pre.isEmpty())return when{pre.isEmpty()&&other.pre.isEmpty()->0;pre.isEmpty()->1;else->-1}
  for(i in 0 until minOf(pre.size,other.pre.size)){
   val a=pre[i];val b=other.pre[i];val an=a.toLongOrNull();val bn=b.toLongOrNull()
   val d=when{an!=null&&bn!=null->an.compareTo(bn);an!=null->-1;bn!=null->1;else->a.compareTo(b)}
   if(d!=0)return d
  }
  return pre.size.compareTo(other.pre.size)
 }
}
internal fun appVersion(value:String):AppVersion?{
 val match=Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$").matchEntire(value.trim())?:return null
 val parts=(1..3).map{match.groupValues[it].toLongOrNull()?:return null}
 val pre=match.groupValues[4].takeIf{it.isNotBlank()}?.split('.').orEmpty()
 if(pre.any{it.isEmpty()})return null
 return AppVersion(parts,pre)
}
internal data class AppReleaseAsset(val name:String,val url:String,val bytes:Long,val sha256:String?=null)
internal data class AppRelease(val tag:String,val title:String,val notes:String,val publishedAt:String,val preview:Boolean,val assets:List<AppReleaseAsset>){
 val version get()=appVersion(tag)!!
 val page get()="$APP_RELEASES_URL/tag/$tag"
}
internal fun trustedAppDownload(url:String):Boolean=runCatching{
 val u=URI(url)
 u.scheme=="https"&&u.host.equals("github.com",true)&&u.port==-1&&u.userInfo==null&&u.query==null&&u.fragment==null&&u.rawPath.startsWith("/zeyu8023/Meridian/releases/download/")&&!u.rawPath.contains("..")&&u.path.split('/').none{it=="."||it==".."}
}.getOrDefault(false)
internal fun parseAppReleases(raw:JSONArray):List<AppRelease> = raw.objects().mapNotNull{release->
 val tag=release.safeText("tag_name")
 if(release.optBoolean("draft")||appVersion(tag)==null)return@mapNotNull null
 val assets=release.optJSONArray("assets")?.objects().orEmpty().mapNotNull{asset->
  val name=asset.safeText("name");val url=asset.safeText("browser_download_url")
  if(!name.endsWith(".apk",true)||!trustedAppDownload(url))null else AppReleaseAsset(name,url,asset.optLong("size").coerceAtLeast(0),updateSha256(asset.safeText("digest")))
 }
 AppRelease(tag,release.safeText("name").ifBlank{tag},release.safeText("body").take(40_000),release.safeText("published_at"),release.optBoolean("prerelease"),assets)
}.distinctBy{it.tag}.sortedWith(compareByDescending<AppRelease>{it.version}).take(30)
internal fun appReleaseAsset(release:AppRelease,abis:List<String>):AppReleaseAsset?{
 val names=release.assets
 if("arm64-v8a" in abis){
  names.firstOrNull{it.name.contains("arm64",true)}?.let{return it}
  names.firstOrNull{!it.name.contains("armeabi",true)&&!it.name.contains("x86",true)&&!it.name.contains("universal",true)}?.let{return it}
 }
 if("armeabi-v7a" in abis)names.firstOrNull{it.name.contains("armeabi-v7a",true)}?.let{return it}
 return names.firstOrNull{it.name.contains("universal",true)&&abis.any{abi->abi in listOf("arm64-v8a","armeabi-v7a")}}
}
internal suspend fun fetchAppReleases():JSONArray=withContext(Dispatchers.IO){
 val connection=URI("https://api.github.com/repos/zeyu8023/Meridian/releases?per_page=30").toURL().openConnection() as HttpURLConnection
 val cancellation=launch(Dispatchers.IO,start=CoroutineStart.UNDISPATCHED){try{awaitCancellation()}finally{connection.disconnect()}}
 try{
  connection.connectTimeout=12_000;connection.readTimeout=20_000;connection.instanceFollowRedirects=false
  connection.setRequestProperty("Accept","application/vnd.github+json")
  connection.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
  connection.setRequestProperty("User-Agent","Meridian/"+BuildConfig.VERSION_NAME)
  when(val status=connection.responseCode){
   200->Unit
   403,429->error("GitHub 暂时限制查询频率，请稍后重试")
   404->error("暂未找到项目发布信息，可前往 GitHub 查看")
   else->error("更新信息读取失败（$status），请稍后重试")
  }
  val bytes=connection.inputStream.use{input->
   val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
   while(output.size()<=2_000_000){
    currentCoroutineContext().ensureActive()
    val count=input.read(buffer,0,minOf(buffer.size,2_000_001-output.size()))
    if(count<0)break
    output.write(buffer,0,count)
   }
   output.toByteArray()
  }
  check(bytes.size<=2_000_000){"更新信息过大，请在浏览器中查看"}
  JSONArray(bytes.toString(Charsets.UTF_8))
 }catch(e:CancellationException){throw e}
 catch(e:Exception){if(e is IllegalStateException)throw e else throw IllegalStateException("无法连接 GitHub，请检查网络后重试")}
 finally{cancellation.cancel();connection.disconnect()}
}
