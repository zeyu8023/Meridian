package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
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
internal fun recommendCombinedTrips(a:JSONObject,b:JSONObject):Boolean{
 val end=combinedTripTime(a,true)?:return false;val start=combinedTripTime(b)?:return false
 if(start-end !in 0..3600000L)return false
 val lat1=a.number("tripEndLatitude")?:return false;val lon1=a.number("tripEndLongitude")?:return false
 val lat2=b.number("tripStartLatitude")?:return false;val lon2=b.number("tripStartLongitude")?:return false
 if(lat1 !in -90.0..90.0||lat2 !in -90.0..90.0||lon1 !in -180.0..180.0||lon2 !in -180.0..180.0||(lat1==0.0&&lon1==0.0)||(lat2==0.0&&lon2==0.0))return false
 val dLat=Math.toRadians(lat2-lat1);val dLon=Math.toRadians(lon2-lon1)
 val h=sin(dLat/2).pow(2)+cos(Math.toRadians(lat1))*cos(Math.toRadians(lat2))*sin(dLon/2).pow(2)
 return 6371000*2*asin(sqrt(h.coerceIn(0.0,1.0)))<=500
}
internal fun combinedTripSummary(rows:List<JSONObject>):JSONObject{
 val s=orderedCombinedTrips(rows);val result=JSONObject().put("tripStartTime",s.first().optString("tripStartTime")).put("tripEndTime",s.last().optString("tripEndTime"))
 for(k in listOf("startLocation","startAddress"))if(s.first().has(k))result.put(k,s.first().opt(k))
 for(k in listOf("endLocation","endAddress"))if(s.last().has(k))result.put(k,s.last().opt(k))
 fun sum(key:String,read:(JSONObject)->Double?){val values=s.map(read);if(values.all{it!=null})result.put(key,values.filterNotNull().sum())}
 sum("mileageKm",::tripDistance);sum("durationMinutes",::tripDuration);sum("totalPowerConsumption"){it.number("totalPowerConsumption")}
 val km=result.number("mileageKm");val minutes=result.number("durationMinutes");val energy=result.number("totalPowerConsumption")
 if(km!=null&&km>0&&energy!=null)result.put("tripEnergyConsumption",energy/km*100)
 if(km!=null&&minutes!=null&&minutes>0)result.put("avgSpeed",km/minutes*60)
 if(s.all{it.number("maxSpeed")!=null})result.put("maxSpeed",s.maxOf{it.number("maxSpeed")!!})
 result.put("elapsedMinutes",(combinedTripTime(s.last(),true)!!-combinedTripTime(s.first())!!)/60000.0)
 result.put("stopMinutes",s.zipWithNext().sumOf{(combinedTripTime(it.second)!!-combinedTripTime(it.first,true)!!)/60000.0})
 return result
}

