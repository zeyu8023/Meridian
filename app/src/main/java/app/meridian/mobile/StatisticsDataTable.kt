package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import app.meridian.mobile.glass.LocalAppMotion
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.*

internal data class StatisticsTableRow(val label:String,val value:String,val unit:String="",val detail:String="",val raw:Double?=null)
internal val LocalStatisticsAvailableOnly=staticCompositionLocalOf{false}
internal val LocalEnergyMetricInspect=staticCompositionLocalOf<((StatisticsTableRow)->Unit)?>{null}
internal fun statisticValueParts(value:String,unit:String):Pair<String,String>{
 val text=value.trim();val declared=unit.trim()
 if(declared.isNotBlank())return (if(text.endsWith(declared))text.removeSuffix(declared).trim()else text) to declared
 val match=Regex("^([-+]?\\d[\\d,.]*)(?:\\s*)(kWh/100km|kWh/100KM|Wh/km|km/h|kWh|km|kW|Wh|%|次|天|度)$",RegexOption.IGNORE_CASE).matchEntire(text)
 return if(match!=null)match.groupValues[1] to match.groupValues[2]else text to ""
}
internal fun metricTableRows(items:JSONArray,scope:String="period")=items.objects().map{item->
 val original=item.safeText("label",item.safeText("title","指标"))
 val label=if(scope=="lifetime")original.replace("统计期","累计")else original
 val parts=statisticValueParts(homeValue(item.opt("value")),item.safeText("unit"))
 val detail=listOf("trend","description","hint","meta","subtitle").mapNotNull{item.opt(it)?.takeIf{v->v is String}?.toString()?.takeIf{v->v.isNotBlank()&&v !in listOf("累计表现","累计指标","统计期指标","周期指标",original,label)}}.distinct().joinToString(" · ")
 StatisticsTableRow(label,parts.first,parts.second,detail,item.number("value"))
}

/** Categories stay visible; period and lifetime use an inline switch, never nested popups. */
@Composable internal fun StatisticsDataTable(groups:List<StatisticsMetricGroup>,trend:JSONObject?,days:Int,title:String){
 if(groups.isEmpty())return
 val options=groups.map{it.key.ifBlank{it.title} to it.title}.distinctBy{it.first}
 var chosen by remember(title){mutableStateOf(options.first().first)}
 var period by remember(title){mutableStateOf("period")}
 val activeKey=chosen.takeIf{key->options.any{it.first==key}}?:options.first().first
 val candidates=groups.filter{it.key.ifBlank{it.title}==activeKey}
 val scopes=candidates.map{it.scope}.distinct()
 val activeScope=period.takeIf{it in scopes}?:scopes.first()
 val group=candidates.first{it.scope==activeScope}
 val onlyAvailable=LocalStatisticsAvailableOnly.current
 val rows=metricTableRows(group.items,activeScope).filter{!onlyAvailable||it.value !in listOf("—","","暂无数据")}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Box(Modifier.weight(1f)){SectionTitle(title.replace("数据表","表现"),Icons.Outlined.Insights)}
   if(scopes.size>1)StatisticsInlineTabs(scopes.map{it to if(it=="lifetime")"累计"else"近${days}天"},activeScope,{period=it})
   else Text(if(activeScope=="lifetime")"累计"else"近${days}天",style=UiType.metadata,color=muted)
  }
  if(options.size>1)StatisticsInlineTabs(options,activeKey,{chosen=it},Modifier.fillMaxWidth(),true)
  StatisticsRows(rows,trend,activeScope)
 }
}

