package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.*
import java.time.LocalDate

internal fun energyBucketMatches(value:Double,bucket:String)=value.isFinite()&&value>=0&&when(bucket){"low"->value<=15;"mid"->value>15&&value<=20;"high"->value>20;else->true}
internal fun tripEnergyValue(trip:JSONObject)=trip.number("tripEnergyConsumption")?.takeIf{it>=0}
internal fun energyTripId(trip:JSONObject):String?=listOf("id","tripId").mapNotNull{trip.opt(it)?.takeIf{v->v!=JSONObject.NULL}?.toString()?.takeIf{v->v.isNotBlank()&&v!="null"}}.firstOrNull()
internal fun mergeEnergyTrip(row:JSONObject,detail:JSONObject)=JSONObject(row.toString()).apply{detail.keys().forEach{key->if(!detail.isNull(key))put(key,detail.get(key))}}
internal fun filterEnergyTrips(rows:List<JSONObject>,bucket:String)=rows.filter{bucket=="all"||tripEnergyValue(it)?.let{energy->energyBucketMatches(energy,bucket)}==true}.sortedByDescending{it.safeText("tripStartTime")}
internal fun energyPageHasMore(response:JSONObject,received:Int,loaded:Int):Boolean{
 if(received==0)return false
 val data=response.optJSONObject("data")?:response
 val total=data.number("total")?:data.number("totalCount")?:response.number("total")
 return if(total!=null)loaded<total else received>=20
}

private fun needsRouteAddresses(row:JSONObject,query:EnergyRelatedQuery?):Boolean =
 query?.start?.isNotBlank()==true&&recentTripAddresses(row).let{it.first.contains("暂无数据")||it.second.contains("暂无数据")}

