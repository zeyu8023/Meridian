package app.meridian.mobile

import org.json.JSONArray
import java.time.*
import java.time.format.DateTimeFormatter

internal data class ChargeProcessPoint(val time:String,val timestamp:Long?,val soc:Double?,val power:Double?,val voltage:Double?,val current:Double?)
internal fun chargeProcessPoints(samples:JSONArray):List<ChargeProcessPoint>{
 val points=samples.objects().mapNotNull{row->
  val raw=row.safeText("sampleTime")
  val time=runCatching{Instant.parse(raw)}.getOrNull()?.toEpochMilli()
   ?:runCatching{OffsetDateTime.parse(raw).toInstant().toEpochMilli()}.getOrNull()
   ?:runCatching{LocalDateTime.parse(raw.replace(' ','T')).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()}.getOrNull()
  val label=time?.let{Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))}?:raw.take(24)
  val soc=(row.number("batteryLevel")?:row.number("soc"))?.takeIf{it.isFinite()&&it in 0.0..100.0}
  val power=row.number("currentPowerKw")?.takeIf{it.isFinite()&&it>=0}
  val voltage=row.number("electricVoltageV")?.takeIf{it.isFinite()&&it>=0}
  val current=row.number("electricCurrentA")?.takeIf{it.isFinite()&&it>=0}
  if(listOf(soc,power,voltage,current).all{it==null})null else ChargeProcessPoint(label,time,soc,power,voltage,current)
 }
 return if(points.all{it.timestamp!=null})points.sortedBy{it.timestamp}else points
}
internal fun chargeTimeBounds(points:List<ChargeProcessPoint>):Pair<Long,Long>?{
 if(points.isEmpty()||points.any{it.timestamp==null})return null
 val first=points.first().timestamp!!;val last=points.last().timestamp!!
 return if(last>first)first to last else null
}
internal fun chargeProcessX(point:ChargeProcessPoint,index:Int,points:List<ChargeProcessPoint>,bySoc:Boolean,timeBounds:Pair<Long,Long>?=chargeTimeBounds(points)):Double{
 if(bySoc)return (point.soc?:0.0)/100.0
 return if(timeBounds!=null&&point.timestamp!=null)(point.timestamp-timeBounds.first).toDouble()/(timeBounds.second-timeBounds.first)
 else if(points.size<=1).5 else index.toDouble()/points.lastIndex
}
internal fun closestChargePoint(points:List<ChargeProcessPoint>,fraction:Double,bySoc:Boolean):Int{
 val bounds=if(bySoc)null else chargeTimeBounds(points)
 return points.indices.minByOrNull{kotlin.math.abs(chargeProcessX(points[it],it,points,bySoc,bounds)-fraction.coerceIn(0.0,1.0))}?:0
}
