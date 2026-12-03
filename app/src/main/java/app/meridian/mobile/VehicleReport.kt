package app.meridian.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

private data class ReportRead(val root: JSONObject?, val trend: JSONObject?, val days: Map<LocalDate, ReportDrivingDay>,val months:Map<YearMonth,JSONObject> = emptyMap())
private val reportStateCache=object:LinkedHashMap<String,ReportState>(8,.75f,true){
 override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,ReportState>?)=size>8
}
private data class ReportState(
 val active: ReportRead? = null, val matching: ReportRead? = null, val previous: ReportRead? = null,
 val monthDetails: JSONObject? = null,
 val loading: Boolean = true, val partial: Boolean = false
)

@Composable
internal fun VehicleReport(
 api: Api, carId: Any, kind: String, anchor: LocalDate, refresh: Int = 0,
 shareRequest: Int = 0, onShareConsumed: () -> Unit = {},
 onRefreshState: (Boolean, Long) -> Unit = { _, _ -> },
 onDay: ((LocalDate) -> Unit)? = null, onMonth: ((YearMonth) -> Unit)? = null,
 initialDaily: JSONArray? = null, onDate: ((LocalDate) -> Unit)? = null
) {
 val today = LocalDate.now()
 val window = vehicleReportWindow(kind, anchor, today)
 var chooseDate by remember(kind){mutableStateOf(false)}
 if(chooseDate&&onDate!=null)FlowDatePicker(anchor,{chooseDate=false}){onDate(it);chooseDate=false}
 var alternate by remember(kind) { mutableStateOf(false) }
 val comparison = vehicleReportComparison(kind, window, today, alternate)
 val previousName = when(kind) {
  "day" -> if(alternate) "上周同日" else "昨天"
  "week" -> "上周"
  "month" -> if(alternate) "去年同月" else "上月"
  else -> "去年"
 }
 val title = when(kind) { "day" -> "每日用车报告"; "week" -> "周度用车报告"; "month" -> "月度用车报告"; else -> "年度用车报告" }
 val windowKey=listOf(api.base,api.accountScope,carId,window).toString()
 val stateKey=listOf(windowKey,comparison).toString()
 var state by remember(stateKey) { mutableStateOf(reportStateCache[stateKey]?:ReportState(active=reportStateCache[windowKey]?.active)) }
 var ledger by remember(api.base,api.accountScope,carId) { mutableStateOf(emptyList<JSONObject>()) }
 val ledgerRevision=DeviceData.revision
 LaunchedEffect(api.base,api.accountScope,carId,ledgerRevision){ledger=withContext(Dispatchers.IO){DeviceData.read("ledger:"+api.localScope(carId)).optJSONArray("entries")?.objects().orEmpty()}}
 var retry by remember { mutableIntStateOf(0) }
 val initialRefresh = remember(api.base,api.accountScope,carId,window,comparison) { refresh }
 LaunchedEffect(api.base,api.accountScope,carId,window,comparison,refresh,retry) {
  state = state.copy(loading = true, partial = false)
  val force = refresh != initialRefresh || retry != 0
  var partial = false
  suspend fun read(path: String, body: JSONObject): JSONObject? {
   val cached = api.memoryRead(path,body)?.optJSONObject("data")
   if(!force && freshPageRead(cached))return cached
   return try {
    val response=api.call(path,body)
    val data=response.optJSONObject("data")
    if(response.optBoolean("_meridianOffline")||data?.optBoolean("_meridianOffline")==true)partial=true
    data?:cached.also{partial=true}
   }
   catch(e: CancellationException) { throw e }
   catch(_: Exception) { partial = true; cached }
  }
  supervisorScope {
   launch {
    ledger=withContext(Dispatchers.IO) {
     DeviceData.read("ledger:"+api.localScope(carId)).optJSONArray("entries")?.objects().orEmpty()
    }
   }
   val windows = listOfNotNull(window,comparison?.current,comparison?.previous).distinct()
   val roots = windows.associateWith { range -> async {
    read("/statistics/energy-overview",JSONObject().put("carId",carId).put("startDate",range.start.toString()).put("endDate",range.end.toString()))
   } }
   val trends = listOfNotNull(window,comparison?.previous).distinct().associateWith { range -> async {
    if(kind=="year")null else read("/dashboard/getTrendData",JSONObject().put("carId",carId).put("days",range.days).put("statDate",range.end.toString()))
   } }
   val monthTasks = async {
    val all = windows.flatMap(::reportMonths).distinct().sortedDescending()
    buildMap<YearMonth,JSONObject> {
     for(batch in all.chunked(3)) {
      val values = coroutineScope { batch.map { month -> async {
       month to read("/trip-month-stats/get",monthlyReportRequest(carId,month))
      } }.awaitAll() }
      for((month,data) in values) if(data!=null)put(month,data)
      val loadedDays=entries.flatMap{(month,data)->reportDrivingDays(data,month).entries}.associate{it.toPair()}
      state=state.copy(active=state.active?.copy(days=state.active!!.days+loadedDays,months=toMap()),matching=state.matching?.copy(days=loadedDays,months=toMap()),previous=state.previous?.copy(days=loadedDays,months=toMap()))
     }
    }
   }
   val root = roots.getValue(window).await()?:state.active?.root
   state = state.copy(active = state.active?.copy(root=root)?:ReportRead(root,null,emptyMap()))
   val trend = trends[window]?.await()?:state.active?.trend
   state = state.copy(active = state.active?.copy(root=root,trend=trend)?:ReportRead(root,trend,emptyMap()))
   state=state.copy(
    matching=comparison?.current?.let{ReportRead(roots.getValue(it).await(),null,state.matching?.days.orEmpty())},
    previous=comparison?.previous?.let{ReportRead(roots.getValue(it).await(),trends[it]?.await(),state.previous?.days.orEmpty())}
   )
   val loadedMonths = monthTasks.await()
   val months = state.active?.months.orEmpty()+loadedMonths
   val days = months.flatMap { (month,data) -> reportDrivingDays(data,month).entries }.associate { it.toPair() }
   suspend fun result(range: ReportWindow):ReportRead {
    val prior=when(range){window->state.active;comparison?.current->state.matching;comparison?.previous->state.previous;else->null}
    return ReportRead(roots.getValue(range).await()?:prior?.root,trends[range]?.await()?:prior?.trend,days,months)
   }
   state = ReportState(result(window),comparison?.current?.let { result(it) },comparison?.previous?.let { result(it) },months[YearMonth.from(window.start)].takeIf { kind=="month" },false,partial)
   reportStateCache[stateKey]=state
   reportStateCache[windowKey]=ReportState(active=state.active)
  }
 }
 SideEffect { onRefreshState(state.loading,responseSyncTime(state.active?.root)) }
 val active = state.active
 val metrics = reportPeriodMetrics(active?.root)
 val matching = reportPeriodMetrics(state.matching?.root)
 val previous = reportPeriodMetrics(state.previous?.root)
 val mix = reportPeriodDrivingMix(active?.days.orEmpty(),window,metrics["里程"]?.raw,active?.months.orEmpty())
 val matchingMix = comparison?.let { reportPeriodDrivingMix(state.matching?.days.orEmpty(),it.current,matching["里程"]?.raw,state.matching?.months.orEmpty()) }
 val previousMix = comparison?.let { reportPeriodDrivingMix(state.previous?.days.orEmpty(),it.previous,previous["里程"]?.raw,state.previous?.months.orEmpty()) }
 fun expenses(range: ReportWindow): List<JSONObject> =
  ledgerRows(ledger,LedgerPeriod(kind,range.start,range.end))
 fun amount(range: ReportWindow): Double? = expenses(range).takeIf { it.isNotEmpty() }?.let{reportExpenses(it).totalCents/100.0}
 val spend = amount(window)
 val mileage=metrics["里程"]?.raw?.takeIf{it.isFinite()&&it>0}
 val costPerKm=if(spend!=null&&mileage!=null)spend/mileage else null
 val calendarValues=active?.days.orEmpty().mapNotNull{(date,row)->row.total?.let{date to it}}.toMap()+
  chartSamples((active?.trend?.optJSONObject("drivingTrend")?:active?.trend)?.optJSONArray("mileageStats")?:JSONArray(),"mileage",.001)
   .mapNotNull{sample->chartDate(sample.label)?.let{it to sample.value}}.toMap()

 Panel {
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle(title,Icons.Outlined.Insights)}
   if(onDate!=null)ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.DateRange,"选择报告日期"){chooseDate=true}))
  }
  Text(window.label + if(window.end == today) " · 截至当前" else "",style=UiType.metadata,color=muted)
  if(state.loading&&metrics.isNotEmpty())Text("正在更新，现有内容仍可查看",style=UiType.metadata,color=muted)
  val covered=calendarValues.keys.count{it in window}
  Text("日历已返回 $covered / ${window.days} 天 · — 表示未返回，0 表示已确认无里程",style=UiType.metadata,color=muted)
  ReportMetricGuide()
  if(metrics.isNotEmpty()){
   val main = listOf("里程","行程","驾驶时长","平均能耗","行驶耗电","用车天数")
   val priority = when(kind){
    "week" -> listOf("里程","用车天数","平均能耗","驾驶时长")
    "month","year" -> listOf("里程","用车天数","平均能耗","行驶耗电")
    else -> main.take(4)
   }
   val ordered = (priority+main).distinct().mapNotNull { label -> metrics[label]?.let { label to it } }.take(4)
   HomeMetricTiles(ordered.map { (label,row) -> HomeMetricValue(label,row.value,row.unit,"") })
  }else if(initialDaily!=null&&initialDaily.length()>0)HomeMetricTiles(initialDaily.objects().map{dailyBriefMetric(it,window.end==today)}.take(4))
  else if(state.loading)FlowLoading(label="正在读取用车报告…")
  else Text("该周期暂无统计指标",style=UiType.metadata,color=muted)
 }
 Panel {
  SectionTitle("周期对比",Icons.AutoMirrored.Outlined.CompareArrows)
  if(kind=="day"||kind=="month")StatisticsInlineTabs(
   if(kind=="day")listOf("default" to "昨天","other" to "上周同日")else listOf("default" to "上月","other" to "去年同月"),
   if(alternate)"other"else"default",{alternate=it=="other"},Modifier.fillMaxWidth(),true
  )
  if(comparison==null)Text("当天尚未结束，服务端按整日提供数据，暂不做同期对比。",style=UiType.metadata,color=muted)
  else {
   Text("${comparison.current.label} 对比 $previousName · ${comparison.previous.label}",style=UiType.metadata,color=muted)
   val rows = listOf("里程","平均能耗","行驶耗电","行程").mapNotNull { key ->
    val now = matching[key] ?: return@mapNotNull null
    val before = previous[key]?.takeIf { it.unit==now.unit }
    comparisonRow(key,now.raw,before?.raw,now.unit)
   } + listOfNotNull(
    comparisonRow("智驾里程占比",matchingMix?.percent,previousMix?.percent,"%",points=true),
    comparisonRow("已记支出",amount(comparison.current),amount(comparison.previous),"元")
   )
   if(rows.isNotEmpty())rows.forEachIndexed{i,row->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1f)){
      Text(row.label,style=UiType.label,color=ink)
      Text(row.detail,style=UiType.metadata,color=muted)
     }
     Text("${row.value} ${row.unit}",style=UiType.label,color=ink,fontWeight=FontWeight.SemiBold)
    }
    if(i<rows.lastIndex)HorizontalDivider(color=glassEdge)
   }else Text(if(state.loading)"正在读取可比日期…"else"暂无可比数据",style=UiType.metadata,color=muted)
  }
 }
 ReportDrivingPanel(mix,state.loading)
 ReportCalendar(kind,window,calendarValues,onDay,
  costs=expenses(window).groupBy{java.time.LocalDate.parse(it.safeText("date"))}.mapValues{(_,rows)->reportExpenses(rows).totalCents/100.0},
  assisted=active?.days.orEmpty().mapNotNull{(date,row)->(row.assisted?:0.0.takeIf{row.total==0.0})?.let{date to it}}.toMap())
 if(onDay!=null||onMonth!=null)ReportTrendPanel(kind,window,comparison,active,state.previous,onDay,onMonth,::amount)
 if(spend!=null){
  Panel {
   SectionTitle("用车总费用",Icons.Outlined.AccountBalanceWallet)
   Text("¥ ${numberText(spend,2)}",fontSize=28.sp,fontWeight=FontWeight.SemiBold,color=ink)
   if(costPerKm!=null)Text("每公里已记费用 · ¥ ${numberText(costPerKm,2)} / km",style=UiType.label,color=accent)
   StatisticsRows(costCategoryTotals(expenses(window)).filter{it.cents>0}.map{StatisticsTableRow(it.label,numberText(it.cents/100.0,2),"元")})
   Text(reportExpenses(expenses(window)).note,style=UiType.metadata,color=muted)
   Text("与账本同口径；自动充电费为估算，不代表实际支付。",style=UiType.metadata,color=muted)
  }
 }
 if(kind=="week"||kind=="month")ReportRouteComparison(api,carId,comparison,state.matching?.root,state.previous?.root)
 if(kind=="year")AnnualReportHighlights(active?.root)
 state.monthDetails?.let{details->
  PeriodInsight(api,carId,"MONTH_REPORT",YearMonth.from(window.start).format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM")),
    listOf(details.opt("monthMileage"),details.opt("totalEnergyConsumption"),details.opt("avgEnergyConsumption"),details.opt("periodComparison")?.toString()))
  MonthlyReportContent(details,showOverview=false)
 }
 if(state.partial)Panel {
  Text("部分数据来自缓存或暂不可用，现有内容仍可查看。",style=UiType.metadata,color=muted)
  CinemaTextButton({retry++},enabled=!state.loading){Text("重试读取")}
 }
 if(active?.root!=null||mix.assisted!=null||spend!=null){
  val items=JSONArray()
  fun add(label:String,value:Any,unit:String){
   items.put(JSONObject().put("label",label).put("value",value).put("unit",unit).put("scope","period"))
  }
  metrics.forEach{(label,row)->add(label,row.value,row.unit)}
  mix.assisted?.let{add("智驾里程",it,"km")}
  mix.percent?.let{add("智驾里程占比",it,"%")}
  spend?.let{add("已记支出",numberText(it,2),"元")}
  costPerKm?.let{add("每公里已记费用",numberText(it,2),"元/km")}
  val scoped=JSONObject().put("_meridianVehicleReport",true).put("periodDashboard",JSONObject().put("metricGroups",JSONArray()
   .put(JSONObject().put("key","overview").put("title","报告概览").put("items",items))))
  scoped.put("_meridianExpenseNote",reportExpenses(expenses(window)).note+"；按本机账本记录，未记账费用不包含。")
  scoped.put("_meridianCoverageNote","日历已返回 ${calendarValues.keys.count{it in window}} / ${window.days} 天；图表仅展示有数据的日期。"+if(!mix.complete&&mix.assisted!=null)" 智驾公里数为已返回记录合计，暂不计算全周期占比。"else "")
  val exportCharts=reportExportCharts(kind,window,active?.days.orEmpty(),::amount,active?.months.orEmpty())
  StatisticsShare(scoped,active?.trend,window.days,"overview",shareRequest,onShareConsumed,title,window.label,exportCharts)
 }else if(!state.loading&&shareRequest!=0){
  LaunchedEffect(shareRequest){onShareConsumed()}
  Text("暂无可分享的报告数据",style=UiType.metadata,color=muted)
 }
}

