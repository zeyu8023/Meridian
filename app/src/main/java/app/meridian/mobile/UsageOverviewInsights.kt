package app.meridian.mobile
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*
import java.time.LocalDate

internal fun weekUsageMetrics(root:JSONObject):List<HomeMetricValue>{
 val groups=statisticsMetricGroups(root).filter{it.scope=="period"&&it.key in listOf("overview","trip","energy")}
 val rows=groups.flatMap{metricTableRows(it.items,"period")}
 val labels=listOf("统计期行程","统计期里程","统计期时长","平均能耗","平均电耗","平均速度")
 return labels.mapNotNull{label->rows.firstOrNull{it.label==label}}.distinctBy{if(it.label=="平均电耗")"平均能耗"else it.label}.map{row->HomeMetricValue(row.label.replace("统计期",""),row.value,row.unit,row.detail)}
}
internal fun weeklyMileageSamples(trend:JSONObject?,today:LocalDate):List<ChartSample>{
 val source=trend?.optJSONObject("drivingTrend")?:trend
 return chartSamples(source?.optJSONArray("mileageStats")?:JSONArray(),"mileage",.001).filter{sample->chartDate(sample.label)?.let{it>=today.minusDays(6)&&it<=today}==true}.sortedBy{chartDate(it.label)}
}

private data class InsightRead(val data:JSONObject?=null,val loading:Boolean=true,val failed:Boolean=false)

@Composable
internal fun UsageOverviewInsights(
 api:Api,carId:Any,refresh:Int,selectedRoot:JSONObject?,selectedTrend:JSONObject?,
 selectedRange:Pair<LocalDate,LocalDate>,selectedLoading:Boolean=false
){
 val today=LocalDate.now()
 val weekStart=today.minusDays(6)
 val range=weekStart to today
 val dayRequest=remember(carId,today){JSONObject().put("carId",carId).put("statDate",today.toString())}
 val weekRequest=remember(carId,range){JSONObject().put("carId",carId).put("startDate",weekStart.toString()).put("endDate",today.toString())}
 val weekTrendRequest=remember(carId,today){JSONObject().put("carId",carId).put("days",7).put("statDate",today.toString())}
 val day=insightRead(api,"/dashboard/get",dayRequest,refresh)
 val selectedIsWeek=selectedRange==range
 val week=if(selectedIsWeek)InsightRead(selectedRoot,selectedLoading)else insightRead(api,"/statistics/energy-overview",weekRequest,refresh)
 val trend=if(selectedIsWeek)InsightRead(selectedTrend,selectedLoading)else insightRead(api,"/dashboard/getTrendData",weekTrendRequest,refresh)
 var showDay by remember(carId){mutableStateOf(false)}
 val daily=day.data?.optJSONArray("dailyBrief")?:JSONArray()
 if(showDay)DailyTripsPage(api,carId,today,daily){showDay=false}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle("今日用车",Icons.Outlined.Today)}
   ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.ChevronRight,"查看今日全部行程"){showDay=true}))
  }
  Text(today.toString(),style=UiType.metadata,color=muted)
  if(daily.length()>0)HomeMetricTiles(daily.objects().map{dailyBriefMetric(it,true)}.take(4))
  InsightStatus(day.loading,day.failed,daily.length()==0,"今日简报")
 }
 var chartMode by remember{mutableStateOf("mileage")}
 val samples=weeklyMileageSamples(trend.data,today)
 val chart=trend.data?.optJSONObject("drivingTrend")?:trend.data
 Panel{
  SectionTitle("近7天表现",Icons.Outlined.DateRange)
  Text("$weekStart — $today",style=UiType.metadata,color=muted)
  val values=week.data?.let(::weekUsageMetrics).orEmpty()
  if(values.isNotEmpty())HomeMetricTiles(values.take(4))
  InsightStatus(week.loading,week.failed,values.isEmpty(),"近7天指标")
  if(samples.isNotEmpty())Text("已返回记录中有 ${samples.count{it.value>0}} 天行驶",style=UiType.metadata,color=muted)
  StatisticsInlineTabs(listOf("mileage" to "里程","duration" to "时长","energy" to "能耗"),chartMode,{chartMode=it},Modifier.fillMaxWidth(),true)
  when(chartMode){
   "duration"->WeeklyDurationTrend(api,carId,refresh,range,day)
   "energy"->{
    val energy=chartSamples(chart?.optJSONArray("energyTrend")?:JSONArray(),"energyConsumption").filter{sample->chartDate(sample.label)?.let{it in weekStart..today}==true}
    if(energy.isNotEmpty())InteractiveTrend("每日能耗","Wh/km",energy,framed=false,calendarRange=range)
    InsightStatus(trend.loading,trend.failed,energy.isEmpty(),"每日能耗")
   }
   else->{
    if(samples.isNotEmpty())InteractiveTrend("每日里程","km",samples,framed=false,calendarRange=range)
    InsightStatus(trend.loading,trend.failed,samples.isEmpty(),"每日里程")
   }
  }
 }
}

