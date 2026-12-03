package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import kotlin.math.*

@Composable internal fun ChargeProcessPanel(samples:JSONArray){
 val all=remember(samples){chargeProcessPoints(samples)}
 var metric by remember{mutableStateOf("power")}
 val hasPairs=all.any{it.soc!=null&&it.power!=null}
 var bySoc by remember(samples){mutableStateOf(hasPairs)}
 var table by remember{mutableStateOf(false)}
 var selectedSource by remember(samples){mutableIntStateOf(all.maxByOrNull{it.power?:-1.0}?.sourceIndex?:0)}
 var intervalMode by remember{mutableStateOf("20-80")}
 fun value(p:ChargeProcessPoint)=when(metric){"voltage"->p.voltage;"current"->p.current;else->p.power}
 val useSoc=bySoc&&metric=="power"&&hasPairs
 val points=remember(all,metric,useSoc){all.filter{value(it)!=null&&(!useSoc||it.soc!=null)}}
 val timeBounds=remember(points){chargeTimeBounds(points)}
 val runs=remember(all,points){chargeProcessRuns(all,points)}
 val unit=when(metric){"voltage"->"V";"current"->"A";else->"kW"}
 val color=accent;val grid=glassEdge;val axisColor=muted
 fun select(index:Int){if(points.isNotEmpty())selectedSource=points[index.coerceIn(points.indices)].sourceIndex}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle("充电过程",Icons.Outlined.Bolt)}
   ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.TableChart,"查看采样数据表",all.isNotEmpty()){table=true}))
  }
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SmallSelectionMenu(metric,listOf("power" to "功率","voltage" to "电压","current" to "电流"),{metric=it})}
   ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Insights,"定位峰值",points.isNotEmpty()){select(points.indices.maxByOrNull{value(points[it])?:0.0}?:0)},ToolbarAction(Icons.Outlined.LastPage,"最后有效采样",points.isNotEmpty()){select(points.lastIndex)}))
  }
  if(metric=="power"&&hasPairs)CompactSegments(listOf(true to "按电量",false to "按时间"),bySoc,{bySoc=it})
  if(points.isEmpty())Text("该参数暂无有效采样",style=UiType.label,color=muted)
  else{
   val peakIndex=points.indices.maxByOrNull{value(points[it])?:0.0}?:0
   val index=points.indexOfFirst{it.sourceIndex==selectedSource}.takeIf{it>=0}?:peakIndex
   val point=points[index]
   val label=(if(useSoc)"电量 ${numberText(point.soc)}% 时"else point.time.ifBlank{"采样 ${index+1}"})+(if(index==peakIndex)" · 峰值采样"else if(index==points.lastIndex)" · 最后有效采样"else " · 已选采样")
   ChartReadout(label,value(point),unit,{select(index-1)},{select(index+1)},index>0,index<points.lastIndex)
   Text("电量 ${numberText(point.soc)}% · 功率 ${numberText(point.power)} kW",style=UiType.label,color=ink,fontWeight=FontWeight.Medium)
   Text(point.time.ifBlank{"未返回采样时间"}+" · ${numberText(point.voltage)} V · ${numberText(point.current)} A",style=UiType.metadata,color=muted)
   val peak=points.maxOf{value(it)?:0.0}.coerceAtLeast(1.0)
   Canvas(Modifier.fillMaxWidth().height(222.dp).semantics{contentDescription="充电过程，$label，${numberText(value(point))} $unit，电量 ${numberText(point.soc)}%，功率 ${numberText(point.power)} 千瓦"}
    .pointerInput(points,metric,useSoc){detectTapGestures{tap->val left=42.dp.toPx();val width=(size.width-left-8.dp.toPx()).coerceAtLeast(1f);select(closestChargePoint(points,((tap.x-left)/width).toDouble(),useSoc))}}
    .pointerInput(points,metric,useSoc){detectHorizontalDragGestures{change,_->change.consume();val left=42.dp.toPx();val width=(size.width-left-8.dp.toPx()).coerceAtLeast(1f);select(closestChargePoint(points,((change.position.x-left)/width).toDouble(),useSoc))}}){
    val left=42.dp.toPx();val right=size.width-8.dp.toPx();val top=14.dp.toPx();val bottom=size.height-32.dp.toPx()
    fun position(i:Int)=Offset(left+(chargeProcessX(points[i],i,points,useSoc,timeBounds).coerceIn(0.0,1.0)*(right-left)).toFloat(),bottom-((value(points[i])?:0.0)/peak*(bottom-top)).toFloat())
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{this.color=axisColor.toArgb();textSize=11.sp.toPx();textAlign=android.graphics.Paint.Align.RIGHT}
    repeat(4){i->val y=bottom-(bottom-top)*i/3;drawLine(grid,Offset(left,y),Offset(right,y),1.dp.toPx());drawContext.canvas.nativeCanvas.drawText(numberText(peak*i/3,0),left-6.dp.toPx(),y+4.dp.toPx(),paint)}
    runs.forEach{run->
     if(run.size==1)drawCircle(color,3.dp.toPx(),position(run.single()))
     else{
      val path=Path().apply{run.forEachIndexed{j,i->val pos=position(i);if(j==0)moveTo(pos.x,pos.y)else lineTo(pos.x,pos.y)}}
      drawPath(path,color,style=Stroke(2.2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
     }
    }
    val chosen=position(index)
    drawLine(color.copy(alpha=.35f),Offset(chosen.x,top),Offset(chosen.x,bottom),1.dp.toPx())
    drawCircle(color.copy(alpha=.14f),8.dp.toPx(),chosen);drawCircle(color,4.dp.toPx(),chosen)
    paint.textAlign=android.graphics.Paint.Align.CENTER
    if(useSoc)for(v in listOf(0,25,50,75,100))drawContext.canvas.nativeCanvas.drawText("$v%",left+(right-left)*v/100,bottom+22.dp.toPx(),paint)
    else{
     paint.textAlign=android.graphics.Paint.Align.LEFT;drawContext.canvas.nativeCanvas.drawText(points.first().time.ifBlank{"开始"},left,bottom+22.dp.toPx(),paint)
     paint.textAlign=android.graphics.Paint.Align.RIGHT;drawContext.canvas.nativeCanvas.drawText(points.last().time.ifBlank{"结束"},right,bottom+22.dp.toPx(),paint)
    }
   }
   Text(if(runs.size>1)"缺失采样区间已断线，点选仅显示实际记录。"else if(useSoc)"横轴为电量，点选查看对应功率。"else if(timeBounds==null&&points.size>1)"时间不足，横轴按记录顺序展示。"else "按时间展示实际采样。",style=UiType.metadata,color=muted)
  }
  HorizontalDivider(color=glassEdge)
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Text("电量区间分析",Modifier.weight(1f),style=UiType.label,color=ink)
   SmallSelectionMenu(intervalMode,listOf("20-80" to "20%—80%","10-80" to "10%—80%","0-100" to "全部电量"),{intervalMode=it})
  }
  val bounds=intervalMode.split('-').map{it.toDouble()}
  val interval=remember(all,intervalMode){chargeInterval(all,bounds[0],bounds[1])}
  if(interval==null)Text("所选区间采样不足，暂不能计算耗时和均值。",style=UiType.metadata,color=muted)
  else{
   Text("实际覆盖 ${numberText(interval.startSoc)}%—${numberText(interval.endSoc)}% · 跨度 "+durationText(interval.elapsedMs),style=UiType.label,color=ink)
   Text("采样加权均值 ${numberText(interval.averagePower)} kW · 峰值 ${numberText(interval.peak)} kW",style=UiType.label,color=ink)
   Text("有效功率覆盖 "+durationText(interval.coveredMs)+"；按实际采样计算，未外推缺失边界。",style=UiType.metadata,color=muted)
  }
 }
 if(table)ChargeSamplesTable(all,{table=false}){point->
  metric=when{point.power!=null->"power";point.voltage!=null->"voltage";else->"current"};bySoc=point.soc!=null;selectedSource=point.sourceIndex;table=false
 }
}
