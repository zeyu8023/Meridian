package app.meridian.mobile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

/** A full-screen scroll page must have a bounded scene, never sit inside another scroll column. */
@Composable internal fun FootprintOverlay(api:Api,carId:Any,days:Int,range:Pair<LocalDate,LocalDate>?,onClose:()->Unit){
 val (progress,close)=rememberPageMotion(onClose)
 WindowSafeDialog(close,DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
  CompositionLocalProvider(LocalPageMotionHandled provides true,LocalControlBackdrop provides null){
   PredictiveSceneFrame(onBack=onClose){
    Box(Modifier.fillMaxSize().scenePresence(progress).background(Brush.verticalGradient(LocalPalette.current.background))){
     FootprintPage(api,carId,initialDays=days,initialRange=range,onBack=close)
    }
   }
  }
 }
}
