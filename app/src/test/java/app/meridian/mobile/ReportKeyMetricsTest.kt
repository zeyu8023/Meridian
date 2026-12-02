package app.meridian.mobile

import org.junit.Assert.*
import org.junit.Test

class ReportKeyMetricsTest {
 @Test fun headerUsesPeriodValuesAndKeepsMissingAndZeroDistinct() {
  val result=reportKeyMetrics(listOf(
   HomeMetricValue("累计总里程","13000","km"),
   HomeMetricValue("里程","125.6","km"),
   HomeMetricValue("已记支出","0.00","元"),
   HomeMetricValue("智驾里程","60.2","km")
  ))
  assertEquals(listOf("总公里数","总耗电量","平均耗电量","总花费","每公里平均费用","智驾公里数"),result.map{it.label})
  assertEquals("125.6",result[0].value)
  assertEquals("—",result[1].value)
  assertEquals("0.00",result[3].value)
  assertEquals("60.2",result[5].value)
  assertEquals("元/km",result[4].unit)
 }
}
