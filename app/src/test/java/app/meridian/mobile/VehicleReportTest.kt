package app.meridian.mobile

import java.time.LocalDate
import java.time.YearMonth
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VehicleReportTest {
 @Test fun crossMonthWeekLoadsBothMonthsAndComparesOnlyClosedDays() {
  val today = LocalDate.parse("2026-05-01")
  val report = vehicleReportWindow("week", today, today)
  assertEquals(listOf(YearMonth.of(2026,4), YearMonth.of(2026,5)), reportMonths(report))
  val comparison = vehicleReportComparison("week", report, today, false)!!
  assertEquals("2026-04-30", comparison.current.end.toString())
  assertEquals("2026-04-23", comparison.previous.end.toString())
  assertNull(vehicleReportComparison("day", ReportWindow(today,today),today,false))
 }

 @Test fun absentAssistedDataRemainsUnclassifiedAndDoesNotReduceTheReportedShare() {
  val a = LocalDate.parse("2026-04-01")
  val b = a.plusDays(1)
  val month = JSONObject("""{"dayMileages":[{"date":"20260401","mileage":20},{"date":"20260402","mileage":80}],"adDailyData":[{"statDate":"2026-04-01","adMileage":10,"humanMileage":10}]}""")
  val days = reportDrivingDays(month,YearMonth.from(a))
  val mix = reportDrivingMix(days,ReportWindow(a,b),100.0)
  assertEquals(10.0,mix.assisted!!,0.0)
  assertEquals(80.0,mix.unclassified!!,0.0)
  assertNull(mix.percent)
 }

 @Test fun completeAssistedShareIsWeightedByMileage() {
  val a = LocalDate.parse("2026-04-01")
  val b = a.plusDays(1)
  val days = mapOf(a to ReportDrivingDay(20.0,20.0,0.0),b to ReportDrivingDay(80.0,0.0,80.0))
  assertEquals(20.0,reportDrivingMix(days,ReportWindow(a,b),100.0).percent!!,0.0)
 }
}
