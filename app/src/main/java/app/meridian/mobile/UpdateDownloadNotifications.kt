package app.meridian.mobile

import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

internal const val UPDATE_READY_NOTIFICATION=7601
private const val UPDATE_PROGRESS_NOTIFICATION=7701
class UpdateDownloadService:Service(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var task:Job?=null
 private var activeId=0L
 private fun notification(state:UpdateDownloadState):Notification{
  val launch=Intent(this,MainActivity::class.java).putExtra("meridianDestination","updates").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  val tap=PendingIntent.getActivity(this,7601,launch,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val ready=state.phase==UpdateDownloadPhase.Ready
  val failed=state.phase==UpdateDownloadPhase.Failed
  val builder=NotificationCompat.Builder(this,"app-updates").setSmallIcon(R.drawable.ic_update_notification).setContentIntent(tap).setOnlyAlertOnce(true)
   .setContentTitle(if(ready)"Meridian 更新已就绪" else if(failed)"Meridian 下载已中断" else "Meridian 正在下载更新")
   .setContentText(if(ready)"安装包已校验，点此返回 App 安装" else if(failed)state.message else if(state.phase==UpdateDownloadPhase.Verifying)"正在核对安装包摘要与签名" else "${if(state.total>0)state.done*100/state.total else 0}% · ${state.tag}")
   .setOngoing(!ready&&!failed).setAutoCancel(ready||failed)
  if(!ready&&!failed)builder.setProgress(100,if(state.total>0)(state.done*100/state.total).toInt()else 0,state.phase==UpdateDownloadPhase.Verifying)
  return builder.build()
 }
 override fun onBind(intent:Intent?)=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  val id=intent?.getLongExtra("id",0)?:0
  if(id==0L){stopSelf(startId);return START_NOT_STICKY}
  val manager=getSystemService(NotificationManager::class.java)
  manager.createNotificationChannel(NotificationChannel("app-updates","应用更新",NotificationManager.IMPORTANCE_LOW))
  startForeground(UPDATE_PROGRESS_NOTIFICATION,notification(ownedUpdateState))
  if(id==activeId&&task?.isActive==true)return START_NOT_STICKY
  task?.cancel();activeId=id
  task=scope.launch{
   var last=0L
   try{
    AppUpdateDownloader(this@UpdateDownloadService).transfer(id){state->
     val now=System.currentTimeMillis()
     if(activeId==id&&(now-last>700||state.phase==UpdateDownloadPhase.Verifying)){manager.notify(UPDATE_PROGRESS_NOTIFICATION,notification(state));last=now}
    }
   }finally{
    if(activeId==id){
     stopForeground(STOP_FOREGROUND_REMOVE)
     if(ownedUpdateState.phase in listOf(UpdateDownloadPhase.Ready,UpdateDownloadPhase.Failed))runCatching{manager.notify(UPDATE_READY_NOTIFICATION,notification(ownedUpdateState))}
     stopSelf(startId)
    }
   }
  }
  return START_NOT_STICKY
 }
 override fun onTimeout(startId:Int,fgsType:Int){task?.cancel();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(startId)}
 override fun onDestroy(){scope.cancel();super.onDestroy()}
}
internal suspend fun updateDownloadBadge(context:Context):String=withContext(Dispatchers.IO){
 val prefs=context.getSharedPreferences("meridian-app-download",Context.MODE_PRIVATE)
 val t=runCatching{org.json.JSONObject(prefs.getString("active",null)?:"{}")}.getOrNull()?:return@withContext ""
 val version=appVersion(t.optString("tag"))?:return@withContext ""
 if(version<=(appVersion(BuildConfig.VERSION_NAME)?:return@withContext ""))return@withContext ""
 when{
  t.optString("failure").isNotBlank()->" · 下载失败"
  ownedUpdateId==t.optLong("id",-1)->" · 下载中"
  prefs.getBoolean("owned",false)&&prefs.getLong("complete",0)==t.optLong("id",-1)->" · 已下载"
  else->" · 下载中断"
 }
}
