package app.meridian.mobile

import org.json.JSONArray
import java.time.*
import java.time.format.DateTimeFormatter

internal data class ChargeProcessPoint(val time:String,val timestamp:Long?,val soc:Double?,val power:Double?,val voltage:Double?,val current:Double?,val sourceIndex:Int=0)
internal fun chargeProcessPoints(samples:JSONArray):List<ChargeProcessPoint>{
 val points=samples.objects().mapIndexedNotNull{sourceIndex,row->
  val raw=row.safeText("sampleTime")
  val time=runCatching{Instant.parse(raw)}.getOrNull()?.toEpochMilli()
   ?:runCatching{OffsetDateTime.parse(raw).toInstant().toEpochMilli()}.getOrNull()
   ?:runCatching{LocalDateTime.parse(raw.replace(' ','T')).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()}.getOrNull()
  val label=time?.let{Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))}?:raw.take(24)
  val soc=(row.number("batteryLevel")?:row.number("soc"))?.takeIf{it.isFinite()&&it in 0.0..100.0}
  val power=row.number("currentPowerKw")?.takeIf{it.isFinite()&&it>=0}
  val voltage=row.number("electricVoltageV")?.takeIf{it.isFinite()&&it>=0}
  val current=row.number("electricCurrentA")?.takeIf{it.isFinite()&&it>=0}
  if(listOf(soc,power,voltage,current).all{it==null})null else ChargeProcessPoint(label,time,soc,power,voltage,current,sourceIndex)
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

internal fun chargeProcessRuns(all:List<ChargeProcessPoint>,visible:List<ChargeProcessPoint>):List<List<Int>>{
 val positions=all.mapIndexed{i,p->p.sourceIndex to i}.toMap()
 val originalOrdered=all.zipWithNext().all{it.first.sourceIndex<it.second.sourceIndex}
 val intervals=all.zipWithNext().mapNotNull{(a,b)->if(a.timestamp!=null&&b.timestamp!=null)(b.timestamp-a.timestamp).takeIf{it>0}else null}.sorted()
 val gap=if(intervals.size>=3)maxOf(120_000L,intervals[intervals.size/2]*3)else Long.MAX_VALUE
 val result=mutableListOf<MutableList<Int>>()
 visible.forEachIndexed{i,p->
  val previous=visible.getOrNull(i-1)
  val missing=previous!=null&&((positions[p.sourceIndex]?:0)-(positions[previous.sourceIndex]?:0)>1||(originalOrdered&&p.sourceIndex-previous.sourceIndex>1)||(p.timestamp!=null&&previous.timestamp!=null&&p.timestamp-previous.timestamp>gap))
  if(i==0||missing)result.add(mutableListOf())
  result.last().add(i)
 }
 return result
}
internal data class ChargeInterval(val startSoc:Double,val endSoc:Double,val elapsedMs:Long,val coveredMs:Long,val averagePower:Double?,val peak:Double?)
internal fun chargeInterval(all:List<ChargeProcessPoint>,low:Double,high:Double):ChargeInterval?{
 val selected=all.filter{it.soc!=null&&it.soc in low..high&&it.timestamp!=null}
 if(selected.size<2)return null
 val first=selected.first();val last=selected.last();val span=last.timestamp!!-first.timestamp!!
 if(span<=0)return null
 val power=selected.filter{it.power!=null};var duration=0L;var weighted=0.0
 chargeProcessRuns(all,power).forEach{run->run.zipWithNext().forEach{(a,b)->
  val dt=power[b].timestamp!!-power[a].timestamp!!
  if(dt>0){duration+=dt;weighted+=(power[a].power!!+power[b].power!!)/2*dt}
 }}
 return ChargeInterval(first.soc!!,last.soc!!,span,duration,if(duration>0)weighted/duration else null,power.maxOfOrNull{it.power!!})
}
