package app.meridian.mobile
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.time.LocalDate

/** Status history's totalMileage is already in km, as displayed by the web client. */
internal fun statusOdometer(response:JSONObject?):Double?=recordRows(response)?.objects()?.mapNotNull{it.number("totalMileage")?.takeIf{v->v>=0}}?.maxOrNull()
@Composable internal fun HomeOdometer(api:Api,carId:Any,overview:JSONObject,car:JSONObject,refreshKey:Long){
 val direct=(overview.number("totalMileage")?:car.number("totalMileage"))?.takeIf{it>=0}
 var mileage by remember(api.base,api.accountScope,carId){mutableStateOf<Double?>(null)}
 LaunchedEffect(api.base,api.accountScope,carId,refreshKey,direct){
  if(direct!=null){mileage=direct;return@LaunchedEffect}
  val today=LocalDate.now()
  val body=JSONObject().put("carId",carId).put("startDate",today.minusDays(29).toString()).put("endDate",today.toString()).put("pageNum",1).put("pageSize",20)
  mileage=statusOdometer(api.memoryRead("/car/status/history",body))?:mileage
  try{mileage=statusOdometer(api.call("/car/status/history",body))?:mileage}catch(e:CancellationException){throw e}catch(_:Exception){/* Keep the last known reading. */}
 }
 Text("总行驶里程  "+numberText(direct?:mileage)+" km",fontSize=13.sp,lineHeight=19.sp,color=ink)
}
