package app.meridian.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlin.math.*

@Composable internal fun ReportImagePreview(bitmap:Bitmap,sections:List<ReportPreviewSection> = emptyList(),onClose:()->Unit){
 var scale by remember(bitmap){mutableFloatStateOf(1f)}
 var chapters by remember{mutableStateOf(false)}
 var jump by remember{mutableStateOf<ReportZoomAnchor?>(null)}
 val list=rememberLazyListState();val horizontal=rememberScrollState();val scope=rememberCoroutineScope()
 val haze=remember{HazeState()}
 WindowSafeDialog(onClose,DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
  PredictiveSceneFrame(onBack=onClose){
   Box(Modifier.fillMaxSize().background(Brush.verticalGradient(LocalPalette.current.background))){
    Box(Modifier.matchParentSize().hazeSource(haze,zIndex=0f).background(Brush.verticalGradient(LocalPalette.current.background)))
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
     CompositionLocalProvider(LocalControlBackdrop provides haze){
      Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=18.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
       Text("报告预览",Modifier.weight(1f),style=UiType.label,color=ink)
       ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.FormatListBulleted,"报告目录",sections.isNotEmpty()){chapters=true},ToolbarAction(Icons.Outlined.Close,"关闭预览"){onClose()}))
      }
     }
     BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().hazeSource(haze,zIndex=1f)){
      val viewportWidth=maxWidth
      val viewport=with(LocalDensity.current){viewportWidth.toPx()}
      val latestScale by rememberUpdatedState(scale)
      fun anchor(focus:Offset,newScale:Float)=reportZoomAnchor(bitmap.width,list.firstVisibleItemIndex,list.firstVisibleItemScrollOffset,horizontal.value,viewport,scale,newScale,focus.x,focus.y)
      val onZoom by rememberUpdatedState<(Float,Offset,ReportZoomAnchor?)->Unit>({value,focus,fixed->
       val next=value.coerceIn(1f,3f)
       jump=if(fixed==null)anchor(focus,next)else fixed.copy(focusX=focus.x,focusY=focus.y,scale=next)
       scale=next
      })
      LaunchedEffect(jump){jump?.let{a->withFrameNanos{};val (tile,offset,x)=reportZoomPosition(a,bitmap.width,bitmap.height,viewport);list.scrollToItem(tile,offset);horizontal.scrollTo(x)}}
      Column(Modifier.fillMaxSize()){
       CompositionLocalProvider(LocalControlBackdrop provides haze){
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
         Text("${(scale*100).roundToInt()}% · 双击或双指缩放",Modifier.weight(1f),style=UiType.metadata,color=muted)
         ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.ZoomOut,"缩小",scale>1){onZoom(scale-.5f,Offset(viewport/2,0f),null)},ToolbarAction(Icons.Outlined.CenterFocusStrong,"适合屏幕"){onZoom(1f,Offset(viewport/2,0f),null)},ToolbarAction(Icons.Outlined.ZoomIn,"放大",scale<3){onZoom(scale+.5f,Offset(viewport/2,0f),null)}))
        }
       }
       Box(Modifier.weight(1f).fillMaxWidth()
        .pointerInput(bitmap){detectTapGestures(onDoubleTap={focus->onZoom(if(latestScale>1.2f)1f else 2f,focus,null)})}
        .pointerInput(bitmap,viewport){awaitEachGesture{
         awaitFirstDown(requireUnconsumed=false)
         var fixed:ReportZoomAnchor?=null
         do{
          val event=awaitPointerEvent(PointerEventPass.Initial)
          if(event.changes.count{it.pressed}>=2){
           val focus=event.calculateCentroid(useCurrent=true)
           if(focus!=Offset.Unspecified){
            if(fixed==null)fixed=reportZoomAnchor(bitmap.width,list.firstVisibleItemIndex,list.firstVisibleItemScrollOffset,horizontal.value,viewport,latestScale,latestScale,focus.x,focus.y)
            onZoom(latestScale*event.calculateZoom(),focus,fixed)
            event.changes.forEach{it.consume()}
           }
          }
         }while(event.changes.any{it.pressed})
        }}.horizontalScroll(horizontal)){
        val width=viewportWidth*scale
        LazyColumn(Modifier.width(width).fillMaxHeight(),state=list){
         items((bitmap.height+REPORT_TILE_HEIGHT-1)/REPORT_TILE_HEIGHT,key={it}){index->
          val sourceY=index*REPORT_TILE_HEIGHT;val height=minOf(REPORT_TILE_HEIGHT,bitmap.height-sourceY)
          var tile by remember(bitmap,index){mutableStateOf<Bitmap?>(null)}
          LaunchedEffect(bitmap,index){tile=withContext(Dispatchers.Default){Bitmap.createBitmap(bitmap,0,sourceY,bitmap.width,height)}}
          Box(Modifier.width(width).height(width*(height.toFloat()/bitmap.width))){tile?.let{Image(it.asImageBitmap(),"报告第 ${index+1} 段",Modifier.fillMaxSize())}}
         }
        }
       }
      }
      if(chapters)FlowDetailPanel({chapters=false},title={Text("报告目录")},body={Column{
       sections.forEach{section->Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{
        chapters=false;val ratio=viewport*scale/bitmap.width
        scope.launch{list.scrollToItem((section.y/REPORT_TILE_HEIGHT).coerceAtMost((bitmap.height-1)/REPORT_TILE_HEIGHT),((section.y%REPORT_TILE_HEIGHT)*ratio).roundToInt())}
       }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){Text(section.title,Modifier.weight(1f),style=UiType.label,color=ink);Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp),tint=muted)}}
      }},confirm={CinemaTextButton({chapters=false}){Text("关闭目录")}})
     }
    }
   }
  }
 }
}
