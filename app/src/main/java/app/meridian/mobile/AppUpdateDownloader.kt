package app.meridian.mobile

import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal enum class UpdateDownloadPhase { Idle,Downloading,Waiting,Verifying,Ready,Failed }
internal data class UpdateDownloadState(val phase:UpdateDownloadPhase=UpdateDownloadPhase.Idle,val tag:String="",val done:Long=0,val total:Long=0,val message:String="")
private data class UpdateDownloadTicket(val id:Long,val filename:String,val tag:String,val asset:AppReleaseAsset,val failure:String="")
private val updateDownloadMutex=Mutex()
@Volatile internal var ownedUpdateState=UpdateDownloadState()
@Volatile internal var ownedUpdateId:Long=0

internal class AppUpdateDownloader(context:Context){
 private val app=context.applicationContext
 private val prefs=app.getSharedPreferences("meridian-app-download",Context.MODE_PRIVATE)

 @Volatile private var verified:String?=null
 private fun ticket():UpdateDownloadTicket?{
  val raw=prefs.getString("active",null)?:return null
  return runCatching{
  val value=JSONObject(raw)
  val filename=value.getString("filename");require(filename.matches(Regex("update-[0-9a-f-]{36}\\.apk")))
  val tag=value.getString("tag");require(appVersion(tag)!=null)
  val asset=AppReleaseAsset(value.getString("name"),value.getString("url"),value.getLong("bytes"),updateSha256(value.optString("sha256")))
  require(trustedAppDownload(asset.url))
  UpdateDownloadTicket(value.getLong("id"),filename,tag,asset,value.optString("failure"))
 }.getOrNull()
 }
 private fun save(t:UpdateDownloadTicket){
  check(prefs.edit().putString("active",JSONObject().put("id",t.id).put("filename",t.filename).put("tag",t.tag).put("name",t.asset.name).put("url",t.asset.url).put("bytes",t.asset.bytes).put("sha256",t.asset.sha256).put("failure",t.failure).toString()).commit()){"下载记录保存失败，请重试"}
 }
 private fun file(t:UpdateDownloadTicket):File {
  val base=app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?:error("应用下载目录不可用，请检查设备存储")
  val directory=File(base,"updates");check(directory.exists()||directory.mkdirs()){"无法创建更新目录，请检查设备存储"}
  val target=File(directory,t.filename)
  check(target.canonicalFile.parentFile==directory.canonicalFile){"更新文件位置无效"}
  return target
 }
 private fun clear(t:UpdateDownloadTicket?){
  app.stopService(android.content.Intent(app,UpdateDownloadService::class.java))
  if(t!=null){if(!prefs.getBoolean("owned",false))runCatching{(app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(t.id)};runCatching{file(t).delete()}}
  ownedUpdateId=0;ownedUpdateState=UpdateDownloadState()
  prefs.edit().remove("active").remove("notifiedId").apply();app.getSystemService(android.app.NotificationManager::class.java).cancel(UPDATE_READY_NOTIFICATION);verified=null
 }
 suspend fun cancel()=updateDownloadMutex.withLock{withContext(Dispatchers.IO){clear(ticket())}}
 suspend fun start(release:AppRelease,asset:AppReleaseAsset)=updateDownloadMutex.withLock{withContext(Dispatchers.IO){
  require(trustedAppDownload(asset.url)){"安装包下载地址无效"}
  require(asset.bytes in 1..MAX_UPDATE_BYTES){"安装包大小无效，请重新检查更新"}
  require(asset.sha256!=null){"该版本缺少校验摘要，请重新检查更新"}
  require(release.version>(appVersion(BuildConfig.VERSION_NAME)?:error("当前版本无法比较"))){"该版本无需更新"}
  clear(ticket())
  val oldInstallDirectory=File(app.cacheDir,"app-updates")
  oldInstallDirectory.listFiles()?.filter{it.isFile&&it.name.startsWith("verified-update-")&&System.currentTimeMillis()-it.lastModified()>86_400_000}?.forEach{it.delete()}
  val filename="update-${UUID.randomUUID()}.apk"
  val pending=UpdateDownloadTicket(0,filename,release.tag,asset)
  file(pending)
  val id=System.currentTimeMillis()
  save(pending.copy(id=id))
  prefs.edit().putBoolean("owned",true).remove("complete").apply()
  ownedUpdateId=id;ownedUpdateState=UpdateDownloadState(UpdateDownloadPhase.Downloading,release.tag,total=asset.bytes)
  try{androidx.core.content.ContextCompat.startForegroundService(app,android.content.Intent(app,UpdateDownloadService::class.java).putExtra("id",id))}
  catch(e:Exception){save(pending.copy(id=id,failure="无法启动应用下载，请保持 App 在前台后重试"));ownedUpdateId=0;throw e}
 }}
 suspend fun transfer(id:Long,onProgress:(UpdateDownloadState)->Unit){
  val t=updateDownloadMutex.withLock{ticket()?.takeIf{it.id==id}}?:return
  val f=file(t)
  try{
   withTimeout(15*60*1000L){
    downloadUpdateFile(t.asset.url,f,t.asset.bytes){done->
     currentCoroutineContext().ensureActive()
     check(ownedUpdateId==id){"下载已取消"}
     ownedUpdateState=UpdateDownloadState(UpdateDownloadPhase.Downloading,t.tag,done,t.asset.bytes)
     onProgress(ownedUpdateState)
    }
    ownedUpdateState=UpdateDownloadState(UpdateDownloadPhase.Verifying,t.tag,f.length(),t.asset.bytes)
    onProgress(ownedUpdateState)
    verify(t,f)
    updateDownloadMutex.withLock{if(ticket()?.id==id){prefs.edit().putLong("complete",id).commit();ownedUpdateState=ownedUpdateState.copy(phase=UpdateDownloadPhase.Ready)}}
   }
  }catch(e:Exception){
   f.delete()
   updateDownloadMutex.withLock{if(ticket()?.id==id){
    val message=if(e is CancellationException)"下载已中断，请重新下载" else if(e is IllegalArgumentException||e is IllegalStateException)e.message?:"下载失败，请重试" else "网络连接中断或文件写入失败，请检查网络和存储后重试"
    save(t.copy(failure=message));ownedUpdateState=UpdateDownloadState(UpdateDownloadPhase.Failed,t.tag,message=message)
   }}
  }finally{if(ownedUpdateId==id)ownedUpdateId=0}
 }
 suspend fun poll(onVerifying:suspend(UpdateDownloadState)->Unit):UpdateDownloadState=updateDownloadMutex.withLock{withContext(Dispatchers.IO){
  val t=ticket()?:return@withContext UpdateDownloadState()
  if(appVersion(t.tag)!!<=(appVersion(BuildConfig.VERSION_NAME)?:return@withContext UpdateDownloadState())){clear(t);return@withContext UpdateDownloadState()}
  if(t.failure.isNotBlank())return@withContext UpdateDownloadState(UpdateDownloadPhase.Failed,t.tag,message=t.failure)
  if(ownedUpdateId==t.id)return@withContext ownedUpdateState
  if(!prefs.getBoolean("owned",false)||prefs.getLong("complete",0)!=t.id)return@withContext UpdateDownloadState(UpdateDownloadPhase.Failed,t.tag,message="下载已中断，请重新下载")
  try{
   val f=file(t);val key="${t.id}:${f.length()}:${f.lastModified()}"
   if(verified!=key){onVerifying(UpdateDownloadState(UpdateDownloadPhase.Verifying,t.tag));verify(t,f);verified=key}
   UpdateDownloadState(UpdateDownloadPhase.Ready,t.tag,f.length(),t.asset.bytes)
  }catch(e:CancellationException){throw e}catch(e:Exception){save(t.copy(failure=e.message?:"校验失败，请重新下载"));UpdateDownloadState(UpdateDownloadPhase.Failed,t.tag,message=e.message?:"校验失败，请重新下载")}
 }}
 suspend fun installationFile():File=updateDownloadMutex.withLock{withContext(Dispatchers.IO){
  val t=ticket()?:error("安装包已被移除，请重新下载")
  check(t.failure.isBlank()){"安装包校验未通过，请重新下载"}
  val original=file(t)
  check(original.isFile&&updateBytesValid(original.length(),t.asset.bytes)){"安装包不完整，请重新下载"}
  val directory=File(app.cacheDir,"app-updates");check(directory.exists()||directory.mkdirs()){"无法准备安装文件，请检查存储空间"}
  val staged=File.createTempFile("verified-update-",".apk",directory)
  try{
   original.inputStream().use{input->staged.outputStream().use{output->input.copyTo(output)}}
   verify(t,staged)
   check(ticket()?.id==t.id){"下载记录已变化，请重试"}
   staged
  }catch(e:Exception){staged.delete();throw e}
 }}
 @Suppress("DEPRECATION")
 private suspend fun verify(t:UpdateDownloadTicket,f:File){
  check(f.isFile&&updateBytesValid(f.length(),t.asset.bytes)){"安装包不完整，请重新下载"}
  check(t.asset.sha256!=null&&updateFileSha256(f)==t.asset.sha256){"安装包摘要校验失败，请重新下载"}
  val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
  val archive=app.packageManager.getPackageArchiveInfo(f.absolutePath,flags)?:error("安装包不可读取，请重新下载")
  val installed=app.packageManager.getPackageInfo(app.packageName,flags)
  check(archive.packageName==app.packageName){"安装包与当前应用不匹配"}
  check(appVersion(archive.versionName.orEmpty())==appVersion(t.tag)){"安装包版本与发布信息不匹配"}
  val code=if(Build.VERSION.SDK_INT>=28)archive.longVersionCode else archive.versionCode.toLong()
  check(code>BuildConfig.VERSION_CODE){"安装包版本不高于当前版本，无需安装"}
  fun fingerprints(signatures:Array<Signature>?)=signatures.orEmpty().map{signature->MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}}.toSet()
  val installedCurrent:Set<String>;val incoming:Set<String>;val history:Set<String>
  if(Build.VERSION.SDK_INT>=28){
   installedCurrent=fingerprints(installed.signingInfo?.apkContentsSigners)
   incoming=fingerprints(archive.signingInfo?.apkContentsSigners)
   history=fingerprints(archive.signingInfo?.signingCertificateHistory)
  }else{installedCurrent=fingerprints(installed.signatures);incoming=fingerprints(archive.signatures);history=incoming}
  check(updateCertificatesMatch(installedCurrent,incoming,history)){"安装包签名与当前应用不一致，已停止安装"}
 }
}
