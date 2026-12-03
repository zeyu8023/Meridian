package app.meridian.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun ReportCalendar(kind:String,window:ReportWindow,values:Map<LocalDate,Double>,onDay:((LocalDate)->Unit)?,costs:Map<LocalDate,Double> = emptyMap(),assisted:Map<LocalDate,Double> = emptyMap()){
 if(kind=="day")return
 var metric by remember{mutableStateOf("mileage")}
 val data=when(metric){"cost"->costs;"assisted"->assisted;else->values}
 val unit=if(metric=="cost")"元"else"km"
 val fontScale=LocalDensity.current.fontScale
 val months=reportMonths(window)
 var month by remember(window){mutableStateOf(months.last())}
 var selected by remember(window){mutableStateOf(window.end)}
 LaunchedEffect(month){if(YearMonth.from(selected)!=month&&kind=="year")selected=maxOf(month.atDay(1),window.start)}
 val days=if(kind=="week")(0..6).map{window.start.plusDays(it.toLong())}
 else {
  val offset=month.atDay(1).dayOfWeek.value-1
  List(((offset+month.lengthOfMonth()+6)/7)*7){i->month.atDay(1).plusDays((i-offset).toLong())}
 }
 val peak=data.filterKeys{it in window}.values.maxOrNull()?.coerceAtLeast(1.0)?:1.0
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle("用车日历",Icons.Outlined.CalendarMonth)}
   if(kind=="year")ToolbarActionStrip(listOf(
    ToolbarAction(Icons.Outlined.ChevronLeft,"上个月",month>months.first()){month=month.minusMonths(1)},
    ToolbarAction(Icons.Outlined.ChevronRight,"下个月",month<months.last()){month=month.plusMonths(1)}
   ))
  }
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Text(if(kind=="week")window.label else "${month.year} 年 ${month.monthValue} 月",Modifier.weight(1f),style=UiType.label,color=ink)
   SmallSelectionMenu(metric,listOf("mileage" to "里程","cost" to "费用","assisted" to "智驾"),{metric=it})
  }
  BoxWithConstraints(Modifier.fillMaxWidth()){
   val gridWidth=maxOf(maxWidth,(42f*fontScale*7+18).dp)
   Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())){Column(Modifier.width(gridWidth)){
  Row(Modifier.fillMaxWidth()){listOf("一","二","三","四","五","六","日").forEach{Text(it,Modifier.weight(1f),style=UiType.metadata,color=muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}}
  days.chunked(7).forEach{week->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
    week.forEach{date->
     val inMonth=kind=="week"||YearMonth.from(date)==month
     val enabled=inMonth&&date in window
     val value=data[date]?.takeIf{it.isFinite()&&it>=0}
     val chosen=selected==date
     Column(Modifier.weight(1f).heightIn(min=78.dp).semantics{contentDescription=date.toString()+"，"+(value?.let{numberText(it)+" "+unit}?:"数据未返回")}.clip(RoundedCornerShape(10.dp))
      .background(if(chosen&&enabled)accent.copy(alpha=.15f)else if(enabled)softWash else androidx.compose.ui.graphics.Color.Transparent)
      .clickable(enabled=enabled){selected=date}.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally,
      verticalArrangement=Arrangement.spacedBy(4.dp)){
      Text(if(inMonth)date.dayOfMonth.toString()else"",style=UiType.label,color=if(enabled)ink else muted.copy(alpha=.4f))
      Box(Modifier.fillMaxWidth(.78f).height(3.dp).background(glassEdge,RoundedCornerShape(2.dp))){
       if(enabled&&value!=null&&value>0)Box(Modifier.fillMaxWidth((value/peak).toFloat().coerceIn(.05f,1f)).fillMaxHeight().background(accent,RoundedCornerShape(2.dp)))
      }
      Text(if(!enabled)""else if(metric=="cost")value?.let{numberText(it,2)}?:"—"else reportCalendarNumber(value),fontSize=12.sp,lineHeight=16.sp,color=if(chosen)ink else muted,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      Text(if(enabled&&value!=null)unit else"",fontSize=10.sp,lineHeight=13.sp,color=muted,maxLines=1)
     }
    }
   }
  }
  }}}
  if(fontScale>1.25f)Text("左右滑动可查看完整日历",style=UiType.metadata,color=muted)
  Text("点选日期查看精确数值，— 表示该维度未返回",style=UiType.metadata,color=muted)
  Text("$selected · "+(data[selected]?.let{numberText(it,if(metric=="cost")2 else 1)+" "+unit}?:"该日暂无此维度数据"),style=UiType.label,color=ink)
  if(onDay!=null)CinemaTextButton({onDay(selected)}){Text("查看当日报告")}
 }
}

internal fun reportCalendarNumber(value:Double?):String=value?.takeIf{it.isFinite()&&it>=0}?.let{numberText(it,1)}?:"—"