@Composable
private fun insightRead(api:Api,path:String,body:JSONObject,refresh:Int):InsightRead{
 val requestKey=body.toString()
 var result by remember(api.base,api.accountScope,path,requestKey){
  mutableStateOf(InsightRead(api.memoryRead(path,body)?.optJSONObject("data")))
 }
 val initialRefresh=remember(api.base,api.accountScope,path,requestKey){refresh}
 LaunchedEffect(api.base,api.accountScope,path,requestKey,refresh){
  if(refresh==initialRefresh&&freshPageRead(result.data)){
   result=result.copy(loading=false)
   return@LaunchedEffect
  }
  result=result.copy(loading=true,failed=false)
  try{
   val data=api.call(path,body).optJSONObject("data")
   result=InsightRead(data?:result.data,loading=false,failed=data==null)
  }catch(e:CancellationException){throw e}catch(_:Exception){
   result=result.copy(loading=false,failed=true)
  }
 }
 return result
}

@Composable
private fun InsightStatus(loading:Boolean,failed:Boolean,empty:Boolean,label:String){
 if(loading&&empty)FlowLoading(label="正在读取$label…")
 else if(failed)Text("$label 暂未更新 · 可下拉重试",style=UiType.metadata,color=MaterialTheme.colorScheme.error)
 else if(empty)Text("暂无$label",style=UiType.metadata,color=muted)
}

private fun briefDurationMinutes(data:JSONObject):Double?{
 val metric=data.optJSONArray("dailyBrief")?.objects()?.firstOrNull{
  val title=it.safeText("title",it.safeText("label"))
  title.contains("驾驶")||title.contains("时长")
 }?:return null
 val raw=metric.safeText("value").trim()
 val numeric=raw.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}
 if(numeric!=null)return when(metric.safeText("unit").lowercase()){
  "小时","时","h","hour","hours"->numeric*60
  "秒","s","second","seconds"->numeric/60
  "毫秒","ms"->numeric/60000
  "分钟","分","min","minute","minutes",""->numeric
  else->null
 }
 val parts=Regex("(\\d+(?:\\.\\d+)?)\\s*(小时|分钟|时|分|秒)").findAll(raw).toList()
 return parts.takeIf{it.isNotEmpty()}?.sumOf{
  val number=it.groupValues[1].toDouble()
  when(it.groupValues[2]){"小时","时"->number*60;"秒"->number/60;else->number}
 }
}

@Composable
private fun WeeklyDurationTrend(api:Api,carId:Any,refresh:Int,range:Pair<LocalDate,LocalDate>,today:InsightRead){
 var samples by remember(api.base,api.accountScope,carId,range){mutableStateOf(emptyList<ChartSample>())}
 var loading by remember{mutableStateOf(true)}
 var failed by remember{mutableStateOf(false)}
 LaunchedEffect(api.base,api.accountScope,carId,range,refresh){
  loading=true
  failed=false
  val points=samples.associateBy{it.label}.toMutableMap()
  try{
   for(batch in (0L..5L).chunked(3)){
    coroutineScope{
     batch.map{offset->async{
      val date=range.first.plusDays(offset).toString()
      val body=JSONObject().put("carId",carId).put("statDate",date)
      try{
       val cached=api.memoryRead("/dashboard/get",body)?.optJSONObject("data")
       val data=if(refresh==0&&freshPageRead(cached))cached else api.call("/dashboard/get",body).optJSONObject("data")
       if(data!=null){
        val minutes=briefDurationMinutes(data)
        if(minutes==null)points.remove(date)else points[date]=ChartSample(date,minutes)
       }else failed=true
      }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
     }}.awaitAll()
    }
    samples=points.values.sortedBy{it.label}
   }
  }finally{loading=false}
 }
 val todayPoint=today.data?.let(::briefDurationMinutes)?.let{ChartSample(range.second.toString(),it)}
 val points=if(todayPoint==null)samples else samples+todayPoint
 if(points.isNotEmpty())InteractiveTrend("每日驾驶时长","分钟",points,framed=false,calendarRange=range)
 InsightStatus(loading||today.loading,failed||today.failed,points.isEmpty(),"每日驾驶时长")
}
