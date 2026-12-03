package app.meridian.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.*
import java.time.LocalDate

/** Reads the same date range as records, independently of the home summary. */
@Composable internal fun DailyTripsPage(api:Api,carId:Any,date:LocalDate,metrics:JSONArray,showReport:Boolean=true,onClose:()->Unit){
 val scope=rememberCoroutineScope()
 val trips=remember(carId,date){mutableStateListOf<JSONObject>()}
 var charges by remember(carId,date){mutableStateOf(emptyList<JSONObject>())}
 var chargeDetail by remember(carId,date){mutableStateOf<JSONObject?>(null)}
 var chargePage by remember(carId,date){mutableIntStateOf(1)}
 var chargeBusy by remember(carId,date){mutableStateOf(false)}
 var chargeMore by remember(carId,date){mutableStateOf(true)}
 var chargeError by remember(carId,date){mutableStateOf("")}
 suspend fun loadCharges(){
  if(chargeBusy||!chargeMore)return
  chargeBusy=true
  chargeError=""
  try {
   val spec=recordReadSpec(carId,true,chargePage,"desc","","all","",-1,date to date)
   val response=api.call(spec.path,spec.body)
   val batch=recordRows(response)?.objects()?:error("充电记录格式无效")
   val matched=batch.filter{chartDate(it.safeText("startTime",it.safeText("chargeStartTime")))==date}
   charges=charges+matched
   chargeMore=batch.isNotEmpty()&&matched.size==batch.size&&energyPageHasMore(response,batch.size,chargePage*20)
   chargePage++
  } catch(e:CancellationException){throw e}
  catch(_:Exception){chargeError="当天充电记录读取失败"}
  finally{chargeBusy=false}
 }
 var page by remember(carId,date){mutableIntStateOf(1)}
 var busy by remember(carId,date){mutableStateOf(false)}
 var more by remember(carId,date){mutableStateOf(true)}
 var loaded by remember(carId,date){mutableStateOf(false)}
 var error by remember(carId,date){mutableStateOf("")}
 var selected by remember(carId,date){mutableStateOf<JSONObject?>(null)}
 var detailBusy by remember{mutableStateOf(false)}
 var detailError by remember{mutableStateOf("")}
 suspend fun load(){
  if(busy)return
  busy=true;error=""
  try{
   val spec=recordReadSpec(carId,false,page,"desc","","all","",-1,date to date)
   val response=api.call(spec.path,spec.body)
   val batch=recordRows(response)?.objects()?:throw IllegalStateException()
   val payload=response.optJSONObject("data")?:response
   val total=payload.number("total")?:payload.number("totalCount")?:response.number("total")
   trips.addAll(batch);loaded=true;page++
   more=batch.isNotEmpty()&&(if(total!=null)trips.size<total else batch.size>=20)
  }catch(e:CancellationException){throw e}catch(_:Exception){error="当天行程读取失败，请重试"}finally{busy=false}
 }
 LaunchedEffect(carId,date){load()}
 LaunchedEffect(carId,date){loadCharges()}
 FullscreenDataPage("${date.monthValue}月${date.dayOfMonth}日 · 行程与充电",onClose){
  if(showReport)VehicleReport(api,carId,"day",date,initialDaily=metrics)
  Text("用车时间轴 · 已加载 ${trips.size} 趟行程、${charges.size} 次补能",fontSize=14.sp,color=muted)
  val timeline=(trips.map{it to false}+charges.map{it to true}).sortedByDescending{(row,charge)->
   if(charge)row.safeText("startTime",row.safeText("chargeStartTime")).replace('T',' ')else row.safeText("tripStartTime").replace('T',' ')
  }
  timeline.forEach{(trip,charge)->TripTimelineCard(trip,charge){
   if(charge){chargeDetail=trip;return@TripTimelineCard}
   if(!detailBusy)scope.launch{
    detailBusy=true;detailError=""
    try{
     val id=trip.opt("id")?:trip.opt("tripId")?:throw IllegalStateException()
     selected=api.call("/car/trip/getDetail",JSONObject().put("tripId",id)).optJSONObject("data")?:throw IllegalStateException()
    }catch(e:CancellationException){throw e}catch(_:Exception){detailError="行程详情读取失败，请再次点击该行程重试"}finally{detailBusy=false}
   }
  }}
  if(busy||detailBusy)FlowLoading(label=if(detailBusy)"正在读取行程详情…"else"正在读取当天行程…")
  if(detailError.isNotBlank())Text(detailError,color=MaterialTheme.colorScheme.error)
  if(error.isNotBlank()){Text(error,color=MaterialTheme.colorScheme.error);CinemaOutlineButton({scope.launch{load()}},enabled=!busy){Text("重试读取行程")}}
  if(chargeBusy)FlowLoading(label="正在读取当天充电…")
  if(chargeError.isNotBlank())Panel{Text(chargeError,color=MaterialTheme.colorScheme.error);CinemaOutlineButton({scope.launch{loadCharges()}}){Text("重试读取充电")}}
  if(chargePage>1&&chargeMore&&!chargeBusy&&chargeError.isBlank())CinemaTonalButton({scope.launch{loadCharges()}},Modifier.fillMaxWidth()){Text("加载更多充电记录")}
  if(loaded&&trips.isEmpty()&&chargePage>1&&charges.isEmpty()&&!busy&&!chargeBusy)Panel{Text("当天暂无行程和充电记录",color=muted)}
  if(loaded&&more&&!busy&&error.isBlank())CinemaTonalButton({scope.launch{load()}},Modifier.fillMaxWidth()){Text("加载更多行程")}
 }
 selected?.let{TripDetailPage(api,it){selected=null}}
 chargeDetail?.let{ChargeDetailPage(it,api,carId=carId){chargeDetail=null}}
}
