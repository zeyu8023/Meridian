package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.*
import org.json.*
import java.time.*
import kotlin.math.*

internal fun combinedTripId(j:JSONObject)=sequenceOf("tripId","id").map{j.opt(it)}.firstOrNull{it!=null&&it!=JSONObject.NULL&&it.toString().isNotBlank()}?.toString()
internal fun combinedTripTime(j:JSONObject,end:Boolean=false):Long?=runCatching{
 val raw=j.optString(if(end)"tripEndTime" else "tripStartTime").trim()
 raw.toLongOrNull()?.let{return@runCatching if(it<100000000000L)it*1000 else it}
 runCatching{Instant.parse(raw).toEpochMilli()}.getOrElse{LocalDateTime.parse(raw.replace(' ','T')).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()}
}.getOrNull()
internal fun orderedCombinedTrips(rows:List<JSONObject>):List<JSONObject>{
 require(rows.size>=2){"请选择至少两段行程"}
 require(rows.all{combinedTripId(it)!=null&&combinedTripTime(it)!=null&&combinedTripTime(it,true)!=null}){"行程编号或时间不完整，暂不能组合"}
 require(rows.map{combinedTripId(it)}.distinct().size==rows.size){"不能重复选择同一段行程"}
 val sorted=rows.sortedBy{combinedTripTime(it)}
 require(sorted.all{combinedTripTime(it,true)!!>=combinedTripTime(it)!!}){"行程时间无效"}
 require(sorted.zipWithNext().all{combinedTripTime(it.first,true)!!<=combinedTripTime(it.second)!!}){"行程时间重叠，不能组合"}
 return sorted
}
internal fun manualTripOptions(history:List<JSONObject>)=history.filter{combinedTripId(it)!=null}.distinctBy(::combinedTripId).sortedByDescending{combinedTripTime(it)?:Long.MIN_VALUE}
internal fun serviceAreaStop(a:JSONObject,b:JSONObject):Boolean{
 fun names(j:JSONObject,end:Boolean)=listOf(if(end)"endLocation"else"startLocation",if(end)"endAddress"else"startAddress",if(end)"endLocationName"else"startLocationName").mapNotNull{j.optString(it).takeIf{v->v.isNotBlank()&&v!="null"}}
 fun stations(values:List<String>)=values.mapNotNull{raw->
  if(!raw.contains("服务区")||raw.contains("服务区外")||raw.contains("服务区出口")||raw.contains("服务区入口")||raw.contains("管理处")||raw.contains("管理所")||raw.contains("公司"))return@mapNotNull null
  if(raw.contains("附近")&&!Regex("高速|[GS]\\d{1,4}").containsMatchIn(raw))return@mapNotNull null
  Regex("[\\p{IsHan}A-Za-z0-9]{2,24}服务区").find(raw)?.value?.substringBefore("服务区")?.takeLast(2)
 }.toSet()
 return stations(names(a,true)).intersect(stations(names(b,false))).isNotEmpty()
}
internal fun revalidateAutomaticGroups(source:JSONObject):JSONObject{
 val result=JSONObject(source.toString())
 source.keys().asSequence().toList().forEach{id->val group=source.optJSONObject(id)?:return@forEach
  if(group.optBoolean("automatic")){
   val trips=group.optJSONArray("trips")?.objects().orEmpty()
   if(trips.size<2||trips.zipWithNext().any{!recommendCombinedTrips(it.first,it.second)}){
    result.remove(id)
    automaticTripChains(trips).forEachIndexed{i,chain->val newId="$id-service-$i";result.put(newId,JSONObject().put("id",newId).put("automatic",true).put("created",combinedTripTime(chain.last(),true)).put("trips",JSONArray(chain)))}
   }
  }
 }
 return result
}
internal fun recommendCombinedTrips(a:JSONObject,b:JSONObject):Boolean{
 val end=combinedTripTime(a,true)?:return false;val start=combinedTripTime(b)?:return false
 if(start-end !in 0..3600000L||!serviceAreaStop(a,b))return false
 val lat1=a.number("tripEndLatitude")?:return false;val lon1=a.number("tripEndLongitude")?:return false
 val lat2=b.number("tripStartLatitude")?:return false;val lon2=b.number("tripStartLongitude")?:return false
 if(lat1 !in -90.0..90.0||lat2 !in -90.0..90.0||lon1 !in -180.0..180.0||lon2 !in -180.0..180.0||(lat1==0.0&&lon1==0.0)||(lat2==0.0&&lon2==0.0))return false
 val dLat=Math.toRadians(lat2-lat1);val dLon=Math.toRadians(lon2-lon1)
 val h=sin(dLat/2).pow(2)+cos(Math.toRadians(lat1))*cos(Math.toRadians(lat2))*sin(dLon/2).pow(2)
 return 6371000*2*asin(sqrt(h.coerceIn(0.0,1.0)))<=500
}
internal fun automaticTripChains(rows:List<JSONObject>,ignored:Set<String> = emptySet()):List<List<JSONObject>>{
 val sorted=rows.filter{combinedTripId(it)!=null&&combinedTripTime(it)!=null&&combinedTripTime(it,true)!=null}.distinctBy(::combinedTripId).sortedBy{combinedTripTime(it)}
 val chains=mutableListOf<MutableList<JSONObject>>()
 sorted.forEach{row->val previous=chains.lastOrNull()?.lastOrNull();if(previous!=null&&combinedTripPair(previous,row) !in ignored&&recommendCombinedTrips(previous,row))chains.last().add(row)else chains.add(mutableListOf(row))}
 return chains.filter{it.size>=2}
}
internal fun combinedTripPair(a:JSONObject,b:JSONObject)=combinedTripId(a)+"/"+combinedTripId(b)
internal fun tripRangeValue(row:JSONObject,end:Boolean=false):Double?{
 val key=if(end)"endRemainingRange"else"startRemainingRange"
 fun read(j:JSONObject):Double?{
  val raw=j.opt(key)
  val wrapped=raw as? JSONObject
  val value=if(wrapped!=null)wrapped.number("value")else j.number(key)
  if(value==null||value<0)return null
  return if(wrapped?.optString("unit")?.lowercase() in listOf("m","米"))value/1000 else value
 }
 read(row)?.let{return it}
 for(k in listOf("trip","tripInfo","tripDetail","record","track"))row.optJSONObject(k)?.let{read(it)?.let{v->return v}}
 return null
}
internal fun mergeCombinedTripRecord(row:JSONObject,detail:JSONObject)=JSONObject(row.toString()).apply{
 detail.keys().forEach{k->val v=detail.opt(k);if(v!=null&&v!=JSONObject.NULL&&!(v is String&&v.isBlank()))put(k,v)}
 tripRangeValue(detail)?.let{put("startRemainingRange",it)};tripRangeValue(detail,true)?.let{put("endRemainingRange",it)}
}
internal fun combinedTripSummary(rows:List<JSONObject>):JSONObject{
 val s=orderedCombinedTrips(rows);val result=JSONObject().put("combinedTrip",true).put("segmentCount",s.size).put("tracks",JSONArray(s)).put("tripStartTime",s.first().optString("tripStartTime")).put("tripEndTime",s.last().optString("tripEndTime"))
 for(k in listOf("startLocation","startAddress","startRemainingRange","tripStartLatitude","tripStartLongitude"))if(s.first().has(k))result.put(k,s.first().opt(k))
 for(k in listOf("endLocation","endAddress","endRemainingRange","tripEndLatitude","tripEndLongitude"))if(s.last().has(k))result.put(k,s.last().opt(k))
 tripRangeValue(s.first())?.let{result.put("startRemainingRange",it)}
 tripRangeValue(s.last(),true)?.let{result.put("endRemainingRange",it)}
 fun sum(key:String,read:(JSONObject)->Double?){val values=s.map(read);if(values.all{it!=null&&it>=0})result.put(key,values.filterNotNull().sum())}
 sum("mileageKm",::tripDistance);sum("durationMinutes",::tripDuration)
 fun energy(j:JSONObject)=j.number("totalPowerConsumption")?:j.number("tripEnergyConsumption")?.let{rate->tripDistance(j)?.let{km->rate*km/100}}
 sum("totalPowerConsumption",::energy)
 if(result.has("totalPowerConsumption")&&s.any{it.number("totalPowerConsumption")==null})result.put("energyCalculated",true)
 for(k in listOf("idlePowerConsumption","consumedRange","noaMileage","lccMileage","assistedDrivingMileage"))sum(k){it.number(k)}
 val km=result.number("mileageKm");val minutes=result.number("durationMinutes");val total=result.number("totalPowerConsumption")
 if(km!=null&&km>0&&total!=null)result.put("tripEnergyConsumption",total/km*100)
 if(km!=null&&minutes!=null&&minutes>0)result.put("avgSpeed",km/minutes*60)
 if(s.all{it.number("maxSpeed")!=null})result.put("maxSpeed",s.maxOf{it.number("maxSpeed")!!})
 result.put("elapsedMinutes",(combinedTripTime(s.last(),true)!!-combinedTripTime(s.first())!!)/60000.0)
 result.put("stopMinutes",s.zipWithNext().sumOf{(combinedTripTime(it.second)!!-combinedTripTime(it.first,true)!!)/60000.0})
 // Backend category scores are proportions: weight energy by kWh, driving scores by driving time.
 fun weighted(field:String,weights:List<Double?>){
  val values=s.map{performance(it.opt(field)).toMap()};val names=values.flatMap{it.keys}.distinct()
  if(names.isEmpty()||values.any{it.isEmpty()||it.values.any{v->v<0}||(field=="energyPerformance"&&it.values.sum()<=0)}||weights.any{it==null||it<0}||weights.filterNotNull().sum()<=0)return
  val denominator=weights.filterNotNull().sum()
  if(names.any{name->values.any{name !in it}})return
  result.put(field,JSONArray(names.map{name->JSONObject().put("item",name).put("score",values.indices.sumOf{i->(if(field=="energyPerformance")values[i].getValue(name)/values[i].values.sum().takeIf{it>0}!!*100 else values[i].getValue(name))*weights[i]!!}/denominator)}))
 }
 weighted("energyPerformance",s.map(::energy));weighted("drivingPerformance",s.map(::tripDuration))
 return result
}