@Composable internal fun CombinedTripsPanel(api:Api,carId:Any,rows:List<JSONObject>):Set<String>{
 val key="combined-trips:"+api.localScope(carId);val scope=rememberCoroutineScope()
 var archive by remember(key){mutableStateOf(JSONObject())};var loaded by remember(key){mutableStateOf(false)}
 var editor by remember(key){mutableStateOf<List<JSONObject>?>(null)};var chosen by remember(key){mutableStateOf(setOf<String>())}
 var detail by remember(key){mutableStateOf<JSONObject?>(null)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")}
 var dissolve by remember{mutableStateOf<String?>(null)}
 LaunchedEffect(key){archive=withContext(Dispatchers.IO){DeviceData.read(key)};loaded=true}
 val groups=archive.keys().asSequence().mapNotNull{archive.optJSONObject(it)}.toList().sortedByDescending{it.optLong("created")}
 val used=groups.flatMap{it.optJSONArray("trips")?.objects().orEmpty().mapNotNull(::combinedTripId)}.toSet()
 val available=rows.filter{combinedTripId(it)!=null&&combinedTripId(it) !in used}.distinctBy{combinedTripId(it)}.sortedBy{combinedTripTime(it)?:Long.MAX_VALUE}
 val suggestion=available.zipWithNext().firstOrNull{recommendCombinedTrips(it.first,it.second)}
 if(loaded){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("组合行程",style=UiType.label,modifier=Modifier.weight(1f));CinemaTonalButton({chosen=emptySet();editor=available},enabled=available.size>=2&&!busy){Icon(Icons.Outlined.Add,null,Modifier.size(18.dp));Text("多选组合")}}
  if(suggestion!=null)Panel{SectionTitle("继续同一次出发",Icons.Outlined.Route);Text("两段行程停留不超过 60 分钟、衔接位置相距 500 米以内。",style=UiType.metadata,color=muted);CinemaTextButton({chosen=setOfNotNull(combinedTripId(suggestion.first),combinedTripId(suggestion.second));editor=available}){Text("预览组合建议")}}
  groups.filter{group->group.optJSONArray("trips")?.objects().orEmpty().any{combinedTripId(it) in rows.mapNotNull(::combinedTripId)}}.forEach{group->val trips=group.optJSONArray("trips")?.objects().orEmpty();if(trips.size>=2)Panel{
   SectionTitle("${trips.size} 段 · 组合行程",Icons.Outlined.Route)
   val summary=combinedTripSummary(trips)
   Text(prettyTime(summary.safeText("tripStartTime")),style=UiType.metadata,color=muted)
   Text(privateAddress(summary.safeText("startLocation",summary.safeText("startAddress","出发地")))+" → "+privateAddress(summary.safeText("endLocation",summary.safeText("endAddress","目的地"))),style=UiType.label)
   Text(numberText(tripDistance(summary))+" km · 驾驶 "+tripDurationText(summary)+" · 停留 "+numberText(summary.number("stopMinutes"))+" 分钟",style=UiType.metadata,color=muted)
   CinemaTextButton({detail=group}){Text("展开出行时间线")}
  }}
 }
 if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
 if(busy)FlowLoading(label="正在读取各段详情并保存组合…")
 editor?.let{options->FullscreenDataPage("组合行程",{if(!busy)editor=null}){
  Panel{SectionTitle("把短暂停留串成一次出发",Icons.Outlined.Route);Text("仅组合当前已加载的记录；需要更多行程时先翻页。组合保存在本机，不改变原始记录和统计。",style=UiType.metadata,color=muted)}
  options.forEach{trip->val id=combinedTripId(trip)?:return@forEach;Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Checkbox(id in chosen,{if(!busy)chosen=if(it)chosen+id else chosen-id},enabled=!busy);Box(Modifier.weight(1f)){TripTimelineCard(trip,false){if(!busy)chosen=if(id in chosen)chosen-id else chosen+id}}}}
  val selected=options.filter{combinedTripId(it) in chosen}
  val preview=runCatching{val indices=options.indices.filter{combinedTripId(options[it]) in chosen};require(indices.size>=2&&indices.last()-indices.first()+1==indices.size){"请选择连续的行程，避免遗漏中间路段"};combinedTripSummary(selected)}
  preview.getOrNull()?.let{Panel{Text("${selected.size} 段 · "+numberText(tripDistance(it))+" km",style=UiType.label);Text("全程 "+numberText(it.number("elapsedMinutes"))+" 分钟 · 停留 "+numberText(it.number("stopMinutes"))+" 分钟",style=UiType.metadata,color=muted)}}
  if(chosen.size>=2&&preview.isFailure)Text(preview.exceptionOrNull()?.message?:"无法组合",color=MaterialTheme.colorScheme.error)
  if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
  CinemaButton({busy=true;error="";scope.launch{try{
   val full=orderedCombinedTrips(selected).map{row->api.call("/car/trip/getDetail",JSONObject().put("tripId",combinedTripId(row))).optJSONObject("data")?.let{value->JSONObject(row.toString()).apply{value.keys().forEach{k->put(k,value.get(k))}}}?:error("行程详情读取失败")}
   orderedCombinedTrips(full)
   val id=java.util.UUID.randomUUID().toString();val group=JSONObject().put("id",id).put("created",System.currentTimeMillis()).put("trips",JSONArray(full))
   archive=withContext(Dispatchers.IO){synchronized(DeviceData){val next=DeviceData.read(key);val existing=next.keys().asSequence().flatMap{next.optJSONObject(it)?.optJSONArray("trips")?.objects().orEmpty().asSequence()}.mapNotNull(::combinedTripId).toSet();check(full.none{combinedTripId(it) in existing}){"已有行程被组合，请重新打开后选择"};next.put(id,group);DeviceData.write(key,next);JSONObject(next.toString())}}
   editor=null;detail=group
  }catch(e:CancellationException){throw e}catch(e:Exception){error=e.message?:"组合保存失败，请重试"}finally{busy=false}}},Modifier.fillMaxWidth(),enabled=preview.isSuccess&&!busy){Text(if(busy)"正在保存…" else "确认组合 ${chosen.size} 段行程")}
 }}
 detail?.let{group->val trips=group.getJSONArray("trips").objects();val summary=combinedTripSummary(trips);var segment by remember(group){mutableStateOf<JSONObject?>(null)};var share by remember(group){mutableStateOf(false)}
  FullscreenDataPage("组合行程",{detail=null},action={QuietIconButton(Icons.Outlined.IosShare,"分享组合行程",{share=true})}){
   Panel{SectionTitle("一次完整的出发",Icons.Outlined.Route);Text(numberText(tripDistance(summary))+" km",style=UiType.label);Text("驾驶 "+tripDurationText(summary)+" · 全程 "+numberText(summary.number("elapsedMinutes"))+" 分钟",style=UiType.metadata,color=muted);Text("总耗电 "+numberText(summary.number("totalPowerConsumption"))+" kWh · 平均 "+numberText(summary.number("tripEnergyConsumption"))+" kWh/100km",style=UiType.metadata,color=muted)}
   trips.forEachIndexed{i,trip->if(i>0)Panel{SectionTitle("中途停留",Icons.Outlined.Schedule);Text(numberText((combinedTripTime(trip)!!-combinedTripTime(trips[i-1],true)!!)/60000.0)+" 分钟",style=UiType.label)};TripTimelineCard(trip,false){segment=trip}}
   Text("各段地图和洞察可点击查看；缺失路段不补画。费用和报告仍按原始记录统计，不重复计入。",style=UiType.metadata,color=muted)
   CinemaTextButton({dissolve=group.getString("id")}){Text("解除组合 · 保留所有原始行程")}
  }
  segment?.let{TripDetailPage(api,it){segment=null}}
  if(share)TripSharePreview(summary,null,posterTheme(LocalPalette.current)){share=false}
 }
 dissolve?.let{id->AlertDialog(onDismissRequest={dissolve=null},title={Text("解除组合？")},text={Text("原始行程、手记和统计数据都会保留。")},confirmButton={TextButton({scope.launch{try{archive=withContext(Dispatchers.IO){synchronized(DeviceData){val next=DeviceData.read(key);next.remove(id);DeviceData.write(key,next);JSONObject(next.toString())}};detail=null;dissolve=null}catch(e:Exception){error="解除失败，请重试"}}}){Text("解除组合")}},dismissButton={TextButton({dissolve=null}){Text("取消")}})}
 return used
}
