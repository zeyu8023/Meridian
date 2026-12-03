package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.*

@Composable internal fun ChargeCostSummaryLine(record:JSONObject){
 val cost=serverChargeCost(record)
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
  Text(cost?.let{if(it.estimated)"家充自动费用"else"充电费用"}?:"充电费用未录入",style=UiType.metadata,color=muted)
  if(cost!=null)Text("¥ "+numberText(cost.cents/100.0,2)+(if(cost.points)" · 积分抵扣"else""),style=UiType.label,color=ink)
 }
}
@Composable internal fun ServerChargeCostPanel(api:Api?,record:JSONObject,onSaved:suspend()->Unit){
 val cost=serverChargeCost(record);val action=rememberServerAction();var editing by remember{mutableStateOf(false)}
 val id=chargeRecordId(record)
 Panel{
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.weight(1f)){SectionTitle("充电费用",Icons.Outlined.Payments)}
   if(api!=null)ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Edit,"录入或修改后端充电费用",id!=null&&!action.busy){editing=true}))
  }
  Text(cost?.let{"¥ "+numberText(it.cents/100.0,2)}?:"未录入",fontSize=28.sp,color=ink)
  Text(cost?.let{(if(it.estimated)"家充自动计费"else"后端已记录费用")+(if(it.points)" · 使用积分抵扣"else"")}?:"支持总金额或电价录入，需后端 v1.2.2 及以上。",style=UiType.metadata,color=muted)
  ServerNotice(action)
 }
 if(editing&&api!=null&&id!=null){
  var byPrice by remember{mutableStateOf(cost?.unitPrice?.isNotBlank()==true)}
  var value by remember{mutableStateOf(if(byPrice)cost?.unitPrice.orEmpty()else cost?.let{numberText(it.cents/100.0,2)}.orEmpty())}
  var points by remember{mutableStateOf(cost?.points?:false)}
  var issue by remember{mutableStateOf("")}
  val energy=record.number("chargePileEnergy")?.takeIf{it>0}?:record.number("chargeEnergy")?.takeIf{it>0}
  FlowDetailPanel({if(!action.busy)editing=false},title={Text("录入充电费用")},body={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
   CompactSegments(listOf(false to "总金额",true to "每度电价"),byPrice,{byPrice=it;value=""})
   OutlinedTextField(value,{value=it.take(14)},Modifier.fillMaxWidth(),label={Text(if(byPrice)"电价 · 元/kWh"else"总费用 · 元")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
   if(byPrice)Text(energy?.let{"计费电量 "+numberText(it)+" kWh；桩端电量优先，由后端计算最终费用。"}?:"暂无有效计费电量，请改为总金额录入。",style=UiType.metadata,color=muted)
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("使用积分抵扣",Modifier.weight(1f),style=UiType.label);Switch(points,{points=it})}
   Text("保存会更新后端记录，网页端与 App 共用。手动费用不会被家充自动计费覆盖。",style=UiType.metadata,color=muted)
   if(issue.isNotBlank())Text(issue,color=MaterialTheme.colorScheme.error,style=UiType.metadata)
   ServerNotice(action)
  }},confirm={CinemaButton({try{
   require(!byPrice||energy!=null){"暂无有效计费电量，请改为总金额"}
   val body=chargeCostBody(id,byPrice,value,points)
   action.run("后端费用已保存"){
    api.call("/car/charge/cost/save",body);onSaved();editing=false
   }
  }catch(e:Exception){issue=e.message?:"请检查费用输入"}},enabled=!action.busy){Text("保存至后端")}},dismiss={CinemaTextButton({editing=false},enabled=!action.busy){Text("取消")}})
 }
}
