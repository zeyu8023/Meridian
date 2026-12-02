package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.*

internal fun assistedDrivingRows(summary:JSONObject):List<StatisticsTableRow>{
 val result=mutableListOf<StatisticsTableRow>()
 for((key,label,unit)in listOf(Triple("adMileage","辅助驾驶总里程","km"),Triple("hnoaMileage","高速领航","km"),Triple("cnoaMileage","城市领航","km"),Triple("basicPilotMileage","基础辅助","km"),Triple("adActiveDays","智驾活跃天数","天"),Triple("apaCnt","自动泊车","次"),Triple("avpCnt","代客泊车","次"))){
  val value=(summary.number(key)?:if(key=="apaCnt")summary.number("parkingCnt")else null)?.takeIf{it>=0}?:continue
  val ratioKey=when(key){"hnoaMileage"->"hnoaMileageRatio";"cnoaMileage"->"cnoaMileageRatio";"basicPilotMileage"->"lccAccMileageRatio";else->""}
  val ratio=summary.number(ratioKey)?.takeIf{it in 0.0..1.0}
  result.add(StatisticsTableRow(label,numberText(value),unit,ratio?.let{"服务端里程占比 "+numberText(it*100)+"%"}.orEmpty(),value))
 }
 summary.number("adDurationMs")?.takeIf{it>=0}?.let{result.add(StatisticsTableRow("辅助驾驶时长",durationText(it.toLong()),"",raw=it))}
 return result
}
@Composable internal fun AssistedDrivingPage(root:JSONObject,onMetric:((StatisticsTableRow)->Unit)?=null){
 val summary=root.optJSONObject("adData")?.optJSONObject("summary")
 val rows=summary?.let(::assistedDrivingRows).orEmpty()
 if(rows.isEmpty()){Panel{SectionTitle("智驾数据",Icons.Outlined.AutoMode);Text("服务端尚未返回智驾数据",style=UiType.label,color=muted)};return}
 Panel{
  SectionTitle("智驾里程",Icons.Outlined.AutoMode)
  Text("服务端汇总 · 不计作筛选周期新增",style=UiType.metadata,color=muted)
  val total=rows.firstOrNull{it.label=="辅助驾驶总里程"}
  if(total!=null)Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(6.dp)){Text(total.value,fontSize=34.sp,lineHeight=42.sp,fontWeight=FontWeight.SemiBold,color=ink);Text("km",Modifier.padding(bottom=5.dp),style=UiType.label,color=muted)}
  val types=rows.filter{it.label in listOf("高速领航","城市领航","基础辅助")}
  val maximum=types.mapNotNull{it.raw}.maxOrNull()?.coerceAtLeast(1.0)?:1.0
  types.forEach{row->val color=metricColor(row.label,LocalPalette.current)
   Column(Modifier.then(if(onMetric!=null)Modifier.cardClick{onMetric(row)}else Modifier),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(row.label,style=UiType.label,color=ink);Text(row.value+" km",style=UiType.label,color=ink)}
    Box(Modifier.fillMaxWidth().height(7.dp).background(softWash,RoundedCornerShape(4.dp))){Box(Modifier.fillMaxWidth(((row.raw?:0.0)/maximum).toFloat().coerceIn(0f,1f)).fillMaxHeight().background(color,RoundedCornerShape(4.dp)))}
    if(row.detail.isNotBlank())Text(row.detail,style=UiType.metadata,color=muted)
   }
  }
 }
 Panel{SectionTitle("智驾数据档案",Icons.Outlined.TableChart);StatisticsRows(rows.filterNot{it.label in listOf("辅助驾驶总里程","高速领航","城市领航","基础辅助")});Text("未返回的指标不补成0；占比采用服务端口径。辅助驾驶不替代驾驶员责任。",style=UiType.metadata,color=muted)}
}
