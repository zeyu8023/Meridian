package app.meridian.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable internal fun ReportImagePreview(bitmap:Bitmap,onClose:()->Unit){
 var scale by remember{mutableStateOf(1f)}
 Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
  val view=LocalView.current
  val dark=LocalPalette.current.dark
  SideEffect{view.dialogWindow()?.let{prepareFullscreenWindow(it,view,dark)}}
  Surface(Modifier.fillMaxSize(),color=glassWhite){
   Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
     Text("报告预览",style=UiType.label,color=ink)
     CinemaTextButton(onClose){Text("完成")}
    }
    CompactSegments(listOf(1f to "适合屏幕",1.5f to "放大 1.5×",2f to "放大 2×"),scale,{scale=it})
    Text("上下滑动阅读，放大后可左右移动",style=UiType.metadata,color=muted)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
     val width=maxWidth*scale
     Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())){
      Image(bitmap.asImageBitmap(),"完整报告",Modifier.width(width).height(width*(bitmap.height.toFloat()/bitmap.width)))
     }
    }
   }
  }
 }
}
