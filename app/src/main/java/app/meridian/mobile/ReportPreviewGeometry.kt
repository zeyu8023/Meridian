package app.meridian.mobile

import kotlin.math.*
internal const val REPORT_TILE_HEIGHT=768
internal data class ReportPreviewSection(val title:String,val y:Int)
internal data class ReportZoomAnchor(val sourceX:Float,val sourceY:Float,val focusX:Float,val focusY:Float,val scale:Float)
internal fun reportZoomAnchor(sourceWidth:Int,firstTile:Int,offset:Int,scrollX:Int,viewport:Float,oldScale:Float,newScale:Float,focusX:Float,focusY:Float):ReportZoomAnchor{
 val ratio=(viewport*oldScale/sourceWidth).coerceAtLeast(.001f)
 return ReportZoomAnchor((scrollX+focusX)/ratio,firstTile*REPORT_TILE_HEIGHT+(offset+focusY)/ratio,focusX,focusY,newScale.coerceIn(1f,3f))
}
internal fun reportZoomPosition(anchor:ReportZoomAnchor,sourceWidth:Int,sourceHeight:Int,viewport:Float):Triple<Int,Int,Int>{
 val ratio=viewport*anchor.scale/sourceWidth
 val top=(anchor.sourceY*ratio-anchor.focusY).coerceAtLeast(0f)
 val last=((sourceHeight-1)/REPORT_TILE_HEIGHT).coerceAtLeast(0)
 val tile=(top/(REPORT_TILE_HEIGHT*ratio)).toInt().coerceIn(0,last)
 val offset=(top-tile*REPORT_TILE_HEIGHT*ratio).roundToInt().coerceAtLeast(0)
 val x=(anchor.sourceX*ratio-anchor.focusX).roundToInt().coerceIn(0,(viewport*(anchor.scale-1)).roundToInt().coerceAtLeast(0))
 return Triple(tile,offset,x)
}
