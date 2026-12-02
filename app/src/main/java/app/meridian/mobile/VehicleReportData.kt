package app.meridian.mobile

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal data class ReportWindow(val start: LocalDate, val end: LocalDate) {
 val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
 val label: String get() = if(start == end) start.toString() else "$start 至 $end"
 operator fun contains(date: LocalDate): Boolean = date in start..end
}

internal data class ReportComparison(val current: ReportWindow, val previous: ReportWindow)

internal fun vehicleReportWindow(kind: String, anchor: LocalDate, today: LocalDate): ReportWindow =
 ledgerPeriod(kind, anchor, today).let { ReportWindow(it.start, it.end) }

internal fun vehicleReportComparison(kind: String, window: ReportWindow, today: LocalDate, alternate: Boolean): ReportComparison? {
 val previousStart = when {
  kind == "day" && alternate -> window.start.minusWeeks(1)
  kind == "month" && alternate -> window.start.minusYears(1)
  else -> shiftLedgerDate(kind, window.start, -1)
 }
 val previousFull = vehicleReportWindow(kind, previousStart, today)
 if(window.end < today) return ReportComparison(window, previousFull)
 // The service reports whole days. Exclude the unfinished day from both periods.
 val closedDays = minOf(window.days - 1, previousFull.days)
 if(closedDays <= 0) return null
 return ReportComparison(
  ReportWindow(window.start, window.start.plusDays(closedDays - 1L)),
  ReportWindow(previousFull.start, previousFull.start.plusDays(closedDays - 1L))
 )
}

internal fun reportMonths(window: ReportWindow): List<YearMonth> =
 generateSequence(YearMonth.from(window.start)) { it.plusMonths(1) }
  .takeWhile { it <= YearMonth.from(window.end) }.toList()

internal fun monthlyReportRequest(carId: Any, month: YearMonth): JSONObject =
 JSONObject().put("carId", carId).put("month", month.format(DateTimeFormatter.ofPattern("yyyyMM")))

internal data class ReportDrivingDay(val total: Double?, val assisted: Double?, val human: Double?)

internal fun reportDrivingDays(payload: JSONObject, month: YearMonth): Map<LocalDate, ReportDrivingDay> {
 val byDate = mutableMapOf<LocalDate, ReportDrivingDay>()
 flexibleArray(payload.opt("dayMileages")).objects().forEach { row ->
  val date = chartDate(row.safeText("date")) ?: return@forEach
  if(YearMonth.from(date) == month) byDate[date] = ReportDrivingDay(row.number("mileage")?.takeIf { it >= 0 }, null, null)
 }
 flexibleArray(payload.opt("adDailyData")).objects().forEach { row ->
  val date = chartDate(row.safeText("statDate")) ?: return@forEach
  if(YearMonth.from(date) != month) return@forEach
  val total = row.number("totalMileage")?.takeIf { it >= 0 } ?: byDate[date]?.total
  val assisted = row.number("adMileage")?.takeIf { it >= 0 && (total == null || it <= total) }
  val human = row.number("humanMileage")?.takeIf { it >= 0 && (total == null || it + (assisted ?: 0.0) <= total) }
  byDate[date] = ReportDrivingDay(total, assisted, human)
 }
 return byDate
}

internal data class ReportDrivingMix(val total: Double?, val assisted: Double?, val human: Double?, val complete: Boolean) {
 val unclassified: Double? get() = total?.let { (it - (assisted ?: 0.0) - (human ?: 0.0)).coerceAtLeast(0.0) }
 val percent: Double? get() = if(complete && total != null && total > 0 && assisted != null) assisted / total * 100 else null
}

internal fun reportDrivingMix(days: Map<LocalDate, ReportDrivingDay>, window: ReportWindow, periodTotal: Double?): ReportDrivingMix {
 val rows = days.filterKeys { it in window }.values
 val totals = rows.mapNotNull { it.total }
 val assisted = rows.mapNotNull { it.assisted }.takeIf { it.isNotEmpty() }?.sum()
 val human = rows.mapNotNull { it.human }.takeIf { it.isNotEmpty() }?.sum()
 val observedTotal = totals.sum()
 val fullCalendar = rows.size == window.days && totals.size == rows.size
 val total = periodTotal ?: observedTotal.takeIf { fullCalendar }
 val coversDistance = total != null && kotlin.math.abs(observedTotal - total) <= reportDistanceTolerance(rows.size)
 val classified = rows.all { it.total == 0.0 || (it.total != null && it.assisted != null) }
 if(total != null && (assisted ?: 0.0) + (human ?: 0.0) > total + reportDistanceTolerance(rows.size)) return ReportDrivingMix(total,null,null,false)
 return ReportDrivingMix(total, assisted, human, coversDistance && classified)
}

internal fun reportPeriodMetrics(root: JSONObject?): Map<String, StatisticsTableRow> {
 if(root == null) return emptyMap()
 val rows = statisticsMetricGroups(root).filter { it.scope == "period" }
  .flatMap { metricTableRows(it.items, "period") }
 fun find(vararg labels: String) = rows.firstOrNull { it.label in labels && it.value !in listOf("—", "-", "", "暂无数据") }
 return buildMap {
  find("统计期里程","本期里程","周期里程")?.let { put("里程",it) }
  find("统计期行程","行程次数","统计期行程次数")?.let { put("行程",it) }
  find("统计期时长","驾驶时长","统计期驾驶时长")?.let { put("驾驶时长",it) }
  find("平均能耗","平均电耗")?.let { put("平均能耗",it) }
  find("总耗电","总耗电量","累计耗电")?.let { put("行驶耗电",it) }
  find("活跃天数","用车天数")?.let { put("用车天数",it) }
 }
}
