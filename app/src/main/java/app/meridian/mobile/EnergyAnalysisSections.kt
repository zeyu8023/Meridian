package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import org.json.*
import java.time.LocalDate

@Composable internal fun EnergyBatteryHealth(health:JSONObject){
 val percent=health.number("latestHealthPercent");val capacity=health.number("latestCapacityKwh");val points=health.optJSONArray("points")?:JSONArray()
 Panel{
  SectionTitle("电池健康趋势",Icons.Outlined.BatteryChargingFull)
  if(percent==null&&capacity==null&&points.length()==0){
   Text("暂无电池健康数据",style=UiType.label,color=ink)
   Text("完成有效充电并由服务端生成估算后，会在这里展示。",style=UiType.metadata,color=muted)
  }else{
   StatisticsRows(buildList{if(percent!=null)add(StatisticsTableRow("当前估算健康度",numberText(percent),"%"));if(capacity!=null)add(StatisticsTableRow("当前估算容量",numberText(capacity),"kWh"))})
   if(points.length()>0)InteractiveTrend("健康度变化","%",chartSamples(points,"healthPercent",dateKey="label"),framed=false)
  }
  health.safeText("disclaimer").takeIf{it.isNotBlank()}?.let{Text(it,style=UiType.metadata,color=muted)}
 }
}

@Composable internal fun EnergyPerformanceCard(root:JSONObject,range:Pair<LocalDate,LocalDate>){
 val rootGroups=statisticsMetricGroups(root).filter{it.key in listOf("energy","efficiency")}
 val options=buildList{if(rootGroups.any{it.scope=="period"})add("period" to "所选周期");if(rootGroups.any{it.scope=="lifetime"})add("lifetime" to "累计")}
 var mode by remember(range){mutableStateOf("period")}
 val current=mode.takeIf{value->options.any{it.first==value}}?:options.firstOrNull()?.first?:"period"
 val rows=rootGroups.filter{it.scope==current}.flatMap{metricTableRows(it.items,current)}
 val hero=rows.firstOrNull{it.label=="平均能耗"||it.label=="平均电耗"}?:rows.firstOrNull()
 Panel{
  SectionTitle("能耗表现",Icons.Outlined.Bolt)
  if(options.size>1)StatisticsInlineTabs(options,current,{mode=it},Modifier.fillMaxWidth(),true)
  Text(if(current=="lifetime")"车辆累计 · 非周期新增"else"${range.first} — ${range.second}",style=UiType.metadata,color=muted)
  hero?.let{row->val parts=statisticValueParts(row.value,row.unit)
   Text(row.label,style=UiType.label,color=muted)
   Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(6.dp)){Text(parts.first,fontSize=34.sp,lineHeight=42.sp,fontWeight=FontWeight.SemiBold,color=ink);if(parts.second.isNotBlank())Text(parts.second,Modifier.padding(bottom=5.dp),style=UiType.metadata,color=muted)}
   if(row.detail.isNotBlank())Text(row.detail,style=UiType.metadata,color=muted)
  }
  val rest=rows.filter{it!==hero};if(rest.isNotEmpty()){HorizontalDivider(color=glassEdge);StatisticsRows(rest,scope=current)}
  if(rows.isEmpty())Text("服务端未返回该范围的能耗指标",style=UiType.label,color=muted)
 }
}

