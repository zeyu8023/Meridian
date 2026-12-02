package app.meridian.mobile

internal fun reportKeyMetrics(metrics:List<HomeMetricValue>):List<HomeMetricValue>{
 val fields=listOf(
  Triple("总公里数",listOf("里程","统计期里程","本期里程","周期里程"),"km"),
  Triple("总耗电量",listOf("行驶耗电","总耗电","总耗电量"),"kWh"),
  Triple("平均耗电量",listOf("平均能耗","平均电耗"),"kWh/100km"),
  Triple("总花费",listOf("已记支出"),"元"),
  Triple("每公里平均费用",listOf("每公里已记费用"),"元/km"),
  Triple("智驾公里数",listOf("智驾里程"),"km")
 )
 return fields.map{(label,aliases,unit)->
  val source=metrics.firstOrNull{it.label in aliases}
  HomeMetricValue(label,source?.value?:"—",source?.unit?.ifBlank{unit}?:unit,"")
 }
}
