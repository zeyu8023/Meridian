package app.meridian.mobile

import android.graphics.*
import android.text.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SaveAlt
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

internal fun statisticsShareMetrics(root:JSONObject,days:Int,mode:String):List<HomeMetricValue> = if(mode=="ad")assistedDrivingRows(root.optJSONObject("adData")?.optJSONObject("summary")?:JSONObject()).map{HomeMetricValue(it.label,it.value,it.unit,"服务端汇总")}.filter(::shareMetricAvailable)else statisticsMetricGroups(root).filter{!emptyChargeGroup(it)}.filter{if(mode=="energy")it.key in listOf("energy","efficiency") else it.key !in listOf("energy","efficiency")}.flatMap{group->group.items.objects().mapNotNull{item->
 val label=item.safeText("label");val raw=item.opt("value")
 if(label.isBlank()||listOf("地址","账号","车架","车牌","电话","姓名","位置").any{label.contains(it)}||raw is JSONObject||raw is org.json.JSONArray||raw is String&&!raw.matches(Regex("[0-9\\s.,:%+−—/小时分钟天次年月日kmWhKCM°℃()（）→-]*")))null else HomeMetricValue(label.take(40),homeValue(raw).take(80),item.safeText("unit").take(24),if(group.scope=="lifetime")"累计指标"else"近 $days 天")
}}.filter(::shareMetricAvailable)


