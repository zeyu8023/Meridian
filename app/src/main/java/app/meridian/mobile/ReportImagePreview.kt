package app.meridian.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.*

@Composable internal fun ReportImagePreview(bitmap:Bitmap,onClose:()->Unit){
 var scale by remember{mutableStateOf(1f)}
 val haze=remember{HazeState()}
 WindowSafeDialog(onClose,DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
  PredictiveSceneFrame(onBack=onClose){
   Box(Modifier.fillMaxSize().background(Brush.verticalGradient(LocalPalette.current.background))){
    Box(Modifier.matchParentSize().hazeSource(haze,zIndex=0f).background(Brush.verticalGradient(LocalPalette.current.background)))
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp)){
     CompositionLocalProvider(LocalControlBackdrop provides haze){
      Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=18.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
       Text("报告预览",style=UiType.label,color=ink)
       ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Close,"关闭报告预览"){onClose()}))
      }
      CompactSegments(listOf(1f to "适合屏幕",1.5f to "放大 1.5×",2f to "放大 2×"),scale,{scale=it},Modifier.padding(horizontal=16.dp))
     }
     Text("上下滑动阅读，放大后可左右移动",Modifier.padding(horizontal=18.dp),style=UiType.metadata,color=muted)
     BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().hazeSource(haze,zIndex=1f)){
      val width=maxWidth*scale
      Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())){
       Image(bitmap.asImageBitmap(),"完整报告",Modifier.width(width).height(width*(bitmap.height.toFloat()/bitmap.width)))
      }
     }
    }
   }
  }
 }
}
