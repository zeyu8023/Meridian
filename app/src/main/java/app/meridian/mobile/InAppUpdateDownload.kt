package app.meridian.mobile

import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@Composable internal fun InAppUpdateDownload(release:AppRelease?,asset:AppReleaseAsset?,newer:Boolean,checking:Boolean,onCheck:()->Unit,onReleasePage:()->Unit){
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val downloader=remember(context.applicationContext){AppUpdateDownloader(context.applicationContext)}
 val scope=rememberCoroutineScope()
 var state by remember{mutableStateOf(UpdateDownloadState())}
 var operation by remember{mutableStateOf(false)}
 var issue by remember{mutableStateOf("")}
 var autoInstall by rememberSaveable{mutableStateOf(false)}
 val latestOperation by rememberUpdatedState(operation)
 val active=state.phase in listOf(UpdateDownloadPhase.Downloading,UpdateDownloadPhase.Waiting,UpdateDownloadPhase.Verifying)
 val ready=state.phase==UpdateDownloadPhase.Ready
 fun installValidated(){
  operation=true;issue=""
  scope.launch{
   try{
    lifecycle.currentStateFlow.first{it.isAtLeast(Lifecycle.State.RESUMED)}
    val file=downloader.installationFile()
    val uri=FileProvider.getUriForFile(context,context.packageName+".files",file)
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
   }catch(e:CancellationException){throw e}
   catch(e:Exception){issue=e.message?:"无法打开系统安装界面，请重试"}
   finally{operation=false}
  }
 }
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){
  operation=false
  if(context.packageManager.canRequestPackageInstalls())installValidated()
  else issue="尚未允许 Meridian 安装应用，点击安装后可再次授权。"
 }
 fun install(){
  if(operation)return
  issue=""
  if(context.packageManager.canRequestPackageInstalls())installValidated()
  else try{
   operation=true
   permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)))
  }catch(_:Exception){operation=false;issue="无法打开安装权限设置，请在系统设置中允许 Meridian 安装应用。"}
 }
 fun beginDownload(){
  if(release==null||asset==null){return}
    operation=true;issue="";autoInstall=true
    scope.launch{
     try{downloader.start(release,asset);state=UpdateDownloadState(UpdateDownloadPhase.Downloading,release.tag,total=asset.bytes)}
     catch(e:CancellationException){throw e}
     catch(e:Exception){autoInstall=false;issue=e.message?:"下载无法开始，请重试"}
     finally{operation=false}
    }
 }
 val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
  operation=false;beginDownload()
 }
 LaunchedEffect(downloader,lifecycle){
  lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
   while(isActive){
    if(!latestOperation){
     try{state=downloader.poll{state=it}}catch(e:CancellationException){throw e}catch(_:Exception){issue="下载状态读取失败，请重试"}
    }
    delay(if(state.phase in listOf(UpdateDownloadPhase.Downloading,UpdateDownloadPhase.Waiting))700L else 2000L)
   }
  }
 }
 LaunchedEffect(state.phase,autoInstall,operation){
  if(ready&&autoInstall&&!operation){autoInstall=false;install()}
 }
 if(active||ready){
  Text((if(ready)"安装包已下载并校验"else if(state.phase==UpdateDownloadPhase.Verifying)"正在校验安装包"else"正在下载更新")+" · "+state.tag,style=UiType.label,color=ink)
  if(state.total>0&&state.phase!=UpdateDownloadPhase.Verifying){
   val fraction=(state.done.toDouble()/state.total).coerceIn(0.0,1.0)
   FlowProgress({fraction.toFloat()})
   Text(numberText(state.done/1048576.0,1)+" / "+numberText(state.total/1048576.0,1)+" MiB · "+(fraction*100).toInt()+"%",style=UiType.metadata,color=muted)
  }else if(state.phase==UpdateDownloadPhase.Verifying)FlowLoading(label="核对摘要、包名、版本与签名…")
  if(state.message.isNotBlank())Text(state.message,style=UiType.metadata,color=muted)
  if(!ready)Text("离开页面后下载仍会继续，回来即可查看进度或安装。",style=UiType.metadata,color=muted)
 }
 if(state.phase==UpdateDownloadPhase.Failed)Text(state.message,style=UiType.metadata,color=MaterialTheme.colorScheme.error)
 if(issue.isNotBlank())Text(issue,style=UiType.metadata,color=MaterialTheme.colorScheme.error)
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
  CinemaOutlineButton(onCheck,Modifier.weight(1f),enabled=!checking&&!operation&&!active){Text("检查更新")}
  val enabled=!operation&&!active&&(ready||(!checking&&release!=null&&newer))
  CinemaButton({
   if(ready)install()
   else if(asset==null)onReleasePage()
   else if(release!=null){
    if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){operation=true;notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)}else beginDownload()

   }
  },Modifier.weight(1f),enabled=enabled){
   Icon(if(ready)Icons.Outlined.InstallMobile else Icons.Outlined.Download,null,Modifier.size(18.dp))
   Text(when{operation->"正在处理";ready->"安装更新";active->"下载处理中";release==null->"暂无更新信息";!newer->"无需更新";asset==null->"发布页面";state.phase==UpdateDownloadPhase.Failed->"重新下载";else->"下载更新"})
  }
 }
 if(state.phase!=UpdateDownloadPhase.Idle)CinemaTextButton({
  autoInstall=false;operation=true
  scope.launch{try{downloader.cancel();state=UpdateDownloadState();issue=""}catch(_:Exception){issue="取消下载失败，请重试"}finally{operation=false}}
 },enabled=!operation){Text(if(ready)"移除安装包"else if(state.phase==UpdateDownloadPhase.Failed)"清除失败任务"else"取消下载")}
}
