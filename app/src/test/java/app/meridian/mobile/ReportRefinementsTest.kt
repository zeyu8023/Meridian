package app.meridian.mobile

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.math.BigDecimal

class ReportRefinementsTest {
 private fun entry(id:String,source:String,cents:Long,chargeId:String="")=JSONObject().put("id",id).put("source",source).put("cents",cents).put("chargeId",chargeId).put("date","2026-11-01")
 @Test fun reportTotalMatchesLedgerButKeepsEstimatedMoneyVisible(){
  val s=reportExpenses(listOf(entry("a","manual",1200),entry("auto-charge:b","charge",3456,"b")))
  assertEquals(4656L,s.totalCents);assertEquals(1200L,s.recordedCents);assertEquals(3456L,s.estimatedCents)
 }
 @Test fun paymentReplacesOnlyItsLinkedEstimate(){
  val paid=entry("payment","manual",1234,"a")
  val rows=replaceLedgerPayment(listOf(entry("auto-charge:a","charge",999,"a"),entry("auto-charge:b","charge",500,"b")),paid)
  assertEquals(listOf("auto-charge:b","payment"),rows.map{it.safeText("id")})
  assertEquals(1734L,reportExpenses(rows).totalCents)
 }
 @Test(expected=IllegalArgumentException::class) fun twoPaymentsCannotLinkToSameCharge(){replaceLedgerPayment(listOf(entry("one","manual",100,"a")),entry("two","manual",100,"a"))}
 @Test fun linkedPaymentIsNotImportedAgain(){
  val paid=entry("payment","manual",1234,"a")
  val record=JSONObject().put("id","a").put("startTime","2026-11-01 08:00:00").put("endTime","2026-11-01 09:00:00").put("chargeEnergy",20)
  assertEquals(listOf(paid),mergeChargeCosts(listOf(paid),listOf(record),YearMonth.of(2026,11),BigDecimal("0.8"),emptySet()))
 }
 @Test fun missingDaysAreNotZeroButExplicitMonthlyTotalsRemainUsable(){
  assertNull(completeReportSum(listOf(1.0,null,0.0)))
  assertEquals(1.0,completeReportSum(listOf(1.0,0.0))!!,.0001)
  val full=ReportWindow(LocalDate.of(2026,11,1),LocalDate.of(2026,11,30))
  val payload=JSONObject().put("monthMileage",123.4)
  assertEquals(123.4,reportMonthDistance(full,payload,false)!!,.0001)
  assertNull(reportMonthDistance(full.copy(end=LocalDate.of(2026,11,15)),payload,false))
  assertNull(reportMonthDistance(full,payload,true))
 }
 @Test fun annualExportUsesMonthTotalsAndRealExpenses(){
  val month=YearMonth.of(2026,11);val range=ReportWindow(month.atDay(1),month.atEndOfMonth())
  val charts=reportExportCharts("year",range,emptyMap(),{42.0},mapOf(month to JSONObject().put("monthMileage",321)))
  assertEquals(321.0,charts.first{it.unit=="km"}.samples.single().value,.0001)
  assertEquals(42.0,charts.first{it.unit=="元"}.samples.single().value,.0001)
  assertFalse(charts.any{it.title.contains("智驾")})
 }
 @Test fun dailyRoundingDoesNotHideOtherwiseCompleteAssistedMileage(){
  val date=LocalDate.of(2026,11,1);val range=ReportWindow(date,date.plusDays(29))
  val days=(0..29).associate{date.plusDays(it.toLong()) to ReportDrivingDay(1.0,.5,.5)}
  assertTrue(reportDrivingMix(days,range,30.1).complete)
  assertFalse(reportDrivingMix(days,range,40.0).complete)
 }
 @Test fun nativeTyresWinUnlessUserExplicitlyUpdates(){
  val native=listOf("左前" to 2.9,"右前" to null)
  val cache=listOf("左前" to 2.6,"右前" to 2.8)
  assertEquals(listOf("左前" to 2.9,"右前" to 2.8),selectTyreReadings(native,cache,false))
  assertEquals(2.6,selectTyreReadings(native,cache,true)[0].second!!,.0001)
  assertTrue(tyreReadingStale(1,400_000));assertTrue(tyreReadingStale(500_000,400_000));assertFalse(tyreReadingStale(399_000,400_000))
 }
 @Test fun monthlyAssistanceDoesNotDoubleCountDailyRows(){
  val m=YearMonth.of(2026,11);val range=ReportWindow(m.atDay(1),m.atEndOfMonth())
  val payload=JSONObject().put("monthMileage",100).put("hnoaMileage",40).put("cnoaMileage",10).put("basicPilotMileage",5)
  val daily=mapOf(m.atDay(1) to ReportDrivingDay(10.0,5.0,null))
  val mix=reportPeriodDrivingMix(daily,range,100.0,mapOf(m to payload))
  assertTrue(mix.complete);assertEquals(55.0,mix.assisted!!,.0001);assertEquals(55.0,mix.percent!!,.0001)
  val partial=reportPeriodDrivingMix(daily,range.copy(end=m.atDay(10)),100.0,mapOf(m to payload))
  assertFalse(partial.complete);assertEquals(5.0,partial.assisted!!,.0001)
 }
}
