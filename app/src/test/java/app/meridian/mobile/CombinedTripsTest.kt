package app.meridian.mobile
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
class CombinedTripsTest{
 private fun row(id:Int,start:String,end:String,km:Double,energy:Double)=JSONObject().put("id",id).put("tripStartTime","2026-12-08 $start:00").put("tripEndTime","2026-12-08 $end:00").put("mileageKm",km).put("durationMinutes",60).put("totalPowerConsumption",energy)
 @Test fun weightedEnergyAndStops(){val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);val s=combinedTripSummary(listOf(b,a));assertEquals(150.0,s.getDouble("mileageKm"),0.001);assertEquals(20.0,s.getDouble("stopMinutes"),0.001);assertEquals(140.0,s.getDouble("elapsedMinutes"),0.001);assertEquals(13.3333,s.getDouble("tripEnergyConsumption"),0.001)}
 @Test fun missingEnergyNotZero(){val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);b.remove("totalPowerConsumption");assertFalse(combinedTripSummary(listOf(a,b)).has("tripEnergyConsumption"))}
 @Test(expected=IllegalArgumentException::class) fun overlappingRejected(){combinedTripSummary(listOf(row(1,"08:00","09:00",1.0,1.0),row(2,"08:30","10:00",1.0,1.0)))}
 @Test fun recommendationNeedsCoordinatesAndShortStop(){val a=row(1,"08:00","09:00",1.0,1.0);val b=row(2,"09:20","10:20",1.0,1.0);assertFalse(recommendCombinedTrips(a,b));a.put("endLocation","长安服务区");b.put("startLocation","长安服务区");a.put("tripEndLatitude",30.0).put("tripEndLongitude",120.0);b.put("tripStartLatitude",30.001).put("tripStartLongitude",120.0);assertTrue(recommendCombinedTrips(a,b));b.put("tripStartLatitude",31.0);assertFalse(recommendCombinedTrips(a,b))}
 @Test fun automaticallyChainsThreeSegmentsAndHonorsUnmerge(){
  val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);val c=row(3,"10:30","11:30",30.0,5.0)
  listOf(a,b,c).forEach{it.put("startLocation","长安服务区").put("endLocation","长安服务区").put("tripStartLatitude",30.0).put("tripStartLongitude",120.0).put("tripEndLatitude",30.0).put("tripEndLongitude",120.0)}
  assertEquals(3,automaticTripChains(listOf(c,a,b)).single().size)
  assertEquals(2,automaticTripChains(listOf(a,b,c),setOf(combinedTripPair(a,b))).single().size)
 }
 @Test fun distributionWeightedByEnergyAndScoresByTime(){
  val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,30.0)
  a.put("energyPerformance",org.json.JSONArray().put(JSONObject().put("item","驱动").put("score",80)).put(JSONObject().put("item","空调").put("score",20)))
  b.put("energyPerformance",org.json.JSONArray().put(JSONObject().put("item","驱动").put("score",40)).put(JSONObject().put("item","空调").put("score",60)))
  val result=combinedTripSummary(listOf(a,b));val chart=performance(result.opt("energyPerformance")).toMap()
  assertEquals(50.0,chart.getValue("驱动"),0.001);assertEquals(50.0,chart.getValue("空调"),0.001)
  assertEquals(2,result.getJSONArray("tracks").length())
 }
 @Test fun fallbackEnergyUsesDistanceInsteadOfAverageRates(){val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);a.remove("totalPowerConsumption");a.put("tripEnergyConsumption",10);assertEquals(20.0,combinedTripSummary(listOf(a,b)).getDouble("totalPowerConsumption"),0.001)}
 @Test fun combinedShareKeepsTotalsButProtectsNestedLocations(){
  val a=row(1,"08:00","09:00",100.0,10.0).put("startLocation","杭州市详细地址");val b=row(2,"09:20","10:20",50.0,10.0).put("endLocation","南京市详细地址")
  val data=combinedTripSummary(listOf(a,b))
  val hidden=prepareShareSnapshot(data,null,SharePrivacy(true,true,true)).data
  assertFalse(hidden.has("tracks"));assertEquals(140.0,hidden.getDouble("elapsedMinutes"),0.001);assertEquals(150.0,hidden.getDouble("mileageKm"),0.001)
  val partial=prepareShareSnapshot(data,null,SharePrivacy(true,false,true)).data
  assertFalse(partial.getJSONArray("tracks").toString().contains("详细地址"));assertFalse(partial.getJSONArray("tracks").toString().contains("08:00"))
 }
 @Test fun cityStopsNeverAutoMergeAndOldAutoGroupsAreRemoved(){
  val a=row(1,"08:00","09:00",1.0,1.0).put("endLocation","杭州市超市").put("tripEndLatitude",30.0).put("tripEndLongitude",120.0)
  val b=row(2,"09:20","10:20",1.0,1.0).put("startLocation","杭州市超市").put("tripStartLatitude",30.0).put("tripStartLongitude",120.0)
  assertFalse(recommendCombinedTrips(a,b))
  val archive=JSONObject().put("old",JSONObject().put("automatic",true).put("trips",org.json.JSONArray(listOf(a,b))))
  assertEquals(0,revalidateAutomaticGroups(archive).length())
  archive.getJSONObject("old").put("automatic",false);assertTrue(revalidateAutomaticGroups(archive).has("old"))
 }
 @Test fun serviceAreaNeedsMatchingNamesAndNearbyIsNotEnough(){
  val a=JSONObject().put("endLocation","长安服务区");val b=JSONObject().put("startLocation","嘉兴服务区");assertFalse(serviceAreaStop(a,b))
  b.put("startLocation","长安服务区附近");assertFalse(serviceAreaStop(a,b));b.put("startLocation","长安服务区(沪杭高速)附近");assertTrue(serviceAreaStop(a,b))
 }
 @Test fun manualHistoryIncludesEarlierPagesAndKeepsStableIds(){
  val newer=row(2,"10:00","11:00",1.0,1.0);val older=row(1,"08:00","09:00",1.0,1.0)
  val selected=setOf(combinedTripId(newer));val options=manualTripOptions(listOf(newer,older,newer))
  assertEquals(listOf("2","1"),options.map(::combinedTripId));assertEquals(1,options.count{combinedTripId(it) in selected})
 }
 @Test fun rangeSupportsNestedValuesAndDoesNotLoseKnownValuesToNull(){
  val old=JSONObject().put("id",1).put("startRemainingRange",445)
  val detail=JSONObject().put("startRemainingRange",JSONObject.NULL).put("track",JSONObject().put("endRemainingRange",JSONObject().put("value",437000).put("unit","m")))
  val merged=mergeCombinedTripRecord(old,detail)
  assertEquals(445.0,tripRangeValue(merged)!!,0.001);assertEquals(437.0,tripRangeValue(merged,true)!!,0.001)
 }
 @Test fun combinedRangeUsesFirstStartAndLastFinish(){
  val a=row(1,"08:00","09:00",1.0,1.0).put("trip",JSONObject().put("startRemainingRange",445).put("endRemainingRange",440))
  val b=row(2,"09:20","10:20",1.0,1.0).put("endRemainingRange",0)
  val summary=combinedTripSummary(listOf(a,b));assertEquals(445.0,summary.getDouble("startRemainingRange"),0.001);assertEquals(0.0,summary.getDouble("endRemainingRange"),0.001)
 }
}