private fun comparisonRow(label: String, current: Double?, previous: Double?, unit: String, points: Boolean = false): StatisticsTableRow? {
 if(current == null)return null
 val detail = if(previous == null)"上期暂无可比数据" else {
  val delta = current - previous
  val sign = if(delta > 0) "+" else ""
  "上期 ${numberText(previous)} $unit · ${sign}${numberText(delta)} ${if(points)"个百分点"else unit}"
 }
 return StatisticsTableRow(label,numberText(current),unit,detail,current)
}

@Composable private fun ReportDrivingPanel(mix: ReportDrivingMix, loading: Boolean) {
 Panel {
  SectionTitle("智驾里程与占比",Icons.Outlined.AutoMode)
  val assisted = mix.assisted
  val total = mix.total
  if(assisted==null)Text(if(loading)"正在读取按日智驾数据…"else"该周期未返回可用的智驾里程",style=UiType.metadata,color=muted)
  else {
   Text("${numberText(assisted)} km${total?.let { " / ${numberText(it)} km" }.orEmpty()}",fontSize=26.sp,fontWeight=FontWeight.SemiBold,color=ink)
   val percent=mix.percent
   Text(if(percent!=null)"智驾里程占比 ${numberText(percent)}%"else if(total==0.0)"无行驶里程"else"已统计智驾里程 · 数据未齐，暂不计算全周期占比",style=UiType.label,color=muted)
   if(total!=null&&total>0){
    val parts=listOf(Triple("智驾",assisted,accent),Triple("人工",mix.human?:0.0,muted),Triple("未分类",mix.unclassified?:0.0,glassEdge))
    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)).background(softWash)){
     for((_,distance,color) in parts)if(distance>0)Box(Modifier.weight(distance.toFloat()).fillMaxHeight().background(color))
    }
    Text(parts.filter { it.second>0 }.joinToString(" · "){"${it.first} ${numberText(it.second)} km"},style=UiType.metadata,color=muted)
   }
  }
 }
}


