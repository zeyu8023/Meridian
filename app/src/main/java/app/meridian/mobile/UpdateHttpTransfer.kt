package app.meridian.mobile

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

internal fun trustedUpdateRedirect(url:String):Boolean=runCatching{
 val u=URI(url)
 u.scheme=="https"&&u.userInfo==null&&(u.port==-1||u.port==443)&&u.host.lowercase() in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com")
}.getOrDefault(false)
internal suspend fun copyUpdateBytes(input:InputStream,output:OutputStream,expected:Long,onProgress:suspend(Long)->Unit){
 require(expected in 1..MAX_UPDATE_BYTES){"安装包大小无效"}
 val buffer=ByteArray(64*1024);var done=0L
 while(true){
  onProgress(done)
  val count=input.read(buffer);if(count<0)break
  done+=count;check(done<=expected){"安装包大小与发布信息不符"}
  output.write(buffer,0,count)
 }
 check(done==expected){"安装包下载不完整，请重新下载"}
 output.flush();onProgress(done)
}
internal suspend fun downloadUpdateFile(url:String,file:File,expected:Long,onProgress:suspend(Long)->Unit){
 var next=url
 repeat(6){
  require(trustedUpdateRedirect(next)){"安装包跳转地址无效"}
  val connection=URL(next).openConnection() as HttpURLConnection
  try{
   connection.instanceFollowRedirects=false;connection.connectTimeout=15000;connection.readTimeout=15000
   connection.setRequestProperty("Accept-Encoding","identity")
   connection.setRequestProperty("User-Agent","Meridian-App-Updater")
   when(val code=connection.responseCode){
    301,302,303,307,308->{next=URL(URL(next),connection.getHeaderField("Location")?:error("下载跳转无效")).toString()}
    200->{
     val length=connection.contentLengthLong
     check(length<0||length==expected){"安装包大小与发布信息不符"}
     connection.inputStream.use{input->file.outputStream().buffered().use{output->copyUpdateBytes(input,output,expected,onProgress)}}
     return
    }
    else->error("下载服务暂时不可用（$code），请稍后重试")
   }
  }finally{connection.disconnect()}
 }
 error("下载跳转次数过多，请重新检查更新")
}
