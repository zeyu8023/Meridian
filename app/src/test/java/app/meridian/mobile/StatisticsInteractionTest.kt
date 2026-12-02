package app.meridian.mobile
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class StatisticsInteractionTest{
 @Test fun embeddedUnitsAreSeparatedAndNeverRepeated(){
  assertEquals("2116.9" to "km",statisticValueParts("2116.9 km",""))
  assertEquals("36.9" to "km/h",statisticValueParts("36.9 km/h","km/h"))
  assertEquals("14.2" to "kWh/100km",statisticValueParts("14.2 kWh/100km",""))
 }
 @Test fun compoundDurationIsPreserved(){assertEquals("2小时47分钟" to "",statisticValueParts("2小时47分钟",""))}
 @Test fun missingUnitsDoNotCreateAVisiblePlaceholder(){assertEquals("—" to "",statisticValueParts("—",""))}
 @Test fun lifetimeDashboardWinsOverLegacyPeriodLabel(){
  fun dashboard(value:Double)=JSONObject().put("metricGroups",JSONArray().put(JSONObject().put("key","trip").put("title","行程").put("items",JSONArray().put(JSONObject().put("label","统计期里程").put("value","$value km")))))
  val root=JSONObject().put("periodDashboard",dashboard(2116.9)).put("lifetimeDashboard",dashboard(12979.5))
  val groups=statisticsMetricGroups(root)
  assertEquals("2116.9",metricTableRows(groups.first{it.scope=="period"}.items,"period").single().value)
  val lifetime=metricTableRows(groups.first{it.scope=="lifetime"}.items,"lifetime").single()
  assertEquals("累计里程",lifetime.label);assertEquals("12979.5",lifetime.value)
 }
 @Test fun genericScopeTextDoesNotMakeEveryRowExpandable(){
  val rows=metricTableRows(JSONArray().put(JSONObject().put("label","平均速度").put("value","36.9 km/h").put("meta","累计表现")))
  assertEquals("",rows.single().detail)
 }
}