@Composable internal fun CombinedTripsPanel(api:Api,carId:Any,rows:List<JSONObject>):Set<String>{
 val key="combined-trips:"+api.localScope(carId);val scope=rememberCoroutineScope()
 var archive by remember(key){mutableStateOf(JSONObject())};var loaded by remember(key){mutableStateOf(false)}
 var editor by remember(key){mutableStateOf<List<JSONObject>?>(null)};var chosen by remember(key){mutableStateOf(setOf<String>())}
 var detailIssue by remember(key){mutableStateOf("")}
 var detail by remember(key){mutableStateOf<JSONObject?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")}
 var historyRows by remember(key){mutableStateOf(emptyList<JSONObject>())};var historyPage by remember(key){mutableIntStateOf(1)};var historyMore by remember(key){mutableStateOf(true)};var historyBusy by remember(key){mutableStateOf(false)};var historyError by remember(key){mutableStateOf("")}
 suspend fun loadManualHistory(){
  if(historyBusy||!historyMore)return
  historyBusy=true;historyError=""
  try{val spec=recordReadSpec(carId,false,historyPage,"desc","","all","",-1,null);val response=api.call(spec.path,spec.body);val batch=recordRows(response)?.objects()?:error("历史行程读取失败");historyRows=(historyRows+batch).distinctBy(::combinedTripId);historyMore=batch.size>=20&&energyPageHasMore(response,batch.size,historyPage*20);historyPage++}catch(e:CancellationException){throw e}catch(_:Exception){historyError="历史行程读取失败，请重试"}finally{historyBusy=false}
 }
 var dissolve by remember{mutableStateOf<String?>(null)}
 LaunchedEffect(key){archive=withContext(Dispatchers.IO){synchronized(DeviceData){val old=DeviceData.read(key);val next=revalidateAutomaticGroups(old);if(next.toString()!=old.toString())DeviceData.write(key,next);next}};loaded=true}
 LaunchedEffect(key,loaded,rows.joinToString(","){combinedTripId(it)+":"+it.optString("tripEndTime")}){
  if(!loaded||rows.isEmpty())return@LaunchedEffect
  busy=true;error=""
  try{
   val dates=rows.mapNotNull{combinedTripTime(it)?.let{t->Instant.ofEpochMilli(t).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate()}}
   if(dates.isEmpty())return@LaunchedEffect
   val history=mutableListOf<JSONObject>();var page=1
   while(true){
    val spec=recordReadSpec(carId,false,page,"asc","","all","",-1,dates.min().minusDays(1) to dates.max().plusDays(1))
    val response=api.call(spec.path,spec.body);val batch=recordRows(response)?.objects()?:error("自动聚合读取失败")
    history.addAll(batch)
    if(batch.size<20||!energyPageHasMore(response,batch.size,page*20))break
    check(page<100){"行程数量较多，请缩小日期范围后自动聚合"};page++
   }
   val sorted=history.distinctBy(::combinedTripId).sortedBy{combinedTripTime(it)?:Long.MAX_VALUE}
   val cached=archive.keys().asSequence().flatMap{archive.optJSONObject(it)?.optJSONArray("trips")?.objects().orEmpty().asSequence()}.associateBy(::combinedTripId)
   val candidates=sorted.zipWithNext().filter{(a,b)->val t=combinedTripTime(a,true);val u=combinedTripTime(b);t!=null&&u!=null&&u-t in 0..3600000L}.flatMap{listOf(it.first,it.second)}.mapNotNull(::combinedTripId).toSet()
   val full=sorted.map{row->if(combinedTripId(row) !in candidates)row else api.call("/car/trip/getDetail",JSONObject().put("tripId",combinedTripId(row))).optJSONObject("data")?.let{d->mergeCombinedTripRecord(row,d)}?:error("部分行程详情读取失败，请重试")}
   archive=withContext(Dispatchers.IO){synchronized(DeviceData){
    val next=revalidateAutomaticGroups(DeviceData.read(key));val ignored=DeviceData.read(key+":ignored").keys().asSequence().toSet()
    automaticTripChains(full,ignored).forEach{chain->
     val ids=chain.mapNotNull(::combinedTripId).toSet()
     val old=next.keys().asSequence().filter{g->next.optJSONObject(g)?.optJSONArray("trips")?.objects().orEmpty().any{combinedTripId(it) in ids}}.toList()
     val members=(old.flatMap{next.optJSONObject(it)?.optJSONArray("trips")?.objects().orEmpty()}+chain).associateBy(::combinedTripId).values.toList()
     val ordered=orderedCombinedTrips(members)
     old.forEach{next.remove(it)}
     val id="auto-"+java.security.MessageDigest.getInstance("SHA-256").digest(ordered.mapNotNull(::combinedTripId).joinToString(",").toByteArray()).take(12).joinToString(""){"%02x".format(it.toInt() and 255)}
     next.put(id,JSONObject().put("id",id).put("automatic",true).put("created",combinedTripTime(ordered.last(),true)).put("trips",JSONArray(ordered)))
    }
    DeviceData.write(key,next);JSONObject(next.toString())
   }}
  }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message?:"自动聚合暂未完成，请重新进入行程页重试"}finally{busy=false}
 }
 val groups=archive.keys().asSequence().mapNotNull{archive.optJSONObject(it)}.toList().sortedByDescending{it.optLong("created")}
 val used=groups.flatMap{it.optJSONArray("trips")?.objects().orEmpty().mapNotNull(::combinedTripId)}.toSet()
 val available=rows.filter{combinedTripId(it)!=null&&combinedTripId(it) !in used}.distinctBy{combinedTripId(it)}.sortedBy{combinedTripTime(it)?:Long.MAX_VALUE}

 if(loaded){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("完整行程 · ${groups.size}",style=UiType.label,modifier=Modifier.weight(1f));CinemaTonalButton({chosen=emptySet();editor=emptyList();scope.launch{loadManualHistory()}},enabled=!busy){Icon(Icons.Outlined.Add,null,Modifier.size(18.dp));Text("手动调整")}}
  Text("仅对同一服务区休息自动聚合；地址无法确认时保留独立行程。",style=UiType.metadata,color=muted)
  if(groups.isEmpty()&&!busy)Panel{SectionTitle("还没有符合条件的完整行程",Icons.Outlined.Route);Text("会自动识别同一服务区的短暂停留，也可以手动组合历史记录。",style=UiType.metadata,color=muted)}
  groups.forEach{group->val trips=group.optJSONArray("trips")?.objects().orEmpty();if(trips.size>=2){
   key(group.safeText("id")){CombinedJourneyCard(group){error="";detail=group}}
  }}
 }
 if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
 if(busy)FlowLoading(label="正在识别连续出行并整合行程数据…")
 editor?.let{
 val density=LocalDensity.current;var footerHeight by remember{mutableStateOf(180.dp)}
 val options=manualTripOptions(historyRows)
  val selected=options.filter{combinedTripId(it) in chosen}
  val preview=runCatching{val indices=options.indices.filter{combinedTripId(options[it]) in chosen};require(indices.size>=2&&indices.last()-indices.first()+1==indices.size){"请选择连续的行程，避免遗漏中间路段"};combinedTripSummary(selected)}
 FullscreenDataPage("手动组合",{if(!busy)editor=null},floatingAction={
  Box(Modifier.onSizeChanged{footerHeight=with(density){it.height.toDp()}+24.dp}){Panel{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("已选 ${chosen.size} 段 · "+numberText(preview.getOrNull()?.let(::tripDistance))+" km",style=UiType.label,modifier=Modifier.weight(1f));CinemaTextButton({chosen=emptySet()},enabled=!busy&&chosen.isNotEmpty()){Text("清空")}}
  if(chosen.size>=2&&preview.isFailure)Text(preview.exceptionOrNull()?.message?:"请选择连续行程",style=UiType.metadata,color=MaterialTheme.colorScheme.error)
  CinemaButton({busy=true;error="";scope.launch{try{
   val full=orderedCombinedTrips(selected).map{row->api.call("/car/trip/getDetail",JSONObject().put("tripId",combinedTripId(row))).optJSONObject("data")?.let{value->mergeCombinedTripRecord(row,value)}?:error("行程详情读取失败")}
   orderedCombinedTrips(full)
   val id=java.util.UUID.randomUUID().toString();val group=JSONObject().put("id",id).put("created",System.currentTimeMillis()).put("trips",JSONArray(full))
   archive=withContext(Dispatchers.IO){synchronized(DeviceData){val next=DeviceData.read(key);val ids=full.mapNotNull(::combinedTripId).toSet();val overlaps=next.keys().asSequence().filter{g->next.optJSONObject(g)?.optJSONArray("trips")?.objects().orEmpty().any{combinedTripId(it) in ids}}.toList();overlaps.forEach{g->next.remove(g)};next.put(id,group);DeviceData.write(key,next);JSONObject(next.toString())}}
   editor=null;detail=group
  }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message?:"组合保存失败，请重试"}finally{busy=false}}},Modifier.fillMaxWidth(),enabled=preview.isSuccess&&!busy){Text(if(busy)"正在保存…" else "确认组合 ${chosen.size} 段行程")}
  }}
 }){
  Panel{SectionTitle("把短暂停留串成一次出发",Icons.Outlined.Route);Text("可从全部历史中加载更早的行程，选择会跨批次保留。手动组合不要求服务区；已聚合记录也可以重新选择，重组后保留未选中的原始行程。",style=UiType.metadata,color=muted)}
  options.forEachIndexed{index,trip->if(index==0||prettyTime(trip.safeText("tripStartTime")).take(10)!=prettyTime(options[index-1].safeText("tripStartTime")).take(10))Text(prettyTime(trip.safeText("tripStartTime")).take(10),style=UiType.metadata,color=muted);val id=combinedTripId(trip)?:return@forEachIndexed;Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Checkbox(id in chosen,{if(!busy)chosen=if(it)chosen+id else chosen-id},enabled=!busy);Box(Modifier.weight(1f)){TripTimelineCard(trip,false){if(!busy)chosen=if(id in chosen)chosen-id else chosen+id}}}}
  if(historyBusy)FlowLoading(label="正在读取历史行程…")
  if(historyError.isNotBlank())Text(historyError,color=MaterialTheme.colorScheme.error)
  if(historyMore)CinemaOutlineButton({scope.launch{loadManualHistory()}},Modifier.fillMaxWidth(),enabled=!historyBusy&&!busy){Text(if(historyError.isNotBlank())"重试读取"else"加载更早行程 · 已选 ${chosen.size} 段")}
  preview.getOrNull()?.let{Panel{Text("${selected.size} 段 · "+numberText(tripDistance(it))+" km",style=UiType.label);Text("全程 "+numberText(it.number("elapsedMinutes"))+" 分钟 · 停留 "+numberText(it.number("stopMinutes"))+" 分钟",style=UiType.metadata,color=muted)}}
  if(chosen.size>=2&&preview.isFailure)Text(preview.exceptionOrNull()?.message?:"无法组合",color=MaterialTheme.colorScheme.error)
  if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
  Spacer(Modifier.height(footerHeight))
 }}
 LaunchedEffect(detail?.optString("id")){
  val group=detail?:return@LaunchedEffect
  detailIssue=""
  try{
   val refreshed=group.getJSONArray("trips").objects().map{row->val d=api.call("/car/trip/getDetail",JSONObject().put("tripId",combinedTripId(row))).optJSONObject("data")?:error("详情读取失败");mergeCombinedTripRecord(row,d)}
   val next=JSONObject(group.toString()).put("trips",JSONArray(refreshed))
   archive=withContext(Dispatchers.IO){synchronized(DeviceData){val all=DeviceData.read(key);if(all.has(group.getString("id"))){all.put(group.getString("id"),next);DeviceData.write(key,all)};all}}
   if(detail?.optString("id")==group.optString("id"))detail=next
  }catch(e:CancellationException){throw e}catch(_:Exception){detailIssue="部分行程信息刷新失败，当前展示已保存的数据"}
 }
 detail?.let{group->val trips=group.getJSONArray("trips").objects();val summary=combinedTripSummary(trips);var segment by remember(group){mutableStateOf<JSONObject?>(null)};var share by remember(group){mutableStateOf(false)}
  FullscreenDataPage("完整行程",{detail=null},action={QuietIconButton(Icons.Outlined.IosShare,"分享完整行程",{share=true})}){
   if(detailIssue.isNotBlank())Text(detailIssue,style=UiType.metadata,color=MaterialTheme.colorScheme.error)
   Panel{
    SectionTitle("一次完整的出发 · ${trips.size} 段",Icons.Outlined.Route)
    Text(numberText(tripDistance(summary))+" km",style=MaterialTheme.typography.headlineLarge,color=ink)
    Text(prettyTime(summary.safeText("tripStartTime"))+" — "+prettyTime(summary.safeText("tripEndTime")),style=UiType.metadata,color=muted)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     DetailMetric("总时间",durationText(((summary.number("elapsedMinutes")?:0.0)*60000).toLong()),"含休息",Icons.Outlined.Schedule,Modifier.weight(1f))
     DetailMetric("行驶时间",tripDurationText(summary),"只计驾驶",Icons.Outlined.Route,Modifier.weight(1f))
    }
    Text("中途休息 "+durationText(((summary.number("stopMinutes")?:0.0)*60000).toLong()),style=UiType.metadata,color=muted)
   }
   RouteTrackMap(summary,height=260.dp)
   Panel{SectionTitle("全程能耗",Icons.Outlined.Bolt)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     DetailMetric(if(summary.optBoolean("energyCalculated"))"总耗电 · 换算"else"总耗电",numberText(summary.number("totalPowerConsumption")),"kWh",Icons.Outlined.Bolt,Modifier.weight(1f))
     DetailMetric("平均能耗",numberText(summary.number("tripEnergyConsumption")),"kWh/100km",Icons.Outlined.Speed,Modifier.weight(1f))
    }
    val distribution=performance(summary.opt("energyPerformance"))
    if(distribution.isNotEmpty())EnergyRing(distribution,numberText(summary.number("tripEnergyConsumption")),"kWh/100km")else Text("部分记录缺少能耗分布，暂不推算比例",style=UiType.metadata,color=muted)
   }
   Panel{SectionTitle("全程行程信息",Icons.Outlined.DirectionsCar)
    listOf("平均速度" to (numberText(summary.number("avgSpeed"))+" km/h"),"最高速度" to (numberText(summary.number("maxSpeed"))+" km/h"),"怠速耗电" to (numberText(summary.number("idlePowerConsumption"))+" kWh"),"起止续航" to (numberText(summary.number("startRemainingRange"))+" → "+numberText(summary.number("endRemainingRange"))+" km")).forEach{(label,value)->Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(label,color=muted);Text(value,color=ink)}}
    val scores=performance(summary.opt("drivingPerformance"));if(scores.isNotEmpty())DrivingRadar(scores)
   }
   Panel{SectionTitle("出发 · 停留 · 到达",Icons.Outlined.LocationOn)
    Text(privateAddress(summary.safeText("startLocation",summary.safeText("startAddress","出发地"))),style=UiType.label)
    trips.zipWithNext().forEach{(a,b)->HorizontalDivider(color=glassEdge);Text(privateAddress(a.safeText("endLocation",a.safeText("endAddress","中途停留")))+" · 休息 "+numberText((combinedTripTime(b)!!-combinedTripTime(a,true)!!)/60000.0)+" 分钟",style=UiType.metadata,color=muted)}
    HorizontalDivider(color=glassEdge);Text(privateAddress(summary.safeText("endLocation",summary.safeText("endAddress","目的地"))),style=UiType.label)
   }
   var expanded by remember(group){mutableStateOf(false)}
   CinemaTextButton({expanded=!expanded}){Text(if(expanded)"收起原始记录" else "查看原始记录与手记")}
   if(expanded)trips.forEach{trip->TripTimelineCard(trip,false){segment=trip}}
   Text("平均能耗按全程耗电 / 里程计算，平均速度按里程 / 行驶时间计算。停车期间未记录的耗电不补算。",style=UiType.metadata,color=muted)
   CinemaTextButton({dissolve=group.getString("id")}){Text("这不是同一趟 · 解除聚合")}
  }
  segment?.let{TripDetailPage(api,it){segment=null}}
  if(share)TripSharePreview(summary,null,posterTheme(LocalPalette.current)){share=false}
 }
 dissolve?.let{id->AlertDialog(onDismissRequest={dissolve=null},title={Text("解除组合？")},text={Text("原始行程、手记和统计数据都会保留。")},confirmButton={TextButton({scope.launch{try{archive=withContext(Dispatchers.IO){synchronized(DeviceData){val next=DeviceData.read(key);val ignored=DeviceData.read(key+":ignored");next.optJSONObject(id)?.optJSONArray("trips")?.objects().orEmpty().zipWithNext().forEach{(a,b)->ignored.put(combinedTripPair(a,b),true)};DeviceData.write(key+":ignored",ignored);next.remove(id);DeviceData.write(key,next);JSONObject(next.toString())}};detail=null;dissolve=null}catch(e:Exception){error="解除失败，请重试"}}}){Text("解除组合")}},dismissButton={TextButton({dissolve=null}){Text("取消")}})}
 return used
}