@Composable internal fun EnergyDistributionPanel(chart:JSONObject?,onOpen:(String)->Unit){
 val points=chart?.optJSONArray("points")?.objects()?.mapNotNull{p->p.number("value")?.takeIf{it>=0}?.let{p.safeText("label") to it}}.orEmpty()
 val colors=themeChartColors(LocalPalette.current);val total=points.sumOf{it.second}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){SectionTitle("能耗分布",Icons.Outlined.DonutLarge)};ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.FormatListBulleted,"查看能耗区间行程"){onOpen("all")}))}
  if(total>0)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.size(100.dp).clickable(role=Role.Button,onClickLabel="查看全部能耗行程"){onOpen("all")},contentAlignment=Alignment.Center){
    Canvas(Modifier.fillMaxSize().padding(7.dp)){var angle=-90f;points.forEachIndexed{i,p->val sweep=(p.second/total*360).toFloat();drawArc(colors[i%colors.size],angle,(sweep-2f).coerceAtLeast(0f),false,style=Stroke(12.dp.toPx(),cap=StrokeCap.Butt));angle+=sweep}}
    Text("行程\n分布",style=UiType.metadata,color=muted)
   }
   Column(Modifier.weight(1f)){
    points.forEachIndexed{i,p->Row(Modifier.fillMaxWidth().heightIn(min=44.dp).clickable(role=Role.Button,onClickLabel="查看${p.first}行程"){onOpen(when{p.first.contains("低")->"low";p.first.contains("中")->"mid";p.first.contains("高")->"high";else->"all"})},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
     Box(Modifier.size(7.dp).background(colors[i%colors.size],CircleShape));Text(p.first,Modifier.weight(1f),style=UiType.label,color=ink);Text(numberText(p.second)+"%",style=UiType.label,color=ink);Icon(Icons.Outlined.ChevronRight,null,Modifier.size(14.dp),tint=muted)
    }}
   }
  }else Text("分布数据暂未返回，可通过右上角查看行程。",style=UiType.metadata,color=muted)
  Text("点选分类查看行程 · 明细按固定能耗区间筛选",style=UiType.metadata,color=muted)
 }
}

@Composable internal fun EnergyRankings(root:JSONObject,onOpen:(JSONObject,String)->Unit){
 var window by remember{mutableStateOf("thirtyDays")};var type by remember{mutableStateOf("topEnergyTrips")}
 val rank=root.optJSONObject("rankingWindows")?.optJSONObject(window)?.optJSONObject(type)
 val entries=rank?.optJSONArray("items")?.objects().orEmpty()
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){SectionTitle("行程能耗排行",Icons.Outlined.Leaderboard)};StatisticsInlineTabs(listOf("thirtyDays" to "近30天","all" to "全部"),window,{window=it})}
  Text("独立排行 · 使用服务端排行周期",style=UiType.metadata,color=muted)
  StatisticsInlineTabs(listOf("topEnergyTrips" to "总耗电","topAvgEnergyTrips" to "平均能耗"),type,{type=it},Modifier.fillMaxWidth(),true)
  if(entries.isEmpty())Text("该范围暂无排行数据",style=UiType.metadata,color=muted)
  entries.take(5).forEachIndexed{i,row->
   Row(Modifier.fillMaxWidth().cardClick{onOpen(row,window)}.padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
    Box(Modifier.size(23.dp).background(accent.copy(alpha=.12f),RoundedCornerShape(7.dp)),contentAlignment=Alignment.Center){Text("${i+1}",style=UiType.metadata,color=readableTint(accent,glassWhite))}
    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){Text(privateRouteLabel(row.safeText("title","行程")),fontSize=13.sp,lineHeight=20.sp,color=ink,maxLines=2,overflow=TextOverflow.Ellipsis);Text(privateProse(row.safeText("meta")),style=UiType.metadata,color=muted)}
    Column(Modifier.widthIn(max=96.dp),horizontalAlignment=Alignment.End){val parts=statisticValueParts(row.safeText("value"),row.safeText("unit"));Text(parts.first,fontSize=16.sp,lineHeight=22.sp,fontWeight=FontWeight.SemiBold,color=ink);if(parts.second.isNotBlank())Text(parts.second,style=UiType.metadata,color=muted)}
    Icon(Icons.Outlined.ChevronRight,null,Modifier.size(13.dp),tint=muted)
   }
   if(i<minOf(entries.size,5)-1)HorizontalDivider(color=glassEdge.copy(alpha=.6f))
  }
 }
}
