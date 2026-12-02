package app.meridian.mobile
import org.json.JSONObject
import java.time.LocalDate

internal data class EnergyRelatedQuery(val title:String,val start:String="",val end:String="",val city:String="",val summary:String="")
internal fun energyRouteQuery(row:JSONObject):EnergyRelatedQuery?{
 val pair=recentTripAddresses(row)
 val fallback=row.safeText("title",row.safeText("label",row.safeText("routeName"))).split(Regex("\\s*(?:→|->|➜|➡)\\s*"),limit=2)
 val start=pair.first.takeUnless{it.contains("暂无数据")}?.takeIf{it.isNotBlank()}
 val end=pair.second.takeUnless{it.contains("暂无数据")}?.takeIf{it.isNotBlank()}
 val from=if(start!=null&&end!=null)start else fallback.getOrNull(0)?.takeIf{fallback.size==2&&it.isNotBlank()}
 val to=if(start!=null&&end!=null)end else fallback.getOrNull(1)?.takeIf{it.isNotBlank()}
 if(from==null||to==null)return null
 return EnergyRelatedQuery("路线能效详情",from,to,summary=listOf(row.safeText("value"),row.safeText("meta")).filter{it.isNotBlank()}.joinToString(" · "))
}
internal fun matchesEnergyRoute(trip:JSONObject,query:EnergyRelatedQuery?):Boolean{
 if(query==null||query.start.isBlank())return true // City is filtered by the server, not guessed from addresses.
 val pair=recentTripAddresses(trip)
 fun normalized(value:String)=value.replace(Regex("\\s+"),"")
 return normalized(pair.first)==normalized(query.start)&&normalized(pair.second)==normalized(query.end)
}
internal fun energyQueryRequest(base:JSONObject,query:EnergyRelatedQuery?)=JSONObject(base.toString()).apply{
 if(query?.city?.isNotBlank()==true)put("cityName",query.city)
 if(query?.start?.isNotBlank()==true)put("keyword",query.start)
}

internal fun energyRankingRange(window:String,today:LocalDate=LocalDate.now()):Pair<LocalDate,LocalDate>? =
 if(window=="all")null else today.minusDays(29) to today
