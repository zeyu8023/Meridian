package app.meridian.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.meridian.mobile.glass.LocalAppMotion

@Composable internal fun <T> GlassSegmentedControl(options:List<Pair<T,String>>,selected:T,onSelect:(T)->Unit,modifier:Modifier=Modifier,equal:Boolean=true,small:Boolean=false){
 if(options.isEmpty())return
 val shape=RoundedCornerShape(50)
 Box(modifier.height(IntrinsicSize.Max).heightIn(min=if(small)52.dp else 56.dp)){
  SharedGlassControl(shape,Modifier.matchParentSize())
  Row(Modifier.then(if(equal)Modifier.fillMaxWidth()else Modifier.horizontalScroll(rememberScrollState())).height(IntrinsicSize.Max).padding(4.dp).selectableGroup(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
   options.forEach{(id,label)->
    val interaction=remember{MutableInteractionSource()}
    val active=id==selected
    val tint by animateColorAsState(if(active)accent.copy(alpha=if(LocalPalette.current.dark).22f else .13f)else Color.Transparent,tween(LocalAppMotion.current.duration(150,80)),label="segmentTint")
    Box(Modifier.then(if(equal)Modifier.weight(1f)else Modifier).fillMaxHeight().heightIn(min=if(small)44.dp else 48.dp).motionPress(interaction).clip(shape)
     .background(tint).then(if(active)Modifier.border(.55.dp,accent.copy(alpha=.22f),shape)else Modifier)
     .selectable(selected=active,role=Role.Tab,interactionSource=interaction,indication=null){if(!active)onSelect(id)}
     .padding(horizontal=if(equal)7.dp else 13.dp,vertical=8.dp),contentAlignment=Alignment.Center){
     Text(label,fontSize=if(small)12.sp else 14.sp,lineHeight=20.sp,fontWeight=if(active)FontWeight.SemiBold else FontWeight.Medium,color=if(active)readableTint(accent,glassWhite)else muted)
    }
   }
  }
 }
}
