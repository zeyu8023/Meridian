package app.meridian.mobile
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class StatisticsPresentationTest{
 @Test fun odometerUsesStatusKilometresWithoutConvertingToTripDistance(){
  val response=JSONObject().put("data",JSONObject().put("list",JSONArray().put(JSONObject().put("totalMileage",13046)).put(JSONObject().put("totalMileage",13040)).put(JSONObject().put("totalMileage",JSONObject.NULL))))
  assertEquals(13046.0,statusOdometer(response)!!,0.0)
  assertNull(statusOdometer(JSONObject().put("data",JSONArray().put(JSONObject().put("drivingMileage",3000)))))
 }
 @Test fun assistedDrivingKeepsZeroAndDoesNotInventMissingValues(){
  val summary=JSONObject().put("adMileage",0).put("apaCnt",0).put("parkingCnt",9).put("avpCnt",JSONObject.NULL)
  val rows=assistedDrivingRows(summary)
  assertEquals(2,rows.size);assertEquals("0",rows.first{it.label=="自动泊车"}.value)
  assertFalse(rows.any{it.label=="代客泊车"})
 }
 @Test fun assistedDrivingReadsWebRatiosAndMilliseconds(){
  val rows=assistedDrivingRows(JSONObject().put("hnoaMileage",125.6).put("hnoaMileageRatio",.47).put("adDurationMs",3600000).put("adActiveDays",4))
  assertTrue(rows.first{it.label=="高速领航"}.detail.contains("47%"))
  assertEquals(durationText(3600000),rows.first{it.label=="辅助驾驶时长"}.value)
  assertEquals("4",rows.first{it.label=="智驾活跃天数"}.value)
 }
 @Test fun malformedRatiosNeverAppearAsPercentages(){
  val row=assistedDrivingRows(JSONObject().put("hnoaMileage",10).put("hnoaMileageRatio",47)).single()
  assertEquals("",row.detail)
 }
 @Test fun metricTableKeepsUnitsAndOptionalComparisons(){
  val rows=metricTableRows(JSONArray().put(JSONObject().put("label","平均能耗").put("value",14.2).put("unit","kWh/100km").put("trend","较前期下降2%")))
  assertEquals("kWh/100km",rows.single().unit);assertTrue(rows.single().detail.contains("下降2%"))
 }
 @Test fun assistedDrivingShareExcludesGeneralVehicleStatistics(){
  val root=JSONObject().put("adData",JSONObject().put("summary",JSONObject().put("hnoaMileage",100).put("apaCnt",3)))
  val metrics=statisticsShareMetrics(root,30,"ad")
  assertTrue(metrics.any{it.label=="高速领航"});assertFalse(metrics.any{it.label.contains("充电")})
  val charts=reportCharts(root,null,"ad")
  assertEquals(listOf("km","次"),charts.map{it.unit});assertEquals(2,charts.size)
 }
}
