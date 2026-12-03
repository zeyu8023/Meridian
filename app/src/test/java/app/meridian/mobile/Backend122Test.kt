package app.meridian.mobile
import org.junit.Test
import org.junit.Assert.*
import org.json.*
import java.time.YearMonth
class Backend122Test{
 @Test fun backendCostReplacesEstimateWithoutOverwritingManual(){
 val r=JSONObject().put("id",1).put("startTime","2026-11-01 08:00:00").put("endTime","2026-11-01 09:00:00").put("costAmount",12.34)
 val result=mergeChargeCosts(emptyList(),listOf(r),YearMonth.of(2026,11),null,emptySet())
 assertEquals(1234L,result.single().optLong("cents"))
 val manual=JSONObject(result.single().toString()).put("source","manual").put("cents",2000)
 assertEquals(2000L,mergeChargeCosts(listOf(manual),listOf(r),YearMonth.of(2026,11),null,emptySet()).single().optLong("cents"))
 }
 @Test fun costsAreNotInventedAndZeroIsValid(){assertNull(serverChargeCost(JSONObject()));assertEquals(0L,serverChargeCost(JSONObject().put("costAmount",0))!!.cents)}
 @Test fun draftPreservesFields(){val e=JSONObject().put("date","2026-11-01");val f=ledgerInitialForm(e,"0.6").put("amount","123.45");assertEquals("123.45",restoreLedgerDraft(ledgerDraftEnvelope(e,f))!!.getJSONObject("_draftForm").getString("amount"))}
 @Test fun zoomPreservesDocumentAnchor(){val a=reportZoomAnchor(1080,2,100,0,1080f,1f,2f,540f,200f);val p=reportZoomPosition(a,1080,20000,1080f);assertEquals(a.sourceY,(p.first*768*2+p.second+200)/2f,1f)}
}
