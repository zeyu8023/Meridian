package app.meridian.mobile

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable internal fun AppUpdatesPage(onBack:()->Unit){
 val context=LocalContext.current
 var releases by remember{mutableStateOf(emptyList<AppRelease>())}
 var checkedAt by remember{mutableLongStateOf(0)}
 var busy by remember{mutableStateOf(false)}
 var loaded by remember{mutableStateOf(false)}
 var cachedResult by remember{mutableStateOf(false)}
 var issue by remember{mutableStateOf("")}
 var request by remember{mutableIntStateOf(0)}
 var expanded by remember{mutableStateOf("")}
 val latest=releases.firstOrNull()
 val current=remember{appVersion(BuildConfig.VERSION_NAME)}
 val newer=latest!=null&&current!=null&&latest.version>current
 val download=latest?.let{appReleaseAsset(it,Build.SUPPORTED_ABIS.toList())}
 fun open(url:String){try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}catch(_:Exception){issue="没有可用浏览器，请安装浏览器后重试"}}
 LaunchedEffect(request){
  busy=true;issue=""
  try{
   if(!loaded){
    val cache=withContext(Dispatchers.IO){DeviceData.read(APP_RELEASE_CACHE)}
    releases=cache.optJSONArray("releases")?.let(::parseAppReleases).orEmpty()
    checkedAt=cache.optLong("checkedAt")
    cachedResult=releases.isNotEmpty()
    loaded=true
   }
   val age=System.currentTimeMillis()-checkedAt
   if(request==0&&releases.isNotEmpty()&&age in 0..600_000)return@LaunchedEffect
   val raw=fetchAppReleases()
   releases=withContext(Dispatchers.Default){parseAppReleases(raw)}
   checkedAt=System.currentTimeMillis()
   cachedResult=false
   withContext(Dispatchers.IO){DeviceData.write(APP_RELEASE_CACHE,JSONObject().put("releases",raw).put("checkedAt",checkedAt))}
  }catch(e:CancellationException){throw e}
  catch(e:Exception){issue=e.message?:"更新检查失败，请稍后重试"}
  finally{busy=false}
 }
 FullscreenDataPage("版本与更新",onBack,refreshing=busy,onRefresh={if(!busy)request++},lastSynced=checkedAt,lazyContent={
  item{
   Panel{
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
     Icon(Icons.Outlined.SystemUpdate,null,Modifier.size(30.dp),tint=accent)
     Column(Modifier.weight(1f)){
      Text("Meridian",style=UiType.label,fontWeight=FontWeight.SemiBold,color=ink)
      Text("当前版本 "+BuildConfig.VERSION_NAME,style=UiType.metadata,color=muted)
     }
    }
    Text(when{busy->"正在检查更新…";issue.isNotBlank()->"暂时无法确认最新版本";latest==null->"暂无可用发布版本";current==null->"请在 GitHub 查看可用版本";newer->"发现新版本 · "+latest.tag;latest.version<current->"当前版本高于已发布版本";else->if(cachedResult)"上次检查时已是最新版本"else"当前已是最新版本"},style=UiType.label,color=ink)
    if(latest!=null)Text("已发布 "+latest.tag+(if(latest.preview)" · 预览版"else" · 正式版"),style=UiType.metadata,color=muted)
    if(cachedResult&&!busy)Text("当前显示已缓存的发布信息，可点击检查更新联网确认。",style=UiType.metadata,color=muted)
    if(issue.isNotBlank())Text(issue+(if(releases.isNotEmpty())"。下方保留上次读取的日志。"else""),style=UiType.metadata,color=MaterialTheme.colorScheme.error)
    if(busy)FlowLoading(label="正在连接 GitHub…")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     CinemaOutlineButton({request++},Modifier.weight(1f),enabled=!busy){Text("检查更新")}
     CinemaButton({
      open(download?.url?:latest?.page?:APP_RELEASES_URL)
     },Modifier.weight(1f),enabled=!busy&&latest!=null&&issue.isBlank()){
      Icon(Icons.Outlined.Download,null,Modifier.size(18.dp));Text(if(download==null)"发布页面"else if(newer)"下载更新"else"下载版本")
     }
    }
    if(download!=null)Text("适配安装包 · "+(if(download.name.contains("armeabi",true))"ARM32"else if(download.name.contains("universal",true))"通用版"else"ARM64")+" · "+numberText(download.bytes/1048576.0,1)+" MiB",style=UiType.metadata,color=muted)
    else if(latest!=null)Text("当前架构暂无匹配安装包，将打开发布页面。",style=UiType.metadata,color=muted)
    Text("通过 GitHub Releases 获取公开版本信息，不发送账号或车辆数据。下载由浏览器处理，安装需你确认。",style=UiType.metadata,color=muted)
   }
  }
  item{SectionTitle("更新日志",Icons.Outlined.History)}
  if(releases.isEmpty())item{Panel{
   Text(if(busy)"正在读取更新日志…"else if(issue.isNotBlank())"日志暂不可用，可重试或前往 GitHub。"else"项目暂未发布更新日志。",style=UiType.label,color=muted)
  }}
  items(releases,key={it.tag}){release->
   Panel{
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{expanded=if(expanded==release.tag)""else release.tag},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
      Text(release.title,style=UiType.label,color=ink,fontWeight=FontWeight.Medium)
      Text(release.publishedAt.take(10)+(if(release.preview)" · 预览版"else" · 正式版"),style=UiType.metadata,color=muted)
     }
     Icon(if(expanded==release.tag)Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,"展开或收起日志",Modifier.size(22.dp),tint=muted)
    }
    if(expanded==release.tag){
     HorizontalDivider(color=glassEdge)
     if(release.notes.isBlank())Text("该版本未附更新说明。",style=UiType.label,color=muted)else MarkdownMessage(release.notes)
     CinemaTextButton({open(release.page)}){Text("在 GitHub 查看此版本")}
    }
   }
  }
  item{CinemaTextButton({open(APP_RELEASES_URL)}){Text("查看全部历史版本")}}
 }){}
}
