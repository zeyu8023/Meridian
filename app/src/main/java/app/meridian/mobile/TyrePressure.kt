package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

private val tyreFields=listOf(
 "左前" to "driverTyrePressureValue", "右前" to "passengerTyrePressureValue",
 "左后" to "rearLeftTyrePressureValue", "右后" to "rearRightTyrePressureValue"
)

internal suspend fun readTyreStatus(base:String,carId:Any,key:String):JSONObject=withContext(Dispatchers.IO){
 val id=carId.toString().toLongOrNull()?.takeIf{it>0}?:error("车辆编号无效")
 val uri=URI(base.trimEnd('/')+"/api/openapi/v1/vehicles/status/"+id)
 require(uri.scheme=="https"&&uri.host!=null&&uri.userInfo==null&&uri.query==null&&uri.fragment==null){"需要有效的 HTTPS 服务地址"}
 val connection=uri.toURL().openConnection() as HttpURLConnection
 val disconnectOnCancel=launch(Dispatchers.IO,start=CoroutineStart.UNDISPATCHED){try{awaitCancellation()}finally{connection.disconnect()}}
 try {
  connection.instanceFollowRedirects=false
  connection.connectTimeout=12000
  connection.readTimeout=20000
  connection.requestMethod="GET"
  connection.setRequestProperty("Accept","application/json")
  connection.setRequestProperty("Authorization","Bearer "+key)
  val status=connection.responseCode
  fun failure(code:Int):Nothing=throw TyreStatusFailure(code,when(code){
   401->"API Key 无效或已过期"
   403->"请检查 Key 的「车辆信息」权限和车辆归属"
   404->"当前服务未提供车辆状态接口"
   429->"查询过于频繁，请稍后再试"
   else->"车辆状态查询失败（$code）"
  })
  if(status !in 200..299)failure(status)
  val response=connection.inputStream.bufferedReader(Charsets.UTF_8).use{JSONObject(it.readText())}
  val code=response.optInt("code",-1)
  if(code!=200)failure(code)
  response.optJSONObject("data")?:error("服务未返回车辆状态")
 }finally{disconnectOnCancel.cancel();connection.disconnect()}
}

private class TyreStatusFailure(val code:Int,message:String):IllegalStateException(message)
private val tyreKeyLock=Mutex()

internal fun apiKeyCreateBody(name:String,scope:String)=JSONObject().put("name",name).put("scope",scope)

private suspend fun loadTyreStatus(api:Api,carId:Any,base:String,account:String):JSONObject {
 fun checkSession(){if(api.base!=base||api.accountScope!=account||account.isBlank())throw CancellationException("会话已变化")}
 fun storeKey()="tyre-key:"+org.json.JSONArray().put(base).put(account)
 val key=tyreKeyLock.withLock{
  checkSession()
  val cached=withContext(Dispatchers.IO){DeviceData.read(storeKey()).safeText("key")}
  if(cached.isNotBlank())cached else {
   withContext(NonCancellable){
   val data=api.call("/user/api-key/create",apiKeyCreateBody("Meridian 四轮胎压","vehicle:read")).optJSONObject("data")
   val created=data?.safeText("apiKey").orEmpty()
   check(created.isNotBlank()){"服务未返回完整 Key，请检查 API Key 管理"}
   withContext(NonCancellable+Dispatchers.IO){DeviceData.write(storeKey(),JSONObject().put("key",created))}
   created
   }
  }
 }
 checkSession()
 return try{readTyreStatus(base,carId,key).also{checkSession()}}
 catch(e:TyreStatusFailure){
  if(e.code==401)tyreKeyLock.withLock{
   withContext(Dispatchers.IO){if(DeviceData.read(storeKey()).safeText("key")==key)DeviceData.write(storeKey(),JSONObject())}
  }
  throw e
 }
}

private fun tyreValues(source:JSONObject?)=tyreFields.map{(label,field)->label to source?.number(field)?.takeIf{it>0}}

