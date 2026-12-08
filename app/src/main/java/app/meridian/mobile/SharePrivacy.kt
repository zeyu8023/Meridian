package app.meridian.mobile

import org.json.JSONObject
import android.content.Context

data class SharePrivacy(val hideAddresses:Boolean=true,val hideRoute:Boolean=true,val hideTime:Boolean=true){val protected get()=hideAddresses||hideRoute||hideTime}
internal class TripSharePreferences(context: Context) {
 private val preferences = context.getSharedPreferences("trip_share_privacy", Context.MODE_PRIVATE)

 fun read() = SharePrivacy(
  hideAddresses = preferences.getBoolean("hide_addresses", true),
  hideRoute = preferences.getBoolean("hide_route", true),
  hideTime = preferences.getBoolean("hide_time", true)
 )

 fun save(privacy: SharePrivacy) {
  preferences.edit()
   .putBoolean("hide_addresses", privacy.hideAddresses)
   .putBoolean("hide_route", privacy.hideRoute)
   .putBoolean("hide_time", privacy.hideTime)
   .apply()
 }
}

data class ShareSnapshot(val data:JSONObject,val insight:JSONObject?)

/** Prepare a separate export snapshot; never alter vehicle data or mask by drawing over text. */
fun prepareShareSnapshot(original:JSONObject,insight:JSONObject?,privacy:SharePrivacy):ShareSnapshot{
 val data=JSONObject(original.toString())
 tripRangeValue(original)?.let{data.put("startRemainingRange",it)};tripRangeValue(original,true)?.let{data.put("endRemainingRange",it)}
 val allowed=setOf("energyCalculated","combinedTrip","segmentCount","elapsedMinutes","stopMinutes","idlePowerConsumption","energyPerformance","tracks","tripStartTime","tripEndTime","startLocation","endLocation","startAddress","endAddress","startLocationName","endLocationName","track","locationTrack","points","tripStartLatitude","tripStartLongitude","tripEndLatitude","tripEndLongitude","mileageKm","drivingMileage","durationMinutes","drivingDuration","avgSpeed","maxSpeed","tripEnergyConsumption","totalPowerConsumption","startRemainingRange","endRemainingRange","consumptionAchievementRate")
 data.keys().asSequence().toList().filterNot{it in allowed}.forEach{data.remove(it)}
 data.optJSONArray("tracks")?.let{tracks->data.put("tracks",org.json.JSONArray(tracks.objects().map{prepareShareSnapshot(it,null,privacy).data}))}
 if(privacy.hideRoute)data.remove("tracks")
 if(privacy.hideAddresses){for(key in listOf("startLocation","startAddress","startLocationName"))data.put(key,"起点地址已隐藏");for(key in listOf("endLocation","endAddress","endLocationName"))data.put(key,"终点地址已隐藏")}
 if(privacy.hideRoute){for(key in listOf("track","locationTrack","points","tripStartLatitude","tripStartLongitude","tripEndLatitude","tripEndLongitude"))data.remove(key)}
 if(privacy.hideTime){data.put("tripStartTime",shareDate(data.safeText("tripStartTime")));data.put("tripEndTime","");data.remove("startTime");data.remove("endTime")}
 // Free-form analysis can repeat addresses, coordinates and times; omit it in protected exports.
 return ShareSnapshot(data,if(privacy.protected)null else insight?.let{JSONObject(it.toString())})
}

private fun shareDate(raw: String): String {
 val timestamp = raw.toLongOrNull()
 if(timestamp != null && raw.length in listOf(10,13)){
  val millis = if(raw.length == 10) timestamp * 1000 else timestamp
  return java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
 }
 return chartDate(raw)?.toString() ?: "—"
}
