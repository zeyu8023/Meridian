package app.meridian.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ChargeSamplesTable(points:List<ChargeProcessPoint>,onClose:()->Unit,onSelect:(ChargeProcessPoint)->Unit){
 WindowSafeDialog(onClose,DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
  PredictiveSceneFrame(onBack=onClose){
   Column(Modifier.fillMaxSize().background(Brush.verticalGradient(LocalPalette.current.background)).statusBarsPadding().navigationBarsPadding().padding(horizontal=18.dp)){
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically){Text("充电采样数据",Modifier.weight(1f),style=UiType.label,color=ink);ToolbarActionStrip(listOf(ToolbarAction(Icons.Outlined.Close,"关闭数据表"){onClose()}))}
    Text("点选一行返回曲线定位；— 表示该字段未返回。",style=UiType.metadata,color=muted)
    LazyColumn(Modifier.weight(1f)){
     stickyHeader{Row(Modifier.fillMaxWidth().background(glassWhite).padding(vertical=14.dp)){Text("时间",Modifier.weight(1.2f),style=UiType.metadata,color=muted);Text("电量",Modifier.weight(.8f),style=UiType.metadata,color=muted);Text("功率",Modifier.weight(1f),style=UiType.metadata,color=muted)}}
     itemsIndexed(points,key={_,p->p.sourceIndex}){i,p->
      Column(Modifier.fillMaxWidth().background(if(i%2==0)softWash else glassWhite).clickable{onSelect(p)}.padding(vertical=12.dp,horizontal=4.dp)){
       Row(Modifier.fillMaxWidth()){
        Text(p.time.ifBlank{"采样 ${i+1}"},Modifier.weight(1.2f),style=UiType.label,color=ink)
        Text(numberText(p.soc)+"%",Modifier.weight(.8f),style=UiType.label,color=ink)
        Text(numberText(p.power)+" kW",Modifier.weight(1f),style=UiType.label,color=ink)
       }
       Text("${numberText(p.voltage)} V · ${numberText(p.current)} A",style=UiType.metadata,color=muted)
      }
     }
    }
   }
  }
 }
}
