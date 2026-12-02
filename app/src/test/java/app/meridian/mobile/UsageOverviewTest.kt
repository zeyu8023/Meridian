package app.meridian.mobile
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class UsageOverviewTest{
 private fun group(scope:String,label:String,value:Any)=JSONObject().put(scope,JSONObject().put("metricGroups",JSONArray().put(JSONObject().put("key","trip").put("title","行程").put("items",JSONArray().put(JSONObject().put("label",label).put("value",value))))))
 @Test fun weekOverviewNeverUsesLifetimeMileageAsWeeklyMileage(){
  assertTrue(weekUsageMetrics(group("lifetimeDashboard","统计期里程","13000 km")).isEmpty())
  val values=weekUsageMetrics(group("periodDashboard","统计期里程","350 km"))
  assertEquals("350",values.single().value);assertEquals("km",values.single().unit)
 }
 @Test fun weekSamplesKeepExactlyTheRequestedSevenDaysAndConvertMeters(){
  val rows=JSONArray().put(JSONObject().put("date","2026-10-30").put("mileage",1000)).put(JSONObject().put("date","2026-10-31").put("mileage",2000)).put(JSONObject().put("date","20261106").put("mileage",3000)).put(JSONObject().put("date","2026-11-07").put("mileage",4000))
  val samples=weeklyMileageSamples(JSONObject().put("mileageStats",rows),LocalDate.of(2026,11,6))
  assertEquals(2,samples.size);assertEquals(5.0,samples.sumOf{it.value},0.0)
 }
 @Test fun chartDatesAcceptCompleteCompactDatesWithoutGuessingMissingYears(){
  assertEquals(LocalDate.of(2026,11,6),chartDate("20261106"));assertNull(chartDate("11-06"));assertNull(chartDate("20261345"))
 }
}