@Composable
internal fun TyrePressurePanel(api:Api,carId:Any,overview:JSONObject?,large:Boolean=false,refreshRequest:Any=0){
 val base=api.base
 val account=api.accountScope
 var cached by remember(base,account,carId){mutableStateOf<JSONObject?>(null)}
 var busy by remember(base,account,carId){mutableStateOf(false)}
 var issue by remember(base,account,carId){mutableStateOf("")}
 var retry by remember(base,account,carId){mutableIntStateOf(0)}
 val initialRefresh=remember(base,account,carId){refreshRequest}
 val nativeValues=tyreValues(overview)
 LaunchedEffect(api,base,account,carId,refreshRequest,retry,api.offlineOnly,nativeValues.all{it.second!=null}){
  val cacheKey="tyre-status:"+api.localScope(carId)
  cached=withContext(Dispatchers.IO){DeviceData.read(cacheKey)}
  val force=retry>0||refreshRequest!=initialRefresh
  if(api.offlineOnly||account.isBlank()||(nativeValues.all{it.second!=null}&&!force))return@LaunchedEffect
  if(!force&&System.currentTimeMillis()-cached!!.optLong("_meridianUpdatedAt") in 0..60000)return@LaunchedEffect
  busy=true;issue=""
  try{
   val data=loadTyreStatus(api,carId,base,account).put("_meridianUpdatedAt",System.currentTimeMillis())
   cached=data
   withContext(Dispatchers.IO){DeviceData.write(cacheKey,data)}
  }catch(e:CancellationException){throw e}
  catch(e:Exception){issue=e.message?.takeIf{e is IllegalStateException&&!it.contains("xm_sk_")}?: "胎压查询失败，请重试"}
  finally{busy=false}
 }
 val fromOpenApi=tyreValues(cached)
 val values=selectTyreReadings(nativeValues,fromOpenApi,retry>0||refreshRequest!=initialRefresh)
 Panel{
  if(!large)SectionTitle("四轮胎压",Icons.Outlined.Speed)
  val diagramHeight=if(large)350.dp else 220.dp
  BoxWithConstraints(Modifier.fillMaxWidth().background(Brush.radialGradient(listOf(softWash,glassWhite)))){
   val carWidth=maxWidth*(if(large).44f else .34f)
   Row(Modifier.fillMaxWidth().heightIn(min=diagramHeight).height(IntrinsicSize.Min),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.SpaceAround,horizontalAlignment=Alignment.CenterHorizontally){
     TyreReading(values[0])
     TyreReading(values[2])
    }
    Image(painterResource(R.drawable.car_su7_overhead),"车辆俯视示意",Modifier.width(carWidth).height(diagramHeight))
    Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.SpaceAround,horizontalAlignment=Alignment.CenterHorizontally){
     TyreReading(values[1])
     TyreReading(values[3])
    }
   }
  }
  if(large)Text("冷胎建议值以车辆门框标签为准",style=UiType.metadata,color=muted)
  if((nativeValues.any{it.second==null}||retry>0||refreshRequest!=initialRefresh)&&fromOpenApi.any{it.second!=null}){
   val queried=cached?.optLong("_meridianUpdatedAt",0)?:0
   val stale=tyreReadingStale(queried,System.currentTimeMillis())
   Text(if(stale)"含缓存读数 · 请更新后确认"else"车辆状态读数 · 最近查询 "+java.time.Instant.ofEpochMilli(queried).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")),style=UiType.metadata,color=muted)
   Text("查询时间不等于车辆采集时间",style=UiType.metadata,color=muted)
  }
  if(busy)FlowLoading(label="正在读取胎压…")
  else if(issue.isNotBlank())Text(issue,style=UiType.metadata,color=MaterialTheme.colorScheme.error)
  else if(values.none{it.second!=null})Text(if(api.offlineOnly)"离线暂无胎压读数"else"车辆暂未返回胎压读数",style=UiType.metadata,color=muted)
  if(large||issue.isNotBlank())CinemaTextButton({retry++},enabled=!busy&&!api.offlineOnly){Text("更新胎压")}
 }
}

@Composable private fun TyreReading(reading:Pair<String,Double?>){
 Column(horizontalAlignment=Alignment.CenterHorizontally){
  Text(reading.first,style=UiType.metadata,color=muted)
  Text(numberText(reading.second,2),fontSize=24.sp,color=ink)
  Text("bar",style=UiType.metadata,color=muted)
 }
}

@Composable internal fun TyrePressurePage(api:Api,carId:Any,overview:JSONObject?,onClose:()->Unit){
 FullscreenDataPage("四轮胎压",onClose){TyrePressurePanel(api,carId,overview,large=true)}
}

internal fun selectTyreReadings(native:List<Pair<String,Double?>>,cached:List<Pair<String,Double?>>,preferQueried:Boolean)=native.mapIndexed{i,(label,value)->
 val fallback=cached.getOrNull(i)?.second
 label to (if(preferQueried)fallback?:value else value?:fallback)
}
internal fun tyreReadingStale(queried:Long,now:Long)=queried<=0||now-queried !in 0..300_000