@Composable internal fun StatisticsShare(root:JSONObject,trend:JSONObject?,days:Int,mode:String,request:Int=0,onConsumed:()->Unit={},reportTitle:String=if(mode=="ad")"智驾数据"else if(mode=="energy")"能耗分析"else"用车统计",periodLabel:String=if(mode=="ad")"服务端智驾汇总 · 非周期增量"else java.time.LocalDate.now().minusDays(days.toLong()-1).toString()+" — "+java.time.LocalDate.now(),extraCharts:List<ReportChart> = emptyList()){
 val colors=posterTheme(LocalPalette.current)
 val context=LocalContext.current;val action=rememberServerAction();var open by remember{mutableStateOf(false)};var image by remember{mutableStateOf<Bitmap?>(null)};var error by remember{mutableStateOf("")};var fullReport by remember{mutableStateOf(false)};var generating by remember{mutableStateOf(false)};var readyKey by remember{mutableStateOf("")};var coverStyle by remember{mutableStateOf("classic")};var nickname by remember{mutableStateOf("")}
 var imageSections by remember{mutableStateOf(emptyList<ReportPreviewSection>())}
 var expanded by remember{mutableStateOf(false)}
 if(expanded)image?.let{ReportImagePreview(it,imageSections){expanded=false}}
 var pendingSave by remember{mutableStateOf<Bitmap?>(null)}
 val savePicker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri->
  val bitmap=pendingSave
  pendingSave=null
  if(uri!=null&&bitmap!=null)action.run("图片已保存"){saveTripPoster(context,bitmap,uri)}
 }
 val sourceKey=listOf(root.toString(),trend.toString(),mode,days,extraCharts).toString()
 val exportKey=listOf(root.toString(),trend.toString(),days,mode,colors,reportTitle,periodLabel,fullReport,PrivacyMode.enabled,coverStyle,nickname,extraCharts).toString()
 LaunchedEffect(request){if(request>0){open=true;onConsumed()}}
 if(open)FlowDetailPanel(onDismiss={open=false},title={Text("统计分享")},body={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
 val metrics=remember(sourceKey){statisticsShareMetrics(root,days,mode)}
 val charts=remember(sourceKey){
  val combined=(extraCharts+reportCharts(root,trend,mode)).distinctBy{it.title}
  if(extraCharts.isEmpty())combined else combined.sortedBy{when{it.title.contains("里程")&&!it.title.contains("智驾")->0;it.title.contains("能耗")->1;it.title.contains("费用")->2;else->3}}
 }
 CompactSegments(listOf(false to "精简分享",true to "完整报告"),fullReport,{if(fullReport!=it){generating=true;fullReport=it}})
 CompactSegments(listOf("classic" to "经典","minimal" to "留白","gallery" to "画廊"),coverStyle,{if(coverStyle!=it){generating=true;coverStyle=it}})
 OutlinedTextField(nickname,{val next=it.take(22);if(nickname!=next){generating=true;nickname=next}},placeholder={Text("车辆昵称（可选，不含车辆标识）",fontSize=12.sp)},singleLine=true,modifier=Modifier.fillMaxWidth())
 Text(if(fullReport)"全部有效指标与图表"else if(root.optBoolean("_meridianVehicleReport"))"六项关键数据与最多3张图表"else"重点数据与最多3张图表",fontSize=12.sp,color=muted)
 Text("仅分享统计指标与趋势，不含账号、车辆标识、地址和轨迹。累计指标会单独标注。",fontSize=12.sp,lineHeight=19.sp,color=muted)
 LaunchedEffect(exportKey){generating=true;error="";try{delay(220);val headers=if(root.optBoolean("_meridianVehicleReport"))reportKeyMetrics(metrics)else emptyList()
val coreLabels=setOf("里程","统计期里程","本期里程","周期里程","行驶耗电","总耗电","总耗电量","平均能耗","平均电耗","已记支出","每公里已记费用","智驾里程")
val selection=shareReportContent(if(headers.isEmpty())metrics else metrics.filter{it.label !in coreLabels},charts,fullReport);val sections=mutableListOf<ReportPreviewSection>();image=withContext(Dispatchers.Default){usagePoster(reportTitle,periodLabel,selection.metrics.map{if(it.trend.startsWith("近 "))it.copy(trend=periodLabel)else it},visualCharts=selection.charts,colors=colors,coverStyle=coverStyle,nickname=nickname,headerMetrics=headers,reportNote=listOf(root.safeText("_meridianExpenseNote"),root.safeText("_meridianCoverageNote")).filter{it.isNotBlank()}.joinToString("\n"),onSection={name,y->sections.add(ReportPreviewSection(name,y))})};imageSections=sections;readyKey=exportKey}catch(e:Exception){if(e is CancellationException)throw e;error="图片生成失败，请重试"}finally{generating=false}}
 Box(Modifier.fillMaxWidth().height(24.dp)){if(generating)FlowLoading(label="正在排版统计图片…")}
 if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
 image?.let{full->
  var preview by remember{mutableStateOf<Bitmap?>(null)}
  LaunchedEffect(full){preview=withContext(Dispatchers.Default){if(full.width>540)Bitmap.createScaledBitmap(full,540,(full.height*540L/full.width).toInt().coerceAtLeast(1),true)else full}}
  preview?.let{Image(it.asImageBitmap(),"统计分享预览，点击放大",Modifier.fillMaxWidth().clickable{expanded=true})}
  CinemaTextButton({expanded=true}){Text("放大阅读报告")}
 }
 }},confirm={
  val ready=image!=null&&readyKey==exportKey&&!action.busy&&!generating&&error.isBlank()&&pendingSave==null
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
   CinemaOutlineButton({
    image?.let{bitmap->
     if(Build.VERSION.SDK_INT>=29)action.run("已保存到相册 · Meridian"){saveTripPoster(context,bitmap)}
     else {pendingSave=bitmap;try{savePicker.launch("Meridian-报告.png")}catch(_:Exception){pendingSave=null;error="无法打开保存位置"}}
    }
   },Modifier.weight(1f),enabled=ready){Icon(Icons.Outlined.SaveAlt,null,Modifier.size(18.dp));Text("保存图片")}
   CinemaButton({image?.let{bitmap->action.run{shareTripPoster(context,bitmap,"统计图片")}}},Modifier.weight(1f),enabled=ready){Text("分享图片")}
  }
  ServerNotice(action)
 },dismiss={CinemaTextButton({open=false}){Text("取消")}})

}
