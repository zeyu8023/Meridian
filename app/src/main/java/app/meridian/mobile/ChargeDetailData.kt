package app.meridian.mobile

import org.json.JSONObject

/** Detail API returns {record, samples}; legacy callers may pass a flat record. */
internal fun chargeDetailData(payload: JSONObject): JSONObject {
 val record=payload.optJSONObject("record")?:return JSONObject(payload.toString())
 return JSONObject(record.toString()).apply {
  payload.optJSONArray("samples")?.let{put("samples",it)}
 }
}
internal fun chargeRecordId(data:JSONObject):Any? =
 listOf("recordId","id").firstNotNullOfOrNull{key->data.opt(key)?.takeUnless{it==JSONObject.NULL||it.toString().isBlank()||it.toString()=="null"}}
