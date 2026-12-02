package app.meridian.mobile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChargeDetailDataTest {
 @Test fun unwrapsRecordAndRetainsSamplesWithoutMutatingResponse(){
  val payload=JSONObject("""{"record":{"id":7,"chargeEnergy":42.6,"startBattery":20,"endBattery":80,"durationMinutes":35},"samples":[{"sampleTime":"2026-11-11T12:00","currentPowerKw":120}]}""")
  val result=chargeDetailData(payload)
  assertEquals(42.6,result.getDouble("chargeEnergy"),0.0)
  assertEquals(7,chargeRecordId(result))
  assertEquals(1,result.getJSONArray("samples").length())
  assertTrue(payload.has("record"))
  assertFalse(payload.has("chargeEnergy"))
 }
 @Test fun acceptsFlatListRecordsAndRejectsJsonNullIdentifiers(){
  val row=JSONObject("""{"recordId":null,"id":8,"chargeEnergy":0}""")
  assertEquals(8,chargeRecordId(chargeDetailData(row)))
  assertEquals(0.0,chargeDetailData(row).getDouble("chargeEnergy"),0.0)
 }
}