@Composable internal fun EnergyRecordExplorer(api:Api,carId:Any,days:Int,initialBucket:String="all",dateRange:Pair<LocalDate,LocalDate>?=null,query:EnergyRelatedQuery?=null,allTime:Boolean=false,onClose:()->Unit){
 val scope=rememberCoroutineScope();val account=api.accountScope
 val end=dateRange?.second?:LocalDate.now()
 val range=if(allTime)null else dateRange?:(end.minusDays(days-1L) to end)
 var rows by remember(api.base,account,carId,days){mutableStateOf<List<JSONObject>>(emptyList())}
 var bucket by remember{mutableStateOf(initialBucket)};var detail by remember{mutableStateOf<JSONObject?>(null)}
 var receivedCount by remember{mutableIntStateOf(0)};var page by remember{mutableIntStateOf(1)};var busy by remember{mutableStateOf(false)};var loaded by remember{mutableStateOf(false)};var more by remember{mutableStateOf(false)}
 var retryFromStart by remember{mutableStateOf(false)}
 var unresolvedAddresses by remember{mutableStateOf(false)}
 var issue by remember{mutableStateOf("")};var detailIssue by remember{mutableStateOf("")};var detailBusy by remember{mutableStateOf(false)}
 var complete by remember{mutableIntStateOf(0)};var pending by remember{mutableIntStateOf(0)};var syncTime by remember{mutableLongStateOf(0L)}
 suspend fun hydrate(input:List<JSONObject>){
  val missing=input.filter{(tripEnergyValue(it)==null||needsRouteAddresses(it,query))&&energyTripId(it)!=null}
  pending=missing.size;complete=0
  val permits=Semaphore(3)
  supervisorScope{missing.map{row->async{
   permits.withPermit{
    try{
     val id=energyTripId(row)!!;val body=JSONObject().put("tripId",id)
     val data=api.memoryRead("/car/trip/getDetail",body)?.optJSONObject("data")?.takeIf{tripEnergyValue(it)!=null&&!needsRouteAddresses(mergeEnergyTrip(row,it),query)}
      ?:api.call("/car/trip/getDetail",body).optJSONObject("data")
     if(data!=null){val merged=mergeEnergyTrip(row,data);rows=rows.map{if(energyTripId(it)==id)merged else it}}
    }catch(e:CancellationException){throw e}catch(_:Exception){/* Unknown stays unknown, never zero. */}finally{complete++}
   }
  }}.awaitAll()}
 }
 suspend fun load(reset:Boolean){
  if(busy)return
  busy=true;issue="";pending=0;complete=0
  var target=if(reset)1 else page
  try{
   var batches=0
   do{
    val spec=recordReadSpec(carId,false,target,"desc","","all","",-1,range)
    val response=api.call(spec.path,energyQueryRequest(spec.body,query))
    val batch=recordRows(response)?.objects()?:throw IllegalStateException("服务端未返回有效行程列表")
    val firstBatch=reset&&batches==0
    val previous=if(firstBatch)emptyList()else rows
    val indexed=linkedMapOf<String,JSONObject>()
    (previous+batch).forEachIndexed{i,row->indexed[energyTripId(row)?:"unidentified:$i"]=row}
    rows=indexed.values.toList();loaded=true;page=target+1
    receivedCount=(if(firstBatch)0 else receivedCount)+batch.size;more=energyPageHasMore(response,batch.size,receivedCount);syncTime=responseSyncTime(response)
    hydrate(batch)
    unresolvedAddresses=rows.any{needsRouteAddresses(it,query)}
    batches++
    target=page
   }while(batches<3&&more&&filterEnergyTrips(rows.filter{matchesEnergyRoute(it,query)},bucket).isEmpty())
  }catch(e:CancellationException){throw e}catch(e:Exception){retryFromStart=target==1;issue=e.message?:"读取行程失败，请重试"}finally{busy=false}
 }
 LaunchedEffect(api.base,account,carId,range,query){load(true)}
 val relatedRows=rows.filter{matchesEnergyRoute(it,query)}
 val matched=filterEnergyTrips(relatedRows,bucket);val unknown=relatedRows.count{tripEnergyValue(it)==null}
 val title=if(PrivacyMode.enabled&&query!=null)"关联行程"else query?.title?:"能耗区间行程"
 FullscreenDataPage(title,onClose,refreshing=busy,onRefresh={scope.launch{load(true)}},lastSynced=syncTime,lazyContent={
  item{Panel{
   SectionTitle(if(query!=null)"关联行程与能耗"else"行程能耗",Icons.Outlined.Bolt)
   if(query?.start?.isNotBlank()==true){RoutePoint(privateAddress(query.start),accent);RoutePoint(privateAddress(query.end),muted)}
   if(query?.city?.isNotBlank()==true)Text(query.city,style=UiType.label,color=ink)
   if(query?.summary?.isNotBlank()==true)Text(privateProse(query.summary),style=UiType.metadata,color=muted)
   Text(range?.let{"${it.first} — ${it.second}"}?:"全部历史行程",style=UiType.metadata,color=muted)
   StatisticsInlineTabs(listOf("all" to "全部","low" to "低能耗","mid" to "中能耗","high" to "高能耗"),bucket,{selected->bucket=selected;if(!busy&&more&&filterEnergyTrips(relatedRows,selected).isEmpty())scope.launch{load(false)}},Modifier.fillMaxWidth(),true)
   Text(when(bucket){"low"->"≤15 kWh/100km";"mid"->"15–20 kWh/100km（不含15）";"high"->">20 kWh/100km";else->"全部能耗 · 包含暂缺能耗的记录"},style=UiType.metadata,color=muted)
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom){
    Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(5.dp)){Text(if(loaded)matched.size.toString()else"—",fontSize=30.sp,lineHeight=38.sp,fontWeight=FontWeight.SemiBold,color=ink);Text("条匹配",Modifier.padding(bottom=4.dp),style=UiType.metadata,color=muted)}
    Text("时间倒序 · 已加载 ${rows.size} 条"+if(more)" · 尚有更多"else"",style=UiType.metadata,color=muted)
   }
   if(busy)FlowLoading(label=if(pending>0&&complete<pending)"正在核对行程 $complete/$pending"else"正在查找行程…")
   else if(unknown>0||unresolvedAddresses)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(if(unresolvedAddresses)"部分记录缺少路线地址"else"${unknown} 条记录暂缺能耗",Modifier.weight(1f),style=UiType.metadata,color=muted);CinemaTextButton({scope.launch{busy=true;try{hydrate(rows);unresolvedAddresses=rows.any{needsRouteAddresses(it,query)}}finally{busy=false}}}){Text("重试")}}
  }}
  if(issue.isNotBlank())item{Panel{Text(issue,color=MaterialTheme.colorScheme.error,style=UiType.label);CinemaOutlineButton({scope.launch{load(retryFromStart)}}){Text("重新读取")}}}
  if(detailIssue.isNotBlank())item{Text(detailIssue,style=UiType.label,color=MaterialTheme.colorScheme.error)}
  if(detailBusy)item{FlowLoading(label="正在打开行程…")}
  items(matched){trip->EnergyTripCard(trip){
   if(!detailBusy)scope.launch{detailBusy=true;detailIssue="";try{
    val id=energyTripId(trip)?:throw IllegalStateException("缺少行程编号")
    detail=api.call("/car/trip/getDetail",JSONObject().put("tripId",id)).optJSONObject("data")?:throw IllegalStateException("暂无行程详情")
   }catch(e:CancellationException){throw e}catch(e:Exception){detailIssue=e.message?:"详情读取失败"}finally{detailBusy=false}}
  }}
  if(loaded&&!busy&&issue.isBlank()&&matched.isEmpty())item{Panel{
   Text(when{
    rows.isEmpty()->"该周期暂无行程"
    more->"已检查记录中暂无匹配"
    unresolvedAddresses||(bucket!="all"&&unknown>0)->"部分记录还无法判定"
    else->"该范围没有匹配行程"
   },style=UiType.label,color=ink)
   if(more)Text("还有未检查的行程，可继续查找。",style=UiType.metadata,color=muted)
  }}
  if(more&&!busy&&issue.isBlank())item{CinemaTonalButton({scope.launch{load(false)}},Modifier.fillMaxWidth()){Text(if(matched.isEmpty())"继续查找"else"加载更多行程")}}
 }){}
 detail?.let{TripDetailPage(api,it){detail=null}}
}

@Composable private fun EnergyTripCard(trip:JSONObject,onClick:()->Unit){
 val energy=tripEnergyValue(trip);val addresses=recentTripAddresses(trip)
 Box(Modifier.fillMaxWidth().cardClick(onClick=onClick)){
  Panel{
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(prettyTime(trip.safeText("tripStartTime")),style=UiType.metadata,color=muted);Text(numberText(tripDistance(trip))+" km · "+tripDurationText(trip),style=UiType.label,color=ink)}
    Column(horizontalAlignment=Alignment.End){Text(numberText(energy),fontSize=24.sp,lineHeight=30.sp,fontWeight=FontWeight.SemiBold,color=readableTint(accent,glassWhite));Text(if(energy!=null)"kWh/100km"else"能耗暂缺",style=UiType.metadata,color=muted)}
    Icon(Icons.Outlined.ChevronRight,null,Modifier.padding(start=6.dp).size(16.dp),tint=muted)
   }
   RoutePoint(privateAddress(addresses.first),metricColor("里程",LocalPalette.current))
   RoutePoint(privateAddress(addresses.second),muted)
  }
 }
}
