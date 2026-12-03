package app.meridian.mobile

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.json.JSONObject

internal const val UPDATE_READY_NOTIFICATION=7601
class UpdateDownloadReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  if(intent.action!=DownloadManager.ACTION_DOWNLOAD_COMPLETE)return
  val id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1)
  if(id<0)return
  val app=context.applicationContext
  val pending=goAsync()
  CoroutineScope(SupervisorJob()+Dispatchers.IO).launch{
   try{withTimeout(8000){
    val prefs=app.getSharedPreferences("meridian-app-download",Context.MODE_PRIVATE)
    val active=runCatching{JSONObject(prefs.getString("active",null)?:"{}")}.getOrNull()
    if(active?.optLong("id",-1)!=id||prefs.getLong("notifiedId",-1)==id)return@withTimeout
    if(Build.VERSION.SDK_INT>=33&&app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return@withTimeout
    val downloader=AppUpdateDownloader(app)
    val state=downloader.poll{}
    if(state.phase!=UpdateDownloadPhase.Ready)return@withTimeout
    val manager=app.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("app-updates","应用更新",NotificationManager.IMPORTANCE_DEFAULT))
    val launch=Intent(app,MainActivity::class.java).putExtra("meridianDestination","updates").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val tap=PendingIntent.getActivity(app,7601,launch,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    manager.notify(UPDATE_READY_NOTIFICATION,NotificationCompat.Builder(app,"app-updates").setSmallIcon(R.drawable.ic_update_notification).setContentTitle("Meridian 更新已就绪").setContentText(state.tag+" 已下载并校验，点此返回 App 安装").setContentIntent(tap).setAutoCancel(true).build())
    prefs.edit().putLong("notifiedId",id).apply()
   }}catch(_:Exception){}finally{pending.finish()}
  }
 }
}
internal suspend fun updateDownloadBadge(context:Context):String=withContext(Dispatchers.IO){
 val raw=context.getSharedPreferences("meridian-app-download",Context.MODE_PRIVATE).getString("active",null)?:return@withContext ""
 val ticket=runCatching{JSONObject(raw)}.getOrNull()?:return@withContext ""
 if((appVersion(ticket.safeText("tag"))?:return@withContext "")<=(appVersion(BuildConfig.VERSION_NAME)?:return@withContext ""))return@withContext ""
 if(ticket.safeText("failure").isNotBlank())return@withContext " · 下载失败"
 val manager=context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager?:return@withContext ""
 runCatching{manager.query(DownloadManager.Query().setFilterById(ticket.optLong("id",-1))).use{cursor->
  if(cursor==null||!cursor.moveToFirst())""else when(cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))){DownloadManager.STATUS_SUCCESSFUL->" · 已下载";DownloadManager.STATUS_FAILED->" · 下载失败";else->" · 下载中"}
 }}.getOrDefault("")
}