@Composable internal fun StatisticsInlineTabs(options:List<Pair<String,String>>,selected:String,onSelect:(String)->Unit,modifier:Modifier=Modifier,category:Boolean=false){
 val shape=RoundedCornerShape(if(category)13.dp else 10.dp)
 val equal=category&&options.size<=4
 Row(modifier.background(softWash,shape).padding(3.dp).selectableGroup().then(if(equal)Modifier else Modifier.horizontalScroll(rememberScrollState())),horizontalArrangement=Arrangement.spacedBy(3.dp)){
  options.forEach{(id,label)->
   val source=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}
   Box(Modifier.then(if(equal)Modifier.weight(1f)else if(category)Modifier.widthIn(min=76.dp)else Modifier).heightIn(min=40.dp).motionPress(source).clip(shape).background(if(id==selected)glassWhite else androidx.compose.ui.graphics.Color.Transparent).selectable(selected=id==selected,role=Role.Tab,interactionSource=source,indication=null){onSelect(id)}.padding(horizontal=if(category)16.dp else 10.dp,vertical=10.dp),contentAlignment=Alignment.Center){
    Text(label,fontSize=if(category)14.sp else 12.sp,lineHeight=20.sp,fontWeight=if(id==selected)FontWeight.SemiBold else FontWeight.Normal,color=if(id==selected)readableTint(accent,glassWhite)else muted)
   }
  }
 }
}

@Composable internal fun StatisticsRows(rows:List<StatisticsTableRow>,trend:JSONObject?=null,scope:String="lifetime"){
 val inspect=LocalEnergyMetricInspect.current
 var expanded by remember(rows){mutableStateOf<Int?>(null)}
 val source=trend?.optJSONObject("drivingTrend")?:trend
 fun samples(row:StatisticsTableRow):List<ChartSample> = if(scope=="lifetime")emptyList()else when{
  row.label in listOf("统计期里程","本期里程","周期里程")->chartSamples(source?.optJSONArray("mileageStats")?:JSONArray(),"mileage",.001)
  row.label.contains("能耗")||row.label.contains("电耗")->chartSamples(source?.optJSONArray("energyTrend")?:JSONArray(),"energyConsumption")
  else->emptyList()
 }
 if(rows.isEmpty()){Text("当前分组暂无可展示数据",style=UiType.label,color=muted);return}
 Column(Modifier.fillMaxWidth()){
  Row(Modifier.fillMaxWidth().padding(horizontal=2.dp,vertical=7.dp)){
   Text("指标",Modifier.weight(1f),style=UiType.metadata,color=muted)
   Text("数值",style=UiType.metadata,color=muted)
  }
  rows.forEachIndexed{index,row->
   val points=samples(row);val clickable=inspect!=null||row.detail.isNotBlank()||points.isNotEmpty()
   val parts=statisticValueParts(row.value,row.unit)
   val color=readableTint(metricColor(row.label,LocalPalette.current),glassWhite)
   Column(Modifier.fillMaxWidth().animateContentSize(tween(LocalAppMotion.current.duration(180,90),easing=SceneEasing)).background(if(expanded==index)accent.copy(alpha=.045f)else androidx.compose.ui.graphics.Color.Transparent,RoundedCornerShape(10.dp)).then(if(clickable)Modifier.clickable(role=Role.Button,onClickLabel="查看${row.label}说明"){if(inspect!=null)inspect(row)else expanded=if(expanded==index)null else index}else Modifier).padding(vertical=14.dp,horizontal=2.dp)){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Row(Modifier.weight(1.1f),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){Icon(metricIcon(row.label),null,Modifier.size(16.dp),tint=color);Text(row.label,Modifier.weight(1f),style=UiType.label,color=ink)}
     Text(buildAnnotatedString{append(parts.first);if(parts.second.isNotBlank())withStyle(SpanStyle(color=muted,fontSize=12.sp,fontWeight=FontWeight.Normal)){append(" "+parts.second)}},Modifier.weight(1f),fontSize=17.sp,lineHeight=24.sp,fontWeight=FontWeight.SemiBold,color=ink,textAlign=TextAlign.End)
     if(clickable)Icon(if(expanded==index)Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,Modifier.size(14.dp),tint=muted)
    }
    if(expanded==index&&row.detail.isNotBlank())Text(row.detail,Modifier.padding(top=8.dp,start=23.dp),style=UiType.metadata,color=muted)
    if(expanded==index&&points.isNotEmpty())Column(Modifier.padding(top=12.dp)){InteractiveTrend(row.label,if(row.label.contains("里程"))"km"else"Wh/km",points,framed=false)}
   }
   if(index<rows.lastIndex)HorizontalDivider(color=glassEdge.copy(alpha=.5f),thickness=.5.dp)
  }
 }

}