@Composable internal fun CombinedTripsPage(api:Api,carId:Any,onClose:()->Unit){
 // Keep this route and its children in stable fullscreen windows, independent of the activity overlay list.
 CompositionLocalProvider(LocalSceneOverlayHost provides null){key(api.localScope(carId)){CombinedTripsWindow(api,carId,onClose)}}
}
@Composable private fun CombinedTripsWindow(api:Api,carId:Any,onClose:()->Unit){
 val scope=rememberCoroutineScope();var rows by remember(carId){mutableStateOf(emptyList<JSONObject>())};var page by remember(carId){mutableIntStateOf(1)};var busy by remember{mutableStateOf(false)};var more by remember{mutableStateOf(true)};var issue by remember{mutableStateOf("")}
 suspend fun load(){if(busy||!more)return;busy=true;issue="";try{val spec=recordReadSpec(carId,false,page,"desc","","all","",-1,null);val response=api.call(spec.path,spec.body);val batch=recordRows(response)?.objects()?:error("历史行程格式无效");rows=(rows+batch).distinctBy(::combinedTripId);more=batch.size>=20&&energyPageHasMore(response,batch.size,page*20);page++}catch(e:CancellationException){throw e}catch(_:Exception){issue="行程读取失败，请重试"}finally{busy=false}}
 LaunchedEffect(carId){load()}
 FullscreenDataPage("自动聚合",onClose){
  Panel{SectionTitle("把服务区休息，接成一趟出发",Icons.Outlined.Route);Text("完整里程、驾驶与休息时间、全程能耗和分享海报，在这里统一查看。",style=UiType.metadata,color=muted)}
  CombinedTripsPanel(api,carId,rows)
  if(busy)FlowLoading(label="正在读取行程…")
  if(issue.isNotBlank())Text(issue,color=MaterialTheme.colorScheme.error)
  if(more)CinemaOutlineButton({scope.launch{load()}},Modifier.fillMaxWidth(),enabled=!busy){Text(if(issue.isNotBlank())"重试"else"检查更早的行程")}
 }
}

