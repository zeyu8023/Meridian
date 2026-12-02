package app.meridian.mobile

import org.json.JSONObject

private val achievementMention = Regex(
    """((?:续航达成率|续航达成比例)(?:\s*(?:约为|大约为|约|为|达到了|达到|是|[:：]))*\s*(?:\*\*)?)(\d+(?:\.\d+)?)\s*[%％]"""
)

internal fun tripAchievementRate(trip: JSONObject): Double? =
    trip.number("consumptionAchievementRate")?.takeIf { it >= 0 }

internal fun alignTripInsightText(text: String, trip: JSONObject): String {
    val rate = tripAchievementRate(trip) ?: return text
    return achievementMention.replace(text) { match ->
        match.groupValues[1] + numberText(rate) + "%"
    }
}

/** Only structured trip metrics may enter a protected poster. */
internal fun protectedTripInsight(trip: JSONObject): String = buildList {
    tripDistance(trip)?.takeIf { it >= 0 }?.let { add("本次行驶 ${numberText(it)} km") }
    tripDuration(trip)?.takeIf { it >= 0 }?.let { add("历时 ${tripDurationText(trip)}") }
    trip.number("tripEnergyConsumption")?.takeIf { it >= 0 }?.let {
        add("每百公里耗电 ${numberText(it)} kWh")
    }
    tripAchievementRate(trip)?.let { add("续航达成率 ${numberText(it)}%") }
}.joinToString("，").let { if (it.isEmpty()) it else "$it。" }
