package app.meridian.mobile
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class EnergyExplorerTest{
 @Test fun allIncludesUnknownEnergyButBucketsDoNotTreatUnknownAsZero(){
  val rows=listOf(JSONObject().put("id",1),JSONObject().put("id",2).put("tripEnergyConsumption",14),JSONObject().put("id",3).put("tripEnergyConsumption",23))
  assertEquals(3,filterEnergyTrips(rows,"all").size)
  assertEquals(listOf("2"),filterEnergyTrips(rows,"low").map{energyTripId(it)})
  assertEquals(listOf("3"),filterEnergyTrips(rows,"high").map{energyTripId(it)})
 }
 @Test fun detailHydrationPreservesListAddressesAndRejectsNullOverwrites(){
  val row=JSONObject().put("id",12).put("startLocation","杭州市甲地").put("durationMinutes",15)
  val detail=JSONObject().put("tripEnergyConsumption",13.2).put("startLocation",JSONObject.NULL)
  val merged=mergeEnergyTrip(row,detail)
  assertEquals(13.2,tripEnergyValue(merged)!!,0.0)
  assertEquals("杭州市甲地",merged.getString("startLocation"));assertEquals(15,merged.getInt("durationMinutes"));assertFalse(row.has("tripEnergyConsumption"))
 }
 @Test fun paginationDoesNotStopAtTheLocalArchiveLimit(){
  val response=JSONObject().put("data",JSONObject().put("total",800))
  assertTrue(energyPageHasMore(response,20,500));assertFalse(energyPageHasMore(response,20,800));assertFalse(energyPageHasMore(response,0,500))
 }
 @Test fun validZeroIsNotMissingAndInvalidIdsAreNotRequested(){
  assertEquals(0.0,tripEnergyValue(JSONObject().put("tripEnergyConsumption",0))!!,0.0)
  assertNull(tripEnergyValue(JSONObject().put("tripEnergyConsumption",-1)))
  assertEquals("3",energyTripId(JSONObject().put("id",JSONObject.NULL).put("tripId",3)))
  assertNull(energyTripId(JSONObject().put("id",JSONObject.NULL)))
 }
 @Test fun rankingDrillDownUsesItsOwnRangeAndAllTimeOmitsDateFilters(){
  val today=java.time.LocalDate.of(2026,11,7)
  fun request(window:String)=recordReadSpec(1,false,1,"desc","","all","",-1,energyRankingRange(window,today)).body
  val recent=request("thirtyDays")
  assertEquals("2026-10-09",recent.getString("startDate"))
  assertEquals("2026-11-07",recent.getString("endDate"))
  val all=request("all")
  assertFalse(all.has("startDate"))
  assertFalse(all.has("endDate"))
 }
}
