package app.meridian.mobile

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class ChargeProcessDataTest{
 private fun row(time:String,soc:Double?,power:Double?)=JSONObject().put("sampleTime",time).apply{soc?.let{put("batteryLevel",it)};power?.let{put("currentPowerKw",it)}}
 @Test fun batteryAndPowerRemainPairedWhenEitherFieldIsMissing(){
  val points=chargeProcessPoints(JSONArray().put(row("2026-11-01T08:00:00Z",20.0,80.0)).put(row("2026-11-01T08:01:00Z",null,120.0)).put(row("2026-11-01T08:02:00Z",50.0,30.0)))
  val pairs=points.filter{it.soc!=null&&it.power!=null}
  assertEquals(2,pairs.size);assertEquals(20.0,pairs[0].soc!!,.001);assertEquals(80.0,pairs[0].power!!,.001)
  assertEquals(50.0,pairs[1].soc!!,.001);assertEquals(30.0,pairs[1].power!!,.001)
  assertNull(points[1].soc)
 }
 @Test fun touchSelectionUsesBatteryLevelRatherThanSampleArrayIndex(){
  val points=chargeProcessPoints(JSONArray().put(row("",10.0,30.0)).put(row("",20.0,80.0)).put(row("",90.0,10.0)))
  assertEquals(1,closestChargePoint(points,.21,true));assertEquals(2,closestChargePoint(points,.85,true))
 }
 @Test fun timeAxisUsesActualSamplingIntervalsAndSortsKnownTimes(){
  val points=chargeProcessPoints(JSONArray().put(row("2026-11-01T08:08:00Z",80.0,20.0)).put(row("2026-11-01T08:00:00Z",20.0,90.0)).put(row("2026-11-01T08:01:00Z",30.0,80.0)))
  assertEquals(20.0,points.first().soc!!,.001)
  assertEquals(.125,chargeProcessX(points[1],1,points,false),.0001)
 }
 @Test fun duplicateSocSamplesAndMeasuredZeroRemainAvailable(){
  val points=chargeProcessPoints(JSONArray().put(row("",80.0,50.0)).put(row("",80.0,40.0)).put(row("",100.0,0.0)))
  assertEquals(3,points.size);assertEquals(0.0,points.last().power!!,.0001)
 }
 @Test fun invalidValuesAreUnknownRatherThanInventedZero(){
  val points=chargeProcessPoints(JSONArray().put(row("",101.0,30.0)).put(row("",50.0,-1.0)))
  assertNull(points[0].soc);assertNull(points[1].power)
 }
 @Test fun calendarAlwaysShowsKnownMileageAndKeepsUnknownDistinctFromZero(){
  assertEquals("—",reportCalendarNumber(null));assertEquals("0",reportCalendarNumber(0.0))
  assertEquals("12.3",reportCalendarNumber(12.3));assertEquals("245",reportCalendarNumber(245.0));assertEquals("—",reportCalendarNumber(-1.0))
 }
}
