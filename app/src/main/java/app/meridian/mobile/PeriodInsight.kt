package app.meridian.mobile

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

@Composable
internal fun PeriodInsight(api:Api,carId:Any,scene:String,period:String,revision:Any){
 var summary by remember(api.base,api.accountScope,carId,scene,period){mutableStateOf("")}
 LaunchedEffect(api,api.accountScope,carId,scene,period,revision){
  if(api.offlineOnly)return@LaunchedEffect
  try {
   val body=JSONObject().put("carId",carId).put("scene",scene).put("period",period)
   api.streamEndpoint("/car/trip/insight/stream",body,trackActive=false){event->
    if(event.safeText("type") in listOf("pending","analysis")){
     event.optJSONObject("insight")?.safeText("summary")?.takeIf{it.isNotBlank()}?.let{summary=it}
    }
   }
  } catch(e:CancellationException){throw e}
  catch(_:Exception){/* Older backends may not provide period insights. */}
 }
 if(summary.isNotBlank())Text("AI 简评 · "+privateProse(summary),style=UiType.label,color=muted)
}

internal fun assistantSourceLabel(source:String):String? = when(source.trim().uppercase()){
 "WEB"->"Web"
 "OPEN_API"->"开放 API"
 else->null
}
