package app.meridian.mobile
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import org.json.*

internal fun webCoreMetrics(root:JSONObject):Pair<List<StatisticsTableRow>,List<StatisticsTableRow>>{
 val groups=statisticsMetricGroups(root)
 fun candidates(key:String,scope:String)=groups.filter{it.key==key}.sortedBy{it.scope!=scope}.flatMap{g->metricTableRows(g.items,g.scope).map{it.copy(detail=listOf(if(g.scope=="lifetime")"车辆累计统计"else"当前筛选周期",it.detail).filter{v->v.isNotBlank()}.joinToString(" · "))}}
 val overview=candidates("overview","period");val lifetime=candidates("overview","lifetime")
 val hero=listOfNotNull(lifetime.firstOrNull{it.label.contains("安全")},overview.firstOrNull{it.label.contains("行程")&&!it.label.contains("时长")},lifetime.firstOrNull{it.label.contains("里程")},overview.firstOrNull{it.label.contains("时长")})
 val trip=candidates("trip","lifetime")
 val secondary=listOf("平均速度","历史最高车速","最长单程","最长时长").mapNotNull{label->trip.firstOrNull{it.label==label}}
 return hero to secondary
}
@Composable internal fun EnergyCoreOverview(root:JSONObject,onInspect:(StatisticsTableRow)->Unit){
 val (hero,secondary)=webCoreMetrics(root);var table by remember{mutableStateOf(false)}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){SectionTitle("核心概览",Icons.Outlined.Dashboard)};ToolbarActionStrip(listOf(ToolbarAction(if(table)Icons.Outlined.GridView else Icons.Outlined.TableChart,"切换概览展示",active=table){table=!table}))}
  if(table)StatisticsRows(hero+secondary)else{
   hero.chunked(2).forEach{pair->Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(10.dp)){
    pair.forEach{row->val tint=metricColor(row.label,LocalPalette.current);Column(Modifier.weight(1f).fillMaxHeight().background(tint.copy(alpha=.06f),RoundedCornerShape(14.dp)).cardClick{onInspect(row)}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
     Text(row.label,style=UiType.metadata,color=muted)
     val parts=statisticValueParts(row.value,row.unit);Text(parts.first+(if(parts.second.isBlank())""else" "+parts.second),fontSize=20.sp,lineHeight=28.sp,fontWeight=FontWeight.SemiBold,color=readableTint(tint,glassWhite))
    }}
    if(pair.size==1)Spacer(Modifier.weight(1f))
   }}
   if(secondary.isNotEmpty())StatisticsRows(secondary)
  }
  if(hero.isEmpty()&&secondary.isEmpty())Text("服务端未返回核心概览",style=UiType.metadata,color=muted)
 }
}

