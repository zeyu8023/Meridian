package app.meridian.mobile

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

internal data class ReportExpenseSummary(val recordedCents:Long,val estimatedCents:Long,val count:Int){
 val totalCents get()=recordedCents+estimatedCents
 val note get()=if(count==0)"本周期暂无账本记录，费用未知"else "实记 ¥ ${numberText(recordedCents/100.0,2)} · 估算 ¥ ${numberText(estimatedCents/100.0,2)}"
}
internal fun reportExpenses(rows:List<JSONObject>):ReportExpenseSummary {
 val estimated=rows.filter{it.safeText("source")=="charge"}.sumOf{it.optLong("cents").coerceAtLeast(0)}
 return ReportExpenseSummary(rows.filter{it.safeText("source")!="charge"}.sumOf{it.optLong("cents").coerceAtLeast(0)},estimated,rows.size)
}
internal fun reportDistanceTolerance(count:Int)=maxOf(.02,count.coerceAtLeast(1)*.011)
internal fun completeReportSum(values:List<Double?>):Double? = values.takeIf{it.isNotEmpty()&&it.all{v->v!=null&&v.isFinite()&&v>=0}}?.sumOf{it!!}
internal fun reportExportCharts(kind:String,window:ReportWindow,days:Map<LocalDate,ReportDrivingDay>,amount:(ReportWindow)->Double?,months:Map<YearMonth,JSONObject> = emptyMap()):List<ReportChart>{
 val periods=if(kind=="year")reportMonths(window).map{ReportWindow(maxOf(it.atDay(1),window.start),minOf(it.atEndOfMonth(),window.end))}
 else (0 until window.days).map{window.start.plusDays(it.toLong()).let{d->ReportWindow(d,d)}}
 fun points(value:(ReportWindow)->Double?)=periods.mapNotNull{range->value(range)?.let{ChartSample(if(kind=="year")"${range.start.monthValue}月"else range.start.toString(),it)}}
 fun sum(range:ReportWindow,assisted:Boolean)=reportMonthDistance(range,months[YearMonth.from(range.start)],assisted)?:completeReportSum((0 until range.days).map{offset->days[range.start.plusDays(offset.toLong())]?.let{if(assisted)it.assisted?:0.0.takeIf{_->it.total==0.0}else it.total}})
 return listOf(
  ReportChart(if(kind=="year")"每月里程"else"每日里程","km",points{sum(it,false)},"bar"),
  ReportChart(if(kind=="year")"每月智驾里程"else"每日智驾里程","km",points{sum(it,true)},"bar"),
  ReportChart(if(kind=="year")"每月费用"else"每日费用","元",points(amount),"bar")
 ).filter{it.samples.isNotEmpty()}
}

// A full calendar month may use its explicit monthly total even when zero-trip days
// are omitted. Partial-month comparisons must continue to use matching daily data.
internal fun reportMonthDistance(range:ReportWindow,payload:JSONObject?,assisted:Boolean):Double?{
 val month=YearMonth.from(range.start)
 if(range.start!=month.atDay(1)||range.end!=month.atEndOfMonth()||payload==null)return null
 if(!assisted)return payload.number("monthMileage")?.takeIf{it.isFinite()&&it>=0}
 return completeReportSum(listOf("hnoaMileage","cnoaMileage","basicPilotMileage").map{payload.number(it)})
}
internal fun replaceLedgerPayment(existing:List<JSONObject>,next:JSONObject):List<JSONObject>{
 val linked=next.safeText("chargeId")
 require(linked.isBlank()||existing.none{it.safeText("id")!=next.safeText("id")&&it.safeText("source")!="charge"&&it.safeText("chargeId")==linked}){"该充电记录已有实记账单，请编辑原账单"}
 return existing.filterNot{it.safeText("id")==next.safeText("id")||(linked.isNotBlank()&&it.safeText("source")=="charge"&&it.safeText("chargeId")==linked)}+next
}

internal fun reportPeriodDrivingMix(days:Map<LocalDate,ReportDrivingDay>,window:ReportWindow,periodTotal:Double?,months:Map<YearMonth,JSONObject>):ReportDrivingMix {
 var usedMonthly=false
 val segments=reportMonths(window).map{month->
  val range=ReportWindow(maxOf(month.atDay(1),window.start),minOf(month.atEndOfMonth(),window.end))
  val total=reportMonthDistance(range,months[month],false)
  val assisted=reportMonthDistance(range,months[month],true)
  val daily=reportDrivingMix(days,range,total)
  if(total!=null&&assisted!=null&&assisted<=total+reportDistanceTolerance(range.days)){
   usedMonthly=true
   ReportDrivingMix(total,assisted,daily.human?.takeIf{it+assisted<=total+reportDistanceTolerance(range.days)},true)
  }
  else daily
 }
 if(!usedMonthly)return reportDrivingMix(days,window,periodTotal)
 val observed=completeReportSum(segments.map{it.total})
 val total=periodTotal?:observed
 val assisted=segments.mapNotNull{it.assisted}.takeIf{it.isNotEmpty()}?.sum()
 val human=segments.mapNotNull{it.human}.takeIf{it.isNotEmpty()}?.sum()
 if(total!=null&&((assisted?:0.0)+(human?:0.0)>total+reportDistanceTolerance(window.days)))return ReportDrivingMix(total,null,null,false)
 val complete=segments.all{it.complete}&&observed!=null&&total!=null&&kotlin.math.abs(total-observed)<=reportDistanceTolerance(window.days)
 return ReportDrivingMix(total,assisted,human,complete)
}
