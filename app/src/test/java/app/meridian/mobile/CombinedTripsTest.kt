package app.meridian.mobile
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
class CombinedTripsTest{
 private fun row(id:Int,start:String,end:String,km:Double,energy:Double)=JSONObject().put("id",id).put("tripStartTime","2026-12-08 $start:00").put("tripEndTime","2026-12-08 $end:00").put("mileageKm",km).put("durationMinutes",60).put("totalPowerConsumption",energy)
 @Test fun weightedEnergyAndStops(){val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);val s=combinedTripSummary(listOf(b,a));assertEquals(150.0,s.getDouble("mileageKm"),0.001);assertEquals(20.0,s.getDouble("stopMinutes"),0.001);assertEquals(140.0,s.getDouble("elapsedMinutes"),0.001);assertEquals(13.3333,s.getDouble("tripEnergyConsumption"),0.001)}
 @Test fun missingEnergyNotZero(){val a=row(1,"08:00","09:00",100.0,10.0);val b=row(2,"09:20","10:20",50.0,10.0);b.remove("totalPowerConsumption");assertFalse(combinedTripSummary(listOf(a,b)).has("tripEnergyConsumption"))}
 @Test(expected=IllegalArgumentException::class) fun overlappingRejected(){combinedTripSummary(listOf(row(1,"08:00","09:00",1.0,1.0),row(2,"08:30","10:00",1.0,1.0)))}
 @Test fun recommendationNeedsCoordinatesAndShortStop(){val a=row(1,"08:00","09:00",1.0,1.0);val b=row(2,"09:20","10:20",1.0,1.0);assertFalse(recommendCombinedTrips(a,b));a.put("tripEndLatitude",30.0).put("tripEndLongitude",120.0);b.put("tripStartLatitude",30.001).put("tripStartLongitude",120.0);assertTrue(recommendCombinedTrips(a,b));b.put("tripStartLatitude",31.0);assertFalse(recommendCombinedTrips(a,b))}
}