@Composable internal fun EnergyCityFootprint(data:JSONObject?,onAll:()->Unit,onCity:(String)->Unit){
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){SectionTitle("城市足迹",Icons.Outlined.LocationCity)};ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Language,"查看全国足迹"){onAll()}))}
  if(data==null){Text("服务端未返回城市统计",style=UiType.metadata,color=muted);return@Panel}
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
   Column(Modifier.weight(1f).cardClick(onClick=onAll)){Text("到访城市",style=UiType.metadata,color=muted);Text(data.safeText("periodCityCount","—"),fontSize=26.sp,lineHeight=34.sp,color=ink);Text("累计 "+data.safeText("lifetimeCityCount","—")+" 城",style=UiType.metadata,color=muted)}
   Column(Modifier.weight(1f).cardClick(onClick=onAll)){Text("足迹行程",style=UiType.metadata,color=muted);Text(data.safeText("periodVisitTripCount","—"),fontSize=26.sp,lineHeight=34.sp,color=ink);Text("累计 "+data.safeText("lifetimeVisitTripCount","—")+" 次",style=UiType.metadata,color=muted)}
  }
  data.optJSONObject("latestCity")?.let{city->val name=city.safeText("name");if(name.isNotBlank())Row(Modifier.fillMaxWidth().cardClick(enabled=name.isNotBlank()){onCity(name)}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("最近到访 · "+name,style=UiType.label,color=ink);Text(prettyTime(city.safeText("lastVisitTime")),style=UiType.metadata,color=muted)};Icon(Icons.Outlined.ChevronRight,null,Modifier.size(16.dp),tint=muted)}}
  val cities=data.optJSONArray("topCities")?.objects().orEmpty();val max=cities.mapNotNull{it.number("visitTripCount")}.maxOrNull()?.coerceAtLeast(1.0)?:1.0
  if(cities.isNotEmpty())Text("热门城市 TOP5",style=UiType.label,color=ink)
  cities.take(5).forEach{city->val name=city.safeText("name");val count=city.number("visitTripCount")
   Column(Modifier.fillMaxWidth().cardClick(enabled=name.isNotBlank()){onCity(name)}.padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(name,style=UiType.label,color=ink);Text(numberText(count)+" 次",style=UiType.metadata,color=muted)}
    Box(Modifier.fillMaxWidth().height(5.dp).background(softWash,RoundedCornerShape(3.dp))){if(count!=null)Box(Modifier.fillMaxWidth((count/max).toFloat().coerceIn(0f,1f)).fillMaxHeight().background(accent,RoundedCornerShape(3.dp)))}
   }
  }
 }
}

@Composable internal fun EnergyFrequentRoutes(items:List<JSONObject>,onRoute:(JSONObject)->Unit){
 Panel{
  SectionTitle("常用路线能效",Icons.Outlined.Route)
  Text("点选路线查看该起终点的关联行程",style=UiType.metadata,color=muted)
  if(items.isEmpty())Text("当前范围暂无常用路线",style=UiType.label,color=muted)
  items.forEachIndexed{i,row->
   Column(Modifier.fillMaxWidth().cardClick{onRoute(row)}.padding(vertical=11.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
     Text(privateRouteLabel(row.safeText("title",row.safeText("label",row.safeText("routeName","路线")))),Modifier.weight(1f),fontSize=14.sp,lineHeight=22.sp,color=ink,maxLines=2,overflow=TextOverflow.Ellipsis)
     Icon(Icons.Outlined.ChevronRight,null,Modifier.size(16.dp),tint=muted)
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){Text(privateProse(row.safeText("meta")),Modifier.weight(1f),style=UiType.metadata,color=muted);Text(row.safeText("value"),style=UiType.label,color=readableTint(accent,glassWhite))}
   }
   if(i<items.lastIndex)HorizontalDivider(color=glassEdge.copy(alpha=.6f))
  }
 }
}

@Composable internal fun EnergyMetricInspector(row:StatisticsTableRow?,trend:JSONObject?,period:String,onClose:()->Unit){
 if(row==null)return
 FlowDetailPanel(onClose,title={Text(row.label)},body={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
  val parts=statisticValueParts(row.value,row.unit)
  Text(parts.first+if(parts.second.isBlank())""else" "+parts.second,fontSize=28.sp,lineHeight=38.sp,fontWeight=FontWeight.SemiBold,color=ink)
  Text(period,style=UiType.metadata,color=muted)
  if(row.detail.isNotBlank())Text(row.detail,style=UiType.label,color=ink)
  val source=trend?.optJSONObject("drivingTrend")?:trend
  if(row.label in listOf("统计期里程","本期里程","周期里程"))source?.optJSONArray("mileageStats")?.let{InteractiveTrend("筛选周期每日里程","km",chartSamples(it,"mileage",.001),framed=false)}
  if(row.label in listOf("平均能耗","平均电耗"))source?.optJSONArray("energyTrend")?.let{InteractiveTrend("筛选周期每日能耗","Wh/km",chartSamples(it,"energyConsumption"),framed=false)}
 }},confirm={CinemaTextButton(onClose){Text("完成")}})
}
