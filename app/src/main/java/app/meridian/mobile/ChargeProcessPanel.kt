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
 val hasPairs=all.any{it.soc!=null&&it.power!=null}
 var mode by remember(samples){mutableStateOf(if(hasPairs)"socPower"else"timePower")}
 var table by remember{mutableStateOf(false)}
 val bySoc=mode=="socPower"
 fun value(p:ChargeProcessPoint)=when(mode){"voltage"->p.voltage;"current"->p.current;else->p.power}
 val points=remember(all,mode){all.filter{value(it)!=null&&(!bySoc||it.soc!=null)}}
 val timeBounds=remember(points){chargeTimeBounds(points)}
 var selected by remember(points){mutableIntStateOf(points.indices.maxByOrNull{value(points[it])?:0.0}?:0)}
 val unit=when(mode){"voltage"->"V";"current"->"A";else->"kW"}
 val color=accent;val grid=glassEdge;val axisColor=muted
 val options=buildList{if(hasPairs)add("socPower" to "电量·功率");add("timePower" to "功率·时间");add("voltage" to "电压");add("current" to "电流")}
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle("充电过程",Icons.Outlined.Bolt)}
   ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.TableChart,"查看全部充电采样",all.isNotEmpty()){table=true}))
  }
  CompactSegments(options,mode,{mode=it})
  if(points.isEmpty())Text("该参数暂无有效采样，其他已返回的数据仍可查看。",style=UiType.label,color=muted)
  else{
   val index=selected.coerceIn(points.indices);val point=points[index]
   val label=if(bySoc)"电量 ${numberText(point.soc)}% 时"else point.time.ifBlank{"采样 ${index+1}"}
   ChartReadout(label,value(point),unit,{selected=index-1},{selected=index+1},index>0,index<points.lastIndex)
   Text("电量 ${numberText(point.soc)}% · 功率 ${numberText(point.power)} kW",style=UiType.label,color=ink,fontWeight=FontWeight.Medium)
   Text(point.time.ifBlank{"未返回采样时间"}+" · ${numberText(point.voltage)} V · ${numberText(point.current)} A",style=UiType.metadata,color=muted)
   val peak=points.maxOf{value(it)?:0.0}.coerceAtLeast(1.0)
   Canvas(Modifier.fillMaxWidth().height(222.dp).semantics{contentDescription="充电过程，$label，${numberText(value(point))} $unit，电量 ${numberText(point.soc)}%，功率 ${numberText(point.power)} 千瓦"}
    .pointerInput(points,mode){detectTapGestures{tap->val left=42.dp.toPx();val width=(size.width-left-8.dp.toPx()).coerceAtLeast(1f);selected=closestChargePoint(points,((tap.x-left)/width).toDouble(),bySoc)}}
    .pointerInput(points,mode){detectHorizontalDragGestures{change,_->change.consume();val left=42.dp.toPx();val width=(size.width-left-8.dp.toPx()).coerceAtLeast(1f);selected=closestChargePoint(points,((change.position.x-left)/width).toDouble(),bySoc)}}){
    val left=42.dp.toPx();val right=size.width-8.dp.toPx();val top=14.dp.toPx();val bottom=size.height-32.dp.toPx()
    fun position(i:Int)=Offset(left+(chargeProcessX(points[i],i,points,bySoc,timeBounds).coerceIn(0.0,1.0)*(right-left)).toFloat(),bottom-((value(points[i])?:0.0)/peak*(bottom-top)).toFloat())
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{this.color=axisColor.toArgb();textSize=11.sp.toPx();textAlign=android.graphics.Paint.Align.RIGHT}
    repeat(4){i->val y=bottom-(bottom-top)*i/3;drawLine(grid,Offset(left,y),Offset(right,y),1.dp.toPx());drawContext.canvas.nativeCanvas.drawText(numberText(peak*i/3,0),left-6.dp.toPx(),y+4.dp.toPx(),paint)}
    val path=Path().apply{points.indices.forEach{i->val pos=position(i);if(i==0)moveTo(pos.x,pos.y)else lineTo(pos.x,pos.y)}}
    if(points.size>1)drawPath(path,color,style=Stroke(2.2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
    val chosen=position(index)
    drawLine(color.copy(alpha=.35f),Offset(chosen.x,top),Offset(chosen.x,bottom),1.dp.toPx())
    drawCircle(color.copy(alpha=.14f),8.dp.toPx(),chosen);drawCircle(color,4.dp.toPx(),chosen)
    paint.textAlign=android.graphics.Paint.Align.CENTER
    if(bySoc)for(v in listOf(0,25,50,75,100))drawContext.canvas.nativeCanvas.drawText("$v%",left+(right-left)*v/100,bottom+22.dp.toPx(),paint)
    else{
     paint.textAlign=android.graphics.Paint.Align.LEFT;drawContext.canvas.nativeCanvas.drawText(points.first().time.ifBlank{"开始"},left,bottom+22.dp.toPx(),paint)
     paint.textAlign=android.graphics.Paint.Align.RIGHT;drawContext.canvas.nativeCanvas.drawText(points.last().time.ifBlank{"结束"},right,bottom+22.dp.toPx(),paint)
    }
   }
   Text(if(bySoc)"横轴为电池电量，点选或滑动查看对应实测功率。"else if(timeBounds==null&&points.size>1)"时间不足以区分采样，横轴按记录顺序展示；点选查看同条记录的读数。"else"点选或滑动可联动查看同一时刻的电量、功率、电压和电流。",style=UiType.metadata,color=muted)
  }
  if(!hasPairs)Text("服务端未返回同时包含电量和功率的采样，暂不能绘制电量—功率曲线。",style=UiType.metadata,color=muted)
 }
 if(table)FullscreenDataPage("充电采样数据",{table=false},lazyContent={
  item{Panel{Text("每一行来自同一条采样记录，缺失值显示 —。",style=UiType.metadata,color=muted)}}
  itemsIndexed(all){i,point->
   Panel{
    Text(point.time.ifBlank{"采样 ${i+1}"},style=UiType.label,color=ink)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("电量 ${numberText(point.soc)}%",style=UiType.label,color=ink);Text("${numberText(point.power)} kW",style=UiType.label,color=ink,fontWeight=FontWeight.SemiBold)}
    Text("电压 ${numberText(point.voltage)} V · 电流 ${numberText(point.current)} A",style=UiType.metadata,color=muted)
   }
  }
 }){}
}
