package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import org.json.*
import java.math.BigDecimal

internal fun homeTariffMinute(value:String):Int?{
 if(value=="24:00")return 1440
 val match=Regex("^(\\d{2}):(\\d{2})$").matchEntire(value)?:return null
 val h=match.groupValues[1].toInt();val m=match.groupValues[2].toInt()
 return if(h in 0..23&&m in 0..59)h*60+m else null
}
internal fun validateHomeCharging(value:JSONObject):JSONObject{
 if(!value.optBoolean("enabled"))return JSONObject(value.toString()).put("enabled",false)
 require(value.number("latitude")?.let{it in -90.0..90.0}==true&&value.number("longitude")?.let{it in -180.0..180.0}==true){"请先从充电记录选择有效家充地点"}
 require(value.safeText("locationName").isNotBlank()){"请填写家充地点名称"}
 fun validPrice(raw:String)=raw.toBigDecimalOrNull()?.let{it>BigDecimal.ZERO&&it<=BigDecimal("100")&&it.stripTrailingZeros().scale()<=2}==true
 if(value.safeText("pricingMode")=="FIXED")require(validPrice(value.safeText("fixedPrice"))){"固定电价需大于0，最多两位小数"}
 else{
  val rows=value.optJSONArray("tariffPeriods")?.objects().orEmpty()
  require(rows.isNotEmpty()){"请设置峰谷时段"}
  val segments=rows.map{row->
   require(row.safeText("type") in listOf("PEAK","FLAT","VALLEY")){"请选择峰、平或谷"}
   require(validPrice(row.safeText("price"))){"每个时段电价需大于0，最多两位小数"}
   val start=homeTariffMinute(row.safeText("startTime"))?:error("开始时间格式需为 HH:mm")
   val end=homeTariffMinute(row.safeText("endTime"))?:error("结束时间格式需为 HH:mm")
   require(start<end){"每段结束时间需晚于开始时间，跨日请拆为两段"};start to end
  }.sortedBy{it.first}
  require(segments.first().first==0&&segments.last().second==1440&&segments.zipWithNext().all{it.first.second==it.second.first}){"峰谷时段需完整覆盖00:00—24:00，不能重叠或留空"}
 }
 return JSONObject(value.toString())
}
@Composable internal fun HomeChargingSettings(api:Api,carId:Any?){
 val action=rememberServerAction();var settings by remember{mutableStateOf<JSONObject?>(null)};var form by remember{mutableStateOf(JSONObject())};var editing by remember{mutableStateOf(false)}
 var places by remember{mutableStateOf(emptyList<JSONObject>())};var page by remember{mutableIntStateOf(1)};var more by remember{mutableStateOf(false)};var picking by remember{mutableStateOf(false)}
 LaunchedEffect(Unit){action.run{settings=api.call("/user/settings").optJSONObject("data");form=JSONObject(settings?.optJSONObject("homeChargeCost")?.toString()?:"{}")}}
 fun set(key:String,value:Any){form=JSONObject(form.toString()).put(key,value)}
 fun loadPlaces(){if(carId!=null)action.run{
  val result=api.call("/car/charge/history",JSONObject().put("carId",carId).put("pageNum",page).put("pageSize",50));val data=result.optJSONObject("data")
  val rows=(data?.optJSONArray("list")?:data?.optJSONArray("records")?:result.optJSONArray("data"))?.objects().orEmpty()
  places=(if(page==1)emptyList()else places)+rows.filter{it.number("latitude")!=null&&it.number("longitude")!=null&&it.optInt("sessionState")==1}
  more=hasMoreTripRecords(result,rows.size,page*50,50)
 }}
 Panel{
  SectionTitle("后端家充自动计费",Icons.Outlined.Home)
  Text(if(settings==null)"读取后端设置后可配置"else if(form.optBoolean("enabled"))"已开启 · "+privateAddress(form.safeText("locationName"))else"未开启",style=UiType.label,color=ink)
  Text("在家充地点附近按固定或峰谷电价自动计费；由后端执行，手动费用保留。需 v1.2.2+。",style=UiType.metadata,color=muted)
  CinemaOutlineButton({editing=true},enabled=settings!=null&&!action.busy){Text("配置家充规则")}
  ServerNotice(action)
 }
 if(editing)FlowDetailPanel({if(!action.busy)editing=false},title={Text("家充自动计费")},body={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("启用自动计费",Modifier.weight(1f),style=UiType.label);Switch(form.optBoolean("enabled"),{set("enabled",it)})}
  if(form.optBoolean("enabled")){
   CinemaOutlineButton({page=1;places=emptyList();picking=true;loadPlaces()},enabled=carId!=null&&!action.busy){Icon(Icons.Outlined.Place,null,Modifier.size(18.dp));Text("从充电记录选择家充地点")}
   OutlinedTextField(if(PrivacyMode.enabled)privateAddress(form.safeText("locationName"))else form.safeText("locationName"),{set("locationName",it.take(120))},Modifier.fillMaxWidth(),label={Text("地点名称")},readOnly=PrivacyMode.enabled)
   Text("后端以所选坐标附近300米识别家充；显示名称受隐私模式保护。",style=UiType.metadata,color=muted)
   CompactSegments(listOf("FIXED" to "固定电价","TOU" to "峰谷电价"),form.safeText("pricingMode","FIXED"),{set("pricingMode",it);if(it=="TOU"&&form.optJSONArray("tariffPeriods")==null)set("tariffPeriods",JSONArray().put(JSONObject().put("type","VALLEY").put("startTime","00:00").put("endTime","08:00").put("price","")).put(JSONObject().put("type","FLAT").put("startTime","08:00").put("endTime","22:00").put("price","")).put(JSONObject().put("type","VALLEY").put("startTime","22:00").put("endTime","24:00").put("price","")))})
   if(form.safeText("pricingMode","FIXED")=="FIXED")OutlinedTextField(form.safeText("fixedPrice"),{set("fixedPrice",it.take(8))},Modifier.fillMaxWidth(),label={Text("固定电价 · 元/kWh")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
   else{
    val periods=form.optJSONArray("tariffPeriods")?.objects().orEmpty()
    fun period(index:Int,key:String,value:String){set("tariffPeriods",JSONArray(periods.mapIndexed{i,row->JSONObject(row.toString()).apply{if(i==index)put(key,value)}}))}
    periods.forEachIndexed{i,row->
     HorizontalDivider(color=glassEdge)
     Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("时段 ${i+1}",Modifier.weight(1f),style=UiType.label);ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.RemoveCircleOutline,"删除时段"){set("tariffPeriods",JSONArray(periods.filterIndexed{index,_->index!=i}))}))}
     CompactSegments(listOf("PEAK" to "峰","FLAT" to "平","VALLEY" to "谷"),row.safeText("type","FLAT"),{period(i,"type",it)})
     Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(row.safeText("startTime"),{period(i,"startTime",it.take(5))},Modifier.weight(1f),label={Text("开始 HH:mm")},singleLine=true);OutlinedTextField(row.safeText("endTime"),{period(i,"endTime",it.take(5))},Modifier.weight(1f),label={Text("结束 HH:mm")},singleLine=true)}
     OutlinedTextField(row.safeText("price"),{period(i,"price",it.take(8))},Modifier.fillMaxWidth(),label={Text("电价 · 元/kWh")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
    }
    if(periods.size<8)CinemaTextButton({set("tariffPeriods",JSONArray(periods+JSONObject().put("type","FLAT").put("startTime","").put("endTime","").put("price","")))}){Text("增加时段")}
   }
  }
  Text("关闭后保留地点和电价，后端不再展示历史自动家充费用；手动录入费用保留。",style=UiType.metadata,color=muted)
  ServerNotice(action)
 }},confirm={CinemaButton({action.run("家充规则已保存"){
  val value=validateHomeCharging(form.apply{if(!has("pricingMode"))put("pricingMode","FIXED")})
  api.call("/user/settings",JSONObject().put("homeChargeCost",value));settings=api.call("/user/settings").optJSONObject("data");form=JSONObject(settings?.optJSONObject("homeChargeCost")?.toString()?:value.toString());editing=false
 }},enabled=!action.busy){Text("保存至后端")}},dismiss={CinemaTextButton({editing=false},enabled=!action.busy){Text("取消")}})
 if(picking)FlowDetailPanel({picking=false},title={Text("选择家充地点")},body={Column{
  if(places.isEmpty())Text(if(action.busy)"正在读取充电地点…"else"当前已加载记录没有有效地点，可加载更多。",style=UiType.metadata,color=muted)
  places.distinctBy{it.safeText("latitude")+":"+it.safeText("longitude")}.forEach{record->
   Row(Modifier.fillMaxWidth().heightIn(min=48.dp).cardClick{set("latitude",record.number("latitude")!!);set("longitude",record.number("longitude")!!);set("locationName",record.safeText("locationName","家充地点"));picking=false}.padding(vertical=10.dp)){
    Text(privateAddress(record.safeText("locationName","充电地点")),Modifier.weight(1f),style=UiType.label,color=ink);Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp),tint=muted)
   }
  }
  if(more)CinemaTextButton({page++;loadPlaces()},enabled=!action.busy){Text("加载更多地点")}
  ServerNotice(action)
 }},confirm={CinemaTextButton({picking=false}){Text("完成")}})
}
