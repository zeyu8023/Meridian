package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*
import kotlin.math.*

@Composable private fun EnergyBars(chart:JSONObject,unit:String){
 val rows=remember(chart){(chart.optJSONArray("points")?:JSONArray()).objects().filter{it.number("value")!=null}};var selected by remember(chart){mutableIntStateOf(0)}
 val tint=accent;val track=glassEdge;val textColor=muted
 var table by remember(chart){mutableStateOf(false)}
 val inspect=LocalEnergyMetricInspect.current
 Panel{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(chart.safeText("title","分布趋势"),Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=ink);ToolbarActionStrip(listOf(ToolbarAction(if(table)Icons.Outlined.BarChart else Icons.Outlined.TableChart,if(table)"切换图表"else"切换数据表",active=table){table=!table}))}
  chart.safeText("subtitle").takeIf{it.isNotBlank()}?.let{Text(it,fontSize=11.sp,color=muted)}
  if(rows.isEmpty())Text("当前范围暂无数据",fontSize=12.sp,color=muted)else if(table){
   rows.forEachIndexed{i,row->
    Row(Modifier.fillMaxWidth().background(if(i==selected)accent.copy(alpha=.09f)else Color.Transparent)
     .cardClick{selected=i;table=false}.padding(horizontal=8.dp,vertical=12.dp),
     verticalAlignment=Alignment.CenterVertically){
     Text(row.safeText("label"),Modifier.weight(1f),style=UiType.label,color=ink)
     Text(numberText(row.number("value"))+" "+unit,style=UiType.label,color=ink)
     Icon(Icons.Outlined.ChevronRight,"在图表查看",Modifier.padding(start=5.dp).size(16.dp),tint=muted)
    }
    if(i<rows.lastIndex)HorizontalDivider(color=glassEdge)
   }
  }else{
   val row=rows[selected.coerceIn(rows.indices)]
   val index=selected.coerceIn(rows.indices)
   ChartReadout(row.safeText("label"),row.number("value"),unit,{selected=index-1},{selected=index+1},index>0,index<rows.lastIndex){
    if(inspect!=null)ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Info,"查看选中数据说明"){
     inspect(StatisticsTableRow(row.safeText("label"),numberText(row.number("value")),unit,row.safeText("description",row.safeText("hint"))))
    }))
   }
   row.number("extraValue")?.let{Text("关联行程 "+numberText(it)+" 次",fontSize=11.sp,color=muted)}
   val low=min(0.0,rows.minOf{it.number("value")?:0.0});val high=max(0.0,rows.maxOf{it.number("value")?:0.0}).coerceAtLeast(low+.001)
   Canvas(Modifier.fillMaxWidth().height(184.dp).semantics{contentDescription=chart.safeText("title")+"，"+row.safeText("label")+"，"+numberText(row.number("value"))+unit}.pointerInput(rows){detectTapGestures{p->selected=(p.x/size.width*rows.size).toInt().coerceIn(rows.indices)}}.pointerInput(rows){detectHorizontalDragGestures{change,_->change.consume();selected=(change.position.x/size.width*rows.size).toInt().coerceIn(rows.indices)}}){
    val plotHeight=size.height-26.dp.toPx()
    val slot=size.width/rows.size;val zero=(plotHeight*(1-(0-low)/(high-low))).toFloat();rows.forEachIndexed{i,item->val y=(plotHeight*(1-((item.number("value")?:0.0)-low)/(high-low))).toFloat();drawRoundRect(if(i==selected)tint else tint.copy(alpha=.25f),topLeft=androidx.compose.ui.geometry.Offset(slot*i+slot*.2f,min(zero,y)),size=androidx.compose.ui.geometry.Size(slot*.6f,abs(zero-y)),cornerRadius=androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))};drawLine(track,androidx.compose.ui.geometry.Offset(0f,zero),androidx.compose.ui.geometry.Offset(size.width,zero),1.dp.toPx())
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=textColor.toArgb();textSize=10.sp.toPx();textAlign=android.graphics.Paint.Align.CENTER}
    val step=maxOf(1,(rows.size+5)/6);rows.forEachIndexed{i,p->if(i%step==0||i==rows.lastIndex)drawContext.canvas.nativeCanvas.drawText(p.safeText("label").take(6),slot*(i+.5f),size.height-3.dp.toPx(),paint)}
   }
   if(rows.size>1)CinemaSlider(selected.toFloat(),{selected=it.roundToInt().coerceIn(rows.indices)},valueRange=0f..rows.lastIndex.toFloat())
  }
 }
}