private data class ReportPlotPoint(val date: LocalDate, val current: Double?, val previous: Double?)

@Composable
private fun ReportTrendPanel(
 kind: String, window: ReportWindow, comparison: ReportComparison?, active: ReportRead?, previous: ReportRead?,
 onDay: ((LocalDate) -> Unit)?, onMonth: ((YearMonth) -> Unit)?, amount: (ReportWindow) -> Double?
) {
 if(kind=="day")return
 var mode by remember(kind){mutableStateOf("里程")}
 var selected by remember(window,mode){mutableIntStateOf(if(kind=="year")reportMonths(window).lastIndex else window.days-1)}
 val options=if(kind=="year")listOf("里程","智驾里程","已记支出")else listOf("里程","平均能耗","智驾里程")
 val selectedColor=accent
 val priorColor=muted.copy(alpha=.38f)
 fun values(read: ReportRead?): Map<LocalDate,Double> {
  if(read==null)return emptyMap()
  val trend=read.trend?.optJSONObject("drivingTrend")?:read.trend
  val field=if(mode=="平均能耗")"energyTrend"else"mileageStats"
  val key=if(mode=="平均能耗")"energyConsumption"else"mileage"
  val points=chartSamples(trend?.optJSONArray(field)?:JSONArray(),key,if(mode=="里程") .001 else 1.0)
   .mapNotNull { sample -> chartDate(sample.label)?.let { it to sample.value } }.toMap()
  return when(mode){
   "平均能耗"->points
   "智驾里程"->read.days.mapNotNull{(date,row)->row.assisted?.let{date to it}}.toMap()
   else->read.days.mapNotNull{(date,row)->row.total?.let{date to it}}.toMap()+points
  }
 }
 val currentValues=values(active)
 val previousValues=values(previous)
 val currentRange=comparison?.current
 val pastRange=comparison?.previous
 val dates=if(kind=="year")reportMonths(window).map{it.atDay(1)} else (0 until if(kind=="week")7 else window.days).map{window.start.plusDays(it.toLong())}
 fun monthValue(date:LocalDate,range:ReportWindow?,values:Map<LocalDate,Double>,read:ReportRead?):Double?{
  if(range==null)return null
  val month=YearMonth.from(date)
  val start=maxOf(date,range.start)
  val end=minOf(month.atEndOfMonth(),range.end)
  if(start>end)return null
  if(mode=="已记支出")return amount(ReportWindow(start,end))
  val days=generateSequence(start){it.plusDays(1)}.takeWhile{it<=end}.toList()
  return reportMonthDistance(ReportWindow(start,end),read?.months?.get(month),mode=="智驾里程")?:completeReportSum(days.map{values[it]})
 }
 val points=dates.mapIndexed{i,date->
  val prior=pastRange?.let { if(kind=="year")it.start.plusMonths(i.toLong()) else it.start.plusDays(i.toLong()) }
  val matched=currentRange!=null&&date in currentRange
  ReportPlotPoint(date,
   if(kind=="year")monthValue(date,window,currentValues,active)else currentValues[date],
   if(prior==null||!matched)null else if(kind=="year"&&minOf(YearMonth.from(date).atEndOfMonth(),window.end)>currentRange.end)null
   else if(kind=="year")monthValue(prior,pastRange,previousValues,previous) else prior.takeIf{it in pastRange}?.let{previousValues[it]}
  )
 }
 val unit=when(mode){"平均能耗"->"Wh/km";"已记支出"->"元";else->"km"}
 val peak=points.maxOfOrNull{maxOf(it.current?:0.0,it.previous?:0.0)}?.coerceAtLeast(1.0)?:1.0
 val point=points[selected.coerceIn(points.indices)]
 Panel {
  SectionTitle(if(kind=="year")"12 个月走势"else if(kind=="week")"周一到周日"else"每日用车趋势",Icons.Outlined.BarChart)
  StatisticsInlineTabs(options.map{it to it},mode,{mode=it},Modifier.fillMaxWidth(),true)
  Text("本期实色 · 对比期浅色 · 缺数据留空",style=UiType.metadata,color=muted)
  Text("${point.date} · 本期 ${numberText(point.current)} $unit · 对比期 ${numberText(point.previous)} $unit",style=UiType.label,color=ink)
  BoxWithConstraints(Modifier.fillMaxWidth()){
  val columnWidth=maxOf(44.dp,maxWidth/points.size)
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(Int.MAX_VALUE)),horizontalArrangement=Arrangement.spacedBy(2.dp)){
   points.forEachIndexed{i,p->
    Column(Modifier.width(columnWidth).semantics{contentDescription="${p.date}，本期 ${numberText(p.current)} $unit，对比期 ${numberText(p.previous)} $unit"}.clip(RoundedCornerShape(6.dp)).clickable { selected=i }
     .background(if(selected==i)softWash else androidx.compose.ui.graphics.Color.Transparent),
     horizontalAlignment=Alignment.CenterHorizontally){
     Row(Modifier.height(94.dp).fillMaxWidth().padding(horizontal=2.dp),horizontalArrangement=Arrangement.spacedBy(2.dp),verticalAlignment=Alignment.Bottom){
      listOf(p.previous to priorColor,p.current to selectedColor).forEach{(value,color)->
       Box(Modifier.weight(1f).height(if(value==null)0.dp else (94*value.coerceAtLeast(0.0)/peak).coerceAtLeast(2.0).dp).background(color,RoundedCornerShape(3.dp)))
      }
     }
     val label=when(kind){"year"->p.date.monthValue.toString();"week"->"一二三四五六日"[i].toString();else->if(i%5==0||selected==i)p.date.dayOfMonth.toString()else" "}
     Text(label,fontSize=11.sp,color=muted,maxLines=2)
    }
   }
  }
  }
  if(points.size>7)Text("左右滑动图表，点选日期查看数据",style=UiType.metadata,color=muted)
  if(kind=="year"&&onMonth!=null)CinemaTextButton({onMonth(YearMonth.from(point.date))}){Text("查看 ${point.date.monthValue} 月报告")}
  else if(onDay!=null)CinemaTextButton({onDay(point.date)},enabled=point.date in window){Text("查看 ${point.date.monthValue} 月 ${point.date.dayOfMonth} 日报告")}
  if(kind=="week"&&mode=="里程"){
   val weekdays=points.take(5).mapNotNull{it.current}
   val weekend=points.drop(5).mapNotNull{it.current}
   if(weekdays.size==minOf(5,window.days))Text("工作日 ${numberText(weekdays.sum())} km"+if(weekend.size==2)" · 周末 ${numberText(weekend.sum())} km"else"",style=UiType.metadata,color=muted)
  }
 }
}