@Composable private fun CombinedJourneyCard(group:JSONObject,onOpen:()->Unit){
 val trips=group.optJSONArray("trips")?.objects().orEmpty()
 val summary=remember(group.toString()){combinedTripSummary(trips)}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
    Text(prettyTime(summary.safeText("tripStartTime")),style=UiType.label,color=ink)
    Text("${trips.size} 段行程 · "+if(group.optBoolean("automatic"))"服务区自动聚合"else"手动组合",style=UiType.metadata,color=muted)
   }
   Icon(Icons.Outlined.Route,null,tint=accent,modifier=Modifier.size(24.dp))
  }
  val view=LocalView.current;var visible by remember{mutableStateOf(false)}
  Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp)).onGloballyPositioned{coordinates->val rect=coordinates.boundsInWindow();visible=rect.bottom>0&&rect.top<view.height}){
   if(visible)RouteTrackMap(summary,height=176.dp,interactive=false)
   else TripRouteThumbnail(summary,Modifier.fillMaxSize())
   Box(Modifier.matchParentSize().clickable(onClick=onOpen))
  }
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   RoutePoint(privateAddress(summary.safeText("startLocation",summary.safeText("startAddress","出发地"))),androidx.compose.ui.graphics.Color(0xFF31C581))
   RoutePoint(privateAddress(summary.safeText("endLocation",summary.safeText("endAddress","目的地"))),accent)
  }
  HorizontalDivider(color=glassEdge)
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
   Column(Modifier.weight(1f)){Text(numberText(tripDistance(summary))+" km",style=UiType.label,color=ink);Text("全程里程",style=UiType.metadata,color=muted)}
   Column(Modifier.weight(1f)){Text(tripDurationText(summary),style=UiType.label,color=ink);Text("驾驶时间",style=UiType.metadata,color=muted)}
  }
  Text("总耗电 "+numberText(summary.number("totalPowerConsumption"))+" kWh · 平均 "+numberText(summary.number("tripEnergyConsumption"))+" kWh/100km",style=UiType.metadata,color=accent)
  Text("全程 "+durationText(((summary.number("elapsedMinutes")?:0.0)*60000).toLong())+" · 休息 "+durationText(((summary.number("stopMinutes")?:0.0)*60000).toLong()),style=UiType.metadata,color=muted)
  CinemaTonalButton(onOpen,Modifier.fillMaxWidth()){Text("查看完整行程");Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp))}
 }
}
