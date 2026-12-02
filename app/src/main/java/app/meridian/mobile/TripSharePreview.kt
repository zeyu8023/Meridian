package app.meridian.mobile

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun TripSharePreview(data: JSONObject, insight: JSONObject?, colors: PosterTheme, onClose: () -> Unit) {
 val context = LocalContext.current
 val scope = rememberCoroutineScope()
 val preferences = remember(context) { TripSharePreferences(context) }
 var privacy by remember { mutableStateOf(preferences.read()) }
 var poster by remember(data, insight, privacy, colors) { mutableStateOf<Bitmap?>(null) }
 var renderError by remember(data, insight, privacy, colors) { mutableStateOf("") }
 var renderAttempt by remember { mutableIntStateOf(0) }
 var exporting by remember { mutableStateOf(false) }
 var pendingSave by remember { mutableStateOf<Bitmap?>(null) }
 var notice by remember { mutableStateOf("") }
 var exportError by remember { mutableStateOf(false) }

 fun export(failure: String, action: suspend () -> Unit) {
  exporting = true
  notice = ""
  exportError = false
  scope.launch {
   try {
    action()
   } catch (e: CancellationException) {
    throw e
   } catch (_: Exception) {
    exportError = true
    notice = failure
   } finally {
    exporting = false
   }
  }
 }
 val chooseDestination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
  val image = pendingSave
  pendingSave = null
  if(uri != null && image != null)export("图片保存失败，请重试") {
   saveTripPoster(context, image, uri)
   notice = "图片已保存"
  }
 }
 LaunchedEffect(data, insight, privacy, colors, renderAttempt) {
  renderError = ""
  try {
   poster = createTripPoster(data, insight, privacy, colors)
  } catch (e: CancellationException) {
   throw e
  } catch (_: Exception) {
   renderError = "图片生成失败，请重试"
  }
 }

 fun update(next: SharePrivacy) {
  privacy = next
  preferences.save(next)
  notice = ""
 }

 val image = poster
 val ready = image != null && !exporting && pendingSave == null
 FlowDetailPanel(
  onDismiss = onClose,
  title = { Text("行程分享预览") },
  confirm = {
   if(notice.isNotBlank())Text(notice, style = UiType.label, color = if(exportError)MaterialTheme.colorScheme.error else ink)
   Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    CinemaOutlineButton(onClick = {
     if(image != null) {
      if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)export("图片保存失败，请重试") {
       saveTripPoster(context, image)
       notice = "已保存到相册 · Meridian"
      } else {
       pendingSave = image
       try {
        chooseDestination.launch("Meridian-行程.png")
       } catch (_: Exception) {
        pendingSave = null
        exportError = true
        notice = "无法打开保存位置"
       }
      }
     }
    }, modifier = Modifier.weight(1f), enabled = ready) { Text("保存图片") }
    CinemaButton(onClick = {
     if(image != null)export("图片分享失败，请重试") { shareTripPoster(context, image) }
    }, modifier = Modifier.weight(1f), enabled = ready) { Text("分享图片") }
   }
  },
  dismiss = { CinemaTextButton(onClose) { Text("关闭") } },
  body = {
   Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    TripShareSwitch("隐藏起终点地址", privacy.hideAddresses, !exporting && pendingSave == null) { update(privacy.copy(hideAddresses = it)) }
    TripShareSwitch("隐藏路线与位置", privacy.hideRoute, !exporting && pendingSave == null) { update(privacy.copy(hideRoute = it)) }
    TripShareSwitch("隐藏精确时间", privacy.hideTime, !exporting && pendingSave == null) { update(privacy.copy(hideTime = it)) }
    if(privacy.protected)Text("开启隐私保护时，海报使用行程数据摘要。", style = UiType.metadata, color = muted)
    when {
     renderError.isNotBlank() -> {
      Text(renderError, color = MaterialTheme.colorScheme.error)
      CinemaTextButton({ renderAttempt++ }) { Text("重新生成") }
     }
     image == null -> FlowLoading(label = "正在生成预览…")
     else -> Image(image.asImageBitmap(), "行程分享图片", Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
    }
   }
  }
 )
}

@Composable
private fun TripShareSwitch(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
 Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
  Text(label, Modifier.weight(1f), style = UiType.label)
  Switch(checked, onChange, enabled = enabled)
 }
}
