package app.meridian.mobile

import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

internal data class ServerChargeCost(val cents:Long,val type:String,val points:Boolean,val unitPrice:String){val estimated get()=type=="AUTO_HOME"}
internal fun serverChargeCost(record:JSONObject):ServerChargeCost?{
 val value=record.optJSONObject("cost")?:record
 val raw=value.opt("costAmount")?.takeUnless{it==JSONObject.NULL}?:return null
 val amount=raw.toString().toBigDecimalOrNull()?.takeIf{it>=BigDecimal.ZERO&&it<=BigDecimal("10000000")}?:return null
 val cents=runCatching{amount.setScale(2,RoundingMode.HALF_UP).movePointRight(2).longValueExact()}.getOrNull()?:return null
 return ServerChargeCost(cents,value.safeText("costType"),value.optInt("pointsDeducted")==1,value.safeText("manualUnitPrice"))
}
internal fun chargeCostBody(recordId:Any,byPrice:Boolean,value:String,points:Boolean):JSONObject{
 val decimal=value.trim().toBigDecimalOrNull()?:error("请输入有效金额或电价")
 require(decimal>=BigDecimal.ZERO&&decimal<=BigDecimal("10000000")&&decimal.stripTrailingZeros().scale()<=2){"金额或电价需非负，最多两位小数"}
 return JSONObject().put("recordId",recordId).put(if(byPrice)"manualUnitPrice"else"costAmount",decimal).put("pointsDeducted",if(points)1 else 0)
}
internal fun isEstimatedLedgerCost(row:JSONObject)=row.safeText("source")=="charge"||(row.safeText("source")=="backend-charge"&&row.safeText("costType")=="AUTO_HOME")
internal fun isImportedChargeCost(row:JSONObject)=row.safeText("source") in listOf("charge","backend-charge")
