package app.meridian.mobile

import org.json.JSONObject
import org.json.JSONArray
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

internal fun ledgerInitialForm(entry:JSONObject,defaultRate:String)=JSONObject()
 .put("date",entry.optString("date",LocalDate.now().toString()))
 .put("amount",if(entry.has("cents"))BigDecimal(entry.optLong("cents")).movePointLeft(2).toPlainString()else "")
 .put("category",if(entry.has("id"))costCategory(entry)else "")
 .put("note",if(entry.safeText("source")=="charge")""else entry.safeText("note"))
 .put("rate",entry.safeText("unitPrice").ifBlank{defaultRate})
 .put("energy",entry.number("energyKwh")?.let{BigDecimal.valueOf(it).stripTrailingZeros().toPlainString()}.orEmpty())
 .put("byEnergy",entry.safeText("source")=="charge"||entry.safeText("chargeBasis")=="energy")
 .put("linkedCharge",entry.safeText("chargeId"))
 .put("details",entry.optJSONObject("details")?:JSONObject())
 .put("tags",entry.optJSONArray("tags")?:JSONArray())
 .put("tollQuote",entry.optJSONObject("tollEstimate"))
internal fun ledgerDraftEnvelope(entry:JSONObject,form:JSONObject)=JSONObject().put("entry",JSONObject(entry.toString()).apply{remove("_draftForm")}).put("form",form).put("updatedAt",System.currentTimeMillis())
internal fun restoreLedgerDraft(value:JSONObject):JSONObject?=value.optJSONObject("form")?.let{form->JSONObject(value.optJSONObject("entry")?.toString()?:"{}").put("_draftForm",JSONObject(form.toString()))}
internal class LedgerDraftSession(private val key:String){
 private val active=AtomicBoolean(true)
 fun save(value:JSONObject)=synchronized(this){if(active.get())DeviceData.write(key,value)}
 fun finish(value:JSONObject?)=synchronized(this){if(active.getAndSet(false))DeviceData.write(key,value?:JSONObject())}
}

internal fun ledgerDraftFingerprint(value:JSONObject):String {
 fun canonical(v:Any?):String=when(v){is JSONObject->v.keys().asSequence().toList().sorted().joinToString(prefix="{",postfix="}"){it+":"+canonical(v.opt(it))};is JSONArray->(0 until v.length()).map{canonical(v.opt(it))}.sorted().joinToString(prefix="[",postfix="]");else->v.toString()}
 return canonical(value)
}
