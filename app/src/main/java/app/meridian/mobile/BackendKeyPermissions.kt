package app.meridian.mobile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal val backendKeyScopes=listOf("vehicle:read" to "车辆信息","assistant:chat" to "车辆助手","charge:cost:write" to "充电费用录入")
@Composable internal fun BackendKeyPermissions(api:Api,key:JSONObject,onChanged:()->Unit){
 var open by remember{mutableStateOf(false)};val action=rememberServerAction()
 val existing=key.safeText("scope").split(Regex("\\s+")).filter{it.isNotBlank()}.toSet()
 var selected by remember(key.toString()){mutableStateOf(existing)}
 CinemaTextButton({selected=existing;open=true},enabled=key.safeText("status")=="ACTIVE"){Text("权限")}
 if(open)FlowDetailPanel({if(!action.busy)open=false},title={Text("密钥权限")},body={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
  backendKeyScopes.forEach{(id,label)->CinemaChoice(id in selected,{selected=if(id in selected)selected-id else selected+id},{Text(label)},Modifier.fillMaxWidth())}
  Text("只修改选中密钥的权限，不更换密钥。充电费用录入需后端v1.2.2+。",style=UiType.metadata,color=muted)
  ServerNotice(action)
 }},confirm={CinemaButton({action.run("权限已保存"){
  api.call("/user/api-key/permissions",JSONObject().put("id",key.get("id")).put("scope",selected.sorted().joinToString(" ")));open=false;onChanged()
 }},enabled=!action.busy){Text("保存权限")}},dismiss={CinemaTextButton({open=false},enabled=!action.busy){Text("取消")}})
}
@Composable internal fun AgentIntegrationGuide(){
 val context=LocalContext.current;var issue by remember{mutableStateOf("")}
 fun open(url:String){try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}catch(_:Exception){issue="无法打开浏览器"}}
 Panel{
  SectionTitle("电脑 AI Agent 接入",Icons.Outlined.AutoAwesome)
  Text("官方 Skill 可让电脑端 Agent 查询车况、行程、充电和能耗。先在电脑配置服务地址及所需 API 权限，密钥不要粘贴到对话中。",style=UiType.label,color=muted)
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   CinemaOutlineButton({open("https://www.xiaomievmate.com/issues/skill-install")},Modifier.weight(1f)){Text("Skill 接入教程")}
   CinemaOutlineButton({open("https://www.xiaomievmate.com/issues/open-api")},Modifier.weight(1f)){Text("开放 API 文档")}
  }
  if(issue.isNotBlank())Text(issue,style=UiType.metadata,color=muted)
 }
}
