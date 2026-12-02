package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import org.json.*
import kotlin.math.*

data class ChartSample(val label:String,val value:Double)
fun chartSamples(rows:JSONArray,key:String,scale:Double=1.0,dateKey:String="date")=rows.objects().mapNotNull{row->row.number(key)?.times(scale)?.takeIf{it.isFinite()}?.let{ChartSample(row.safeText(dateKey).take(16),it)}}

@Composable
internal fun ChartReadout(label:String,value:Double?,unit:String,previous:()->Unit,next:()->Unit,hasPrevious:Boolean,hasNext:Boolean,action:(@Composable ()->Unit)?=null){
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
  Column(Modifier.weight(1f)){
   Text(label,style=UiType.metadata,color=muted)
   Text(if(value==null)"暂无数据"else numberText(value)+if(unit.isBlank())""else" $unit",
    fontSize=22.sp,fontWeight=FontWeight.SemiBold,color=ink)
  }
  ToolbarActionStrip(listOf(
   ToolbarAction(Icons.Outlined.ChevronLeft,"上一个数据点",hasPrevious,run=previous),
   ToolbarAction(Icons.Outlined.ChevronRight,"下一个数据点",hasNext,run=next)
  ))
  action?.invoke()
 }
}

@Composable fun InteractiveTrend(
 title:String,unit:String,samples:List<ChartSample>,framed:Boolean=true,
 calendarRange:Pair<java.time.LocalDate,java.time.LocalDate>?=null
){
 val dates=remember(calendarRange,samples){
  val range=calendarRange
  val days=range?.let{java.time.temporal.ChronoUnit.DAYS.between(it.first,it.second)+1}?:0
  if(range==null||days !in 1L..366L||samples.none{chartDate(it.label)!=null})emptyList()
  else List(days.toInt()){range.first.plusDays(it.toLong())}
 }
 val labels=remember(dates,samples){if(dates.isEmpty())samples.map{it.label}else dates.map{it.toString()}}
 val values=remember(dates,samples){
  if(dates.isEmpty())samples.map{it.value}
  else {
   val byDate=samples.mapNotNull{sample->chartDate(sample.label)?.let{it to sample.value}}.toMap()
   dates.map{byDate[it]}
  }
 }
 val valid=remember(values){values.filterNotNull()}
 val content:@Composable ColumnScope.()->Unit={
  var selected by remember(title,labels){mutableIntStateOf(values.indexOfLast{it!=null}.coerceAtLeast(0))}
  val color=metricColor(title,LocalPalette.current)
  val grid=glassEdge
  val secondary=muted
  Text(title,fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=ink)
  if(valid.isEmpty())Text("暂无有效数据",style=UiType.metadata,color=muted)else{
   val index=selected.coerceIn(values.indices)
   ChartReadout(labels[index],values[index],unit,{selected=index-1},{selected=index+1},index>0,index<values.lastIndex)
   val low=min(0.0,valid.minOrNull()?:0.0)
   val high=(valid.maxOrNull()?:0.0).coerceAtLeast(low+.01)
   Canvas(Modifier.fillMaxWidth().height(166.dp)
    .semantics{contentDescription="$title，${labels[index]}，${values[index]?.let{numberText(it)+" "+unit}?:"暂无数据"}"}
    .padding(vertical=10.dp)
    .pointerInput(labels){detectTapGestures{p->selected=((p.x/size.width.coerceAtLeast(1))*labels.lastIndex).roundToInt().coerceIn(labels.indices)}}
    .pointerInput(labels){detectHorizontalDragGestures{change,_->change.consume();selected=((change.position.x/size.width.coerceAtLeast(1))*labels.lastIndex).roundToInt().coerceIn(labels.indices)}}){
    fun x(i:Int)=if(values.size==1)size.width/2 else size.width*i/values.lastIndex
    fun pos(i:Int,value:Double)=Offset(x(i),(size.height*(1-(value-low)/(high-low))).toFloat())
    repeat(4){i->val y=size.height*i/3;drawLine(grid,Offset(0f,y),Offset(size.width,y),1.dp.toPx())}
    var start=0
    while(start<values.size){
     if(values[start]==null){start++;continue}
     var end=start
     while(end+1<values.size&&values[end+1]!=null)end++
     val first=pos(start,values[start]!!)
     if(start==end)drawCircle(color,3.dp.toPx(),first)
     else{
      val path=Path().apply{
       moveTo(first.x,first.y)
       for(i in start+1..end){val point=pos(i,values[i]!!);lineTo(point.x,point.y)}
      }
      val area=Path().apply{addPath(path);lineTo(x(end),size.height);lineTo(first.x,size.height);close()}
      drawPath(area,Brush.verticalGradient(listOf(color.copy(alpha=.18f),Color.Transparent)))
      drawPath(path,color,style=Stroke(2.3.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
     }
     start=end+1
    }
    drawLine(secondary.copy(alpha=.4f),Offset(x(index),0f),Offset(x(index),size.height),1.dp.toPx())
    values[index]?.let{
     val point=pos(index,it)
     drawCircle(color.copy(alpha=.12f),8.dp.toPx(),point)
     drawCircle(color,4.dp.toPx(),point)
     drawCircle(Color.White,2.dp.toPx(),point)
    }
   }
   if(values.size>1){
    CinemaSlider(index.toFloat(),{selected=it.roundToInt().coerceIn(values.indices)},Modifier.fillMaxWidth(),0f..values.lastIndex.toFloat())
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
     Text(labels.first(),style=UiType.metadata,color=muted)
     Text(labels.last(),style=UiType.metadata,color=muted)
    }
   }
  }
 }
 if(framed)Panel(content)else Column(verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
}

@Composable fun ComparisonBars(label:String,current:Double?,previous:Double?,unit:String){
 val peak=max(abs(current?:0.0),abs(previous?:0.0)).coerceAtLeast(.01)
 Column(Modifier.fillMaxWidth().background(softWash,RoundedCornerShape(16.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
  Text(label,fontSize=13.sp,fontWeight=FontWeight.Medium,color=ink)
  listOf(Triple("本周期",current,accent),Triple("上周期",previous,muted.copy(alpha=.5f))).forEach{(name,value,color)->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(name,fontSize=11.sp,color=muted);Text(numberText(value)+" "+unit,fontSize=12.sp,color=ink)}
   val track=glassEdge;Canvas(Modifier.fillMaxWidth().height(6.dp)){drawRoundRect(track,cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()));if(value!=null)drawRoundRect(color,size=androidx.compose.ui.geometry.Size(size.width*(abs(value)/peak).toFloat(),size.height),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))}
  }
 }
}

@Composable fun BatteryRangeChart(overview:JSONObject){
 val percent=overview.number("batteryLevel");val color=accent;val track=glassEdge
 Row(Modifier.fillMaxWidth().background(softWash,RoundedCornerShape(20.dp)).padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(20.dp)){
  Box(Modifier.size(112.dp),contentAlignment=Alignment.Center){Canvas(Modifier.fillMaxSize().padding(8.dp)){drawArc(track,-90f,360f,false,style=Stroke(9.dp.toPx(),cap=StrokeCap.Round));if(percent!=null)drawArc(color,-90f,(percent.coerceIn(0.0,100.0)*3.6).toFloat(),false,style=Stroke(9.dp.toPx(),cap=StrokeCap.Round))};Column(horizontalAlignment=Alignment.CenterHorizontally){Text(numberText(percent)+"%",fontSize=23.sp,fontWeight=FontWeight.SemiBold,color=ink);Text("剩余电量",fontSize=11.sp,color=muted)}}
  Column(verticalArrangement=Arrangement.spacedBy(6.dp)){Icon(Icons.Outlined.Route,null,tint=color,modifier=Modifier.size(21.dp));Text(numberText(overview.number("remainingRange"))+" km",fontSize=22.sp,fontWeight=FontWeight.SemiBold,color=ink);Text("剩余续航",fontSize=11.sp,color=muted)}
 }
}
