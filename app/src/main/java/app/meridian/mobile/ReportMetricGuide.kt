package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp

@Composable internal fun ReportMetricGuide(){
 var open by remember{mutableStateOf(false)}
 CinemaTextButton({open=true}){Text("指标口径与数据说明",style=UiType.metadata)}
 if(open)FlowDetailPanel(onDismiss={open=false},title={Text("如何理解报告数据")},body={
  Column(verticalArrangement=Arrangement.spacedBy(14.dp)){
   Text("里程与耗电",style=UiType.label,color=ink)
   Text("总公里数和总耗电量采用所选周期的服务端统计。平均能耗沿用服务端口径及单位，不能直接把每日平均值再次平均。",style=UiType.label,color=muted)
   Text("费用与每公里成本",style=UiType.label,color=ink)
   Text("总费用＝同期本机账本实记费用＋自动充电估算。每公里费用＝总费用÷同期总里程。没有账单或里程时显示 —；估算不等于实际支付。",style=UiType.label,color=muted)
   Text("智驾里程与占比",style=UiType.label,color=ink)
   Text("智驾公里数合计已返回的按日辅助驾驶记录；占比＝智驾里程÷同期总里程。数据不完整时保留已统计里程，暂不计算完整占比。辅助驾驶不等于自动驾驶。",style=UiType.label,color=muted)
   Text("日历与同期对比",style=UiType.label,color=ink)
   Text("— 表示数据未返回，0 表示已确认无里程，不会把缺失日期当作零。当前周期的同期比较只使用双方已结束的日期，避免半天与全天直接比较。",style=UiType.label,color=muted)
  }
 },confirm={CinemaButton({open=false}){Text("知道了")}})
}
