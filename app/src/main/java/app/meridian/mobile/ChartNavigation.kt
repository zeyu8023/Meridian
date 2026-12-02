package app.meridian.mobile
import androidx.compose.runtime.staticCompositionLocalOf
import java.time.LocalDate
internal val LocalChartDateAction=staticCompositionLocalOf<((LocalDate)->Unit)?>{null}
internal fun chartDate(label:String):LocalDate?=runCatching{if(label.matches(Regex("\\d{8}")))LocalDate.parse(label,java.time.format.DateTimeFormatter.BASIC_ISO_DATE)else LocalDate.parse(label.take(10))}.getOrNull()