@Composable fun EnergyAnalysis(root:JSONObject,trend:JSONObject?,api:Api,carId:Any,days:Int,dateRange:Pair<java.time.LocalDate,java.time.LocalDate>?=null){
 val end=dateRange?.second?:java.time.LocalDate.now()
 val range=dateRange?:(end.minusDays(days-1L) to end)
 var explorer by remember{mutableStateOf<String?>(null)}
 var moreContext by remember{mutableStateOf(false)}
 explorer?.let{initial->EnergyRecordExplorer(api,carId,days,initial,dateRange){explorer=null}}
 var relatedRange by remember(range){mutableStateOf<Pair<java.time.LocalDate,java.time.LocalDate>?>(range)}
 var related by remember{mutableStateOf<EnergyRelatedQuery?>(null)};var footprint by remember{mutableStateOf(false)};var inspected by remember{mutableStateOf<StatisticsTableRow?>(null)}
 related?.let{query->EnergyRecordExplorer(api,carId,days,dateRange=relatedRange,query=query,allTime=relatedRange==null){related=null}}
 if(footprint)FootprintOverlay(api,carId,days,dateRange){footprint=false}
 EnergyMetricInspector(inspected,trend,dateRange?.let{"${it.first} — ${it.second}"}?:"最近${days}天；累计指标以服务端口径为准"){inspected=null}
 val scope=rememberCoroutineScope();var detail by remember{mutableStateOf<JSONObject?>(null)};var busy by remember{mutableStateOf(false)};var issue by remember{mutableStateOf("")}
 fun openRoute(row:JSONObject,sourceRange:Pair<java.time.LocalDate,java.time.LocalDate>?=range){val query=energyRouteQuery(row);if(query!=null){relatedRange=sourceRange;related=query}else inspected=StatisticsTableRow(if(PrivacyMode.enabled)"路线数据"else row.safeText("title","路线数据"),row.safeText("value"),row.safeText("unit"),privateProse(row.safeText("meta"))+" · 服务端未返回可定位的路线起终点")}
 fun openTrip(row:JSONObject,window:String){val id=energyTripId(row);if(id==null){openRoute(row,energyRankingRange(window));return};if(busy)return;scope.launch{busy=true;issue="";try{detail=api.call("/car/trip/getDetail",JSONObject().put("tripId",id)).optJSONObject("data")?:throw IllegalStateException("未返回行程详情")}catch(e:Exception){if(e is CancellationException)throw e;issue=e.message?:"行程读取失败"}finally{busy=false}}}
 if(detail!=null)TripDetailPage(api,detail!!){detail=null}
 if(busy)FlowLoading(label="正在读取关联行程…")
 if(issue.isNotBlank())Text(issue,color=MaterialTheme.colorScheme.error,fontSize=12.sp)
 CompositionLocalProvider(LocalEnergyMetricInspect provides {row:StatisticsTableRow->inspected=row}){
 EnergyPerformanceCard(root,range)
 val dashboard=root.optJSONObject("periodDashboard")
 val charts=dashboard?.optJSONArray("charts")?.objects().orEmpty()
 val distribution=charts.firstOrNull{it.safeText("key")=="energyDistribution"}?:charts.firstOrNull{it.safeText("key")=="efficiencyDistribution"}
 EnergyDistributionPanel(distribution){explorer=it}
 charts.filter{it.safeText("key")=="energyStructure"}.forEach{chart->val values=chart.optJSONArray("points")?.objects()?.mapNotNull{p->p.number("value")?.let{p.safeText("label") to it}}.orEmpty();if(values.sumOf{it.second}>0)DonutCard(chart.safeText("title","耗电组成"),values,"%")}
 val t=trend?.optJSONObject("drivingTrend")?:trend;t?.optJSONArray("energyTrend")?.let{InteractiveTrend("每日能耗","Wh/km",chartSamples(it,"energyConsumption"),calendarRange=range)}
 root.optJSONObject("batteryHealth")?.let{EnergyBatteryHealth(it)}
 EnergyRankings(root,::openTrip)
 Text("出行节律",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=ink)
 charts.filter{it.safeText("key") in listOf("tripHour","tripWeekday","chargeHour")}.forEach{EnergyBars(it,"次")}
 Text("驾驶习惯与能效",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=ink)
 charts.firstOrNull{it.safeText("key")=="drivingTime"}?.let{chart->val values=chart.optJSONArray("points")?.objects()?.mapNotNull{p->p.number("value")?.let{p.safeText("label") to it}}.orEmpty();if(values.sumOf{it.second}>0)DonutCard(chart.safeText("title","驾驶时间画像"),values,"%")}
 charts.filter{it.safeText("key")=="tripDistanceEnergy"}.forEach{EnergyBars(it,it.safeText("unit"))}
 val routes=dashboard?.optJSONArray("lists")?.objects()?.filter{it.safeText("key")=="frequentRoutes"}?.flatMap{it.optJSONArray("items")?.objects().orEmpty()}.orEmpty()
 EnergyFrequentRoutes(routes){openRoute(it)}
 CinemaOutlineButton({moreContext=!moreContext},Modifier.fillMaxWidth()){
  Icon(if(moreContext)Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,Modifier.size(18.dp));Text(if(moreContext)"收起其他用车数据"else"其他用车数据 · 智驾与足迹")
 }
 if(moreContext){
  EnergyCoreOverview(root){inspected=it}
  AssistedDrivingPage(root){inspected=it}
  EnergyCityFootprint(root.optJSONObject("cityFootprint"),{footprint=true}){city->relatedRange=range;related=EnergyRelatedQuery("城市到访行程",city=city)}
 }
 }
}