@Composable
private fun ReportRouteComparison(api: Api, carId: Any, comparison: ReportComparison?, current: JSONObject?, prior: JSONObject?) {
 if(comparison==null||current==null||prior==null)return
 fun routes(root:JSONObject)=root.optJSONObject("periodDashboard")?.optJSONArray("lists")?.objects().orEmpty()
  .filter{it.safeText("key")=="frequentRoutes"}.flatMap{it.optJSONArray("items")?.objects().orEmpty()}
 val previous=routes(prior).mapNotNull{row->energyRouteQuery(row)?.let{(it.start to it.end) to row}}.toMap()
 val matched=routes(current).mapNotNull{row->
  val route=energyRouteQuery(row)?:return@mapNotNull null
  val other=previous[route.start to route.end]?:return@mapNotNull null
  val a=statisticValueParts(row.safeText("value"),row.safeText("unit"))
  val b=statisticValueParts(other.safeText("value"),other.safeText("unit"))
  if(a.second.isBlank()||a.second!=b.second)return@mapNotNull null
  Triple(route,a,b)
 }.take(3)
 if(matched.isEmpty())return
 var open by remember(comparison){mutableStateOf<EnergyRelatedQuery?>(null)}
 Panel{
  SectionTitle("常走路线能耗对比",Icons.Outlined.Route)
  Text("同方向路线 · 使用上方对比日期",style=UiType.metadata,color=muted)
  for((route,a,b) in matched)Row(Modifier.fillMaxWidth().clickable{open=route}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
    Text(privateAddress(route.start)+" → "+privateAddress(route.end),style=UiType.label,color=ink,maxLines=2)
    Text("本期 ${a.first} · 对比期 ${b.first} ${a.second}",style=UiType.metadata,color=muted)
   }
   Icon(Icons.Outlined.ChevronRight,"查看关联行程",Modifier.size(18.dp),tint=muted)
  }
 }
 open?.let{EnergyRecordExplorer(api,carId,comparison.current.days,dateRange=comparison.current.start to comparison.current.end,query=it){open=null}}
}

@Composable
private fun AnnualReportHighlights(root: JSONObject?) {
 if(root==null)return
 val cityCount=root.optJSONObject("cityFootprint")?.number("periodCityCount")
 val periodRows=statisticsMetricGroups(root).filter{it.scope=="period"}.flatMap{metricTableRows(it.items,"period")}
 val highlights=periodRows.filter{it.label in listOf("最长单程","最长时长","最远行程")&&it.value !in listOf("—","-","")}
 if(cityCount==null&&highlights.isEmpty())return
 Panel{
  SectionTitle("年度远行与足迹",Icons.Outlined.TravelExplore)
  if(cityCount!=null)Text("到访 ${numberText(cityCount)} 座城市",fontSize=22.sp,fontWeight=FontWeight.SemiBold,color=ink)
  if(highlights.isNotEmpty())StatisticsRows(highlights)
 }
}
