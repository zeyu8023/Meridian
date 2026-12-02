package app.meridian.mobile
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EnergyWebAdaptationTest{
 @Test fun aggregatedRoutesResolveToDirectionalEndpointsWithoutInventingTripIds(){
  val query=energyRouteQuery(JSONObject().put("title","杭州市甲地 → 杭州市乙地").put("value","13.2 kWh/100km"))!!
  assertEquals("杭州市甲地",query.start);assertEquals("杭州市乙地",query.end)
  assertTrue(matchesEnergyRoute(JSONObject().put("startLocation","杭州市甲地").put("endLocation","杭州市乙地"),query))
  assertFalse(matchesEnergyRoute(JSONObject().put("startLocation","杭州市乙地").put("endLocation","杭州市甲地"),query))
  assertNull(energyRouteQuery(JSONObject().put("title","路线信息缺失")))
 }
 @Test fun routeMatchingDoesNotAcceptUnrelatedDestinations(){
  val query=EnergyRelatedQuery("路线",start="甲地",end="乙地")
  assertFalse(matchesEnergyRoute(JSONObject().put("startLocation","甲地").put("endLocation","乙地附近另一处"),query))
 }
 @Test fun drillDownPreservesDatesAndUsesSupportedTripParameters(){
  val base=recordReadSpec(7,false,2,"desc","","all","",-1,LocalDate.of(2026,10,1) to LocalDate.of(2026,10,31)).body
  val request=energyQueryRequest(base,EnergyRelatedQuery("路线",start="甲地",end="乙地"))
  assertEquals("甲地",request.getString("keyword"));assertEquals("2026-10-01",request.getString("startDate"));assertEquals(2,request.getInt("pageNum"));assertFalse(base.has("keyword"))
  val city=energyQueryRequest(base,EnergyRelatedQuery("城市",city="杭州市"))
  assertEquals("杭州市",city.getString("cityName"));assertFalse(city.has("keyword"))
 }
 @Test fun coreOverviewDoesNotInventMissingMetrics(){
  assertTrue(webCoreMetrics(JSONObject()).first.isEmpty())
  val groups=JSONArray().put(JSONObject().put("key","overview").put("title","总览").put("items",JSONArray().put(JSONObject().put("label","累计安全行驶").put("value","146天"))))
  val result=webCoreMetrics(JSONObject().put("lifetimeDashboard",JSONObject().put("metricGroups",groups)))
  assertEquals(1,result.first.size);assertEquals("146",result.first.single().value);assertEquals("天",result.first.single().unit)
 }
}
