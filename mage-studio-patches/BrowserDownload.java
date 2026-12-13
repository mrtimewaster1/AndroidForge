package com.magestudio.browser;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/** One user-initiated, origin-scoped transfer, with bounded chunks and backpressure. */
final class BrowserDownload {
 private final MainActivity activity;
 private final WebView web;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private WebMessagePort port;
 private Uri pending;
 private OutputStream output;
 private long expected, written;
 private String filename;
 private boolean busy;
 private final Runnable timeout=()->fail("Download timed out. Try again.");
 BrowserDownload(MainActivity activity,WebView web){this.activity=activity;this.web=web;}
 private void toast(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
 private void arm(){handler.removeCallbacks(timeout);handler.postDelayed(timeout,60000);}
 private void close(){
  handler.removeCallbacks(timeout);
  if(port!=null){try{port.close();}catch(Exception ignored){}port=null;}
  if(output!=null){try{output.close();}catch(Exception ignored){}output=null;}
  if(pending!=null){try{activity.getContentResolver().delete(pending,null,null);}catch(Exception ignored){}pending=null;}
  busy=false;
 }
 void cancel(){close();}
 private void fail(String reason){close();toast(reason);}
 private void ack(){arm();port.postMessage(new WebMessage("ok"));}
 private String extension(String mime){
  switch(mime){
   case "image/jpeg":return "jpg";
   case "image/png":return "png";
   case "image/webp":return "webp";
   case "image/gif":return "gif";
   case "image/avif":return "avif";
   case "video/mp4":return "mp4";
   case "video/webm":return "webm";
   case "video/quicktime":return "mov";
   default:String ext=MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);return ext==null?"bin":ext;
  }
 }
 private void begin(String reported,String declared,String disposition,long size)throws Exception{
  if(size<=0 || size>4L*1024*1024*1024)throw new IOException("Invalid media size");
  String mime=reported==null?"":reported.split(";")[0].trim().toLowerCase(Locale.ROOT);
  if(!mime.startsWith("image/")&&!mime.startsWith("video/")){
   mime=declared==null?"":declared.split(";")[0].trim().toLowerCase(Locale.ROOT);
  }
  if(!mime.startsWith("image/")&&!mime.startsWith("video/")){
   String guessed=URLUtil.guessFileName("https://www.mage.space/download",disposition,null);
   String ext=MimeTypeMap.getFileExtensionFromUrl(guessed);
   String mapped=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.ROOT));
   mime=mapped!=null&&(mapped.startsWith("image/")||mapped.startsWith("video/"))?mapped:"application/octet-stream";
  }
  String name=disposition!=null&&!disposition.isEmpty()?URLUtil.guessFileName("https://www.mage.space/download",disposition,mime):"MageStudio-"+System.currentTimeMillis()+"."+extension(mime);
  name=name.replaceAll("[^a-zA-Z0-9._ -]","_");
  if(name.length()>180)name="MageStudio-"+System.currentTimeMillis()+"."+extension(mime);
  if(name.isEmpty()||name.startsWith("."))name="MageStudio-"+System.currentTimeMillis()+"."+extension(mime);
  filename=name;
  ContentValues cv=new ContentValues();
  cv.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
  cv.put(MediaStore.MediaColumns.MIME_TYPE,mime);
  cv.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Mage Studio");
  cv.put(MediaStore.MediaColumns.IS_PENDING,1);
  pending=activity.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
  if(pending==null)throw new IOException("Cannot create download");
  output=activity.getContentResolver().openOutputStream(pending,"w");
  if(output==null)throw new IOException("Cannot open download");
  expected=size;written=0;
 }
 private void receive(String msg,String mime,String disposition){
  try{
   if(!busy || msg==null) return;
   if(msg.startsWith("start:") && output==null){
    JSONObject meta=new JSONObject(msg.substring(6));
    begin(meta.optString("type"),mime,disposition,meta.getLong("size"));ack();
   }else if(msg.startsWith("chunk:") && output!=null){
    if(msg.length()>180000)throw new IOException("Chunk too large");
    byte[] bytes=Base64.decode(msg.substring(6),Base64.DEFAULT);
    if(bytes.length==0||bytes.length>131072||written+bytes.length>expected)throw new IOException("Invalid chunk");
    output.write(bytes);written+=bytes.length;ack();
   }else if("done".equals(msg)&&output!=null&&written==expected){
    output.close();output=null;
    ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.IS_PENDING,0);
    if(activity.getContentResolver().update(pending,cv,null,null)!=1)throw new IOException("Could not publish file");
    pending=null;String saved=filename;close();toast("Saved to Downloads/Mage Studio: "+saved);
   }else if(msg.startsWith("error:")){
    fail("Mage could not read this media. Try downloading it again.");
   }else throw new IOException("Unexpected download message");
  }catch(Exception e){fail("Could not save media. Check available storage and try again.");}
 }
 void start(String url,String mime,String disposition){
  if(busy){toast("A media download is already running.");return;}
  Uri page=Uri.parse(web.getUrl()==null?"":web.getUrl());
  String host=page.getHost();
  if(!"https".equalsIgnoreCase(page.getScheme())||host==null||!(host.equals("mage.space")||host.endsWith(".mage.space"))||(page.getPort()!=-1&&page.getPort()!=443)){
   toast("Open Mage.space before downloading.");return;
  }
  String origin="https://"+host;
  if(url.startsWith("blob:")&&!url.startsWith("blob:"+origin+"/")){
   toast("This media belongs to a different browser page.");return;
  }
  if(!url.startsWith("blob:")&&!url.startsWith("data:")){toast("Unsupported download link.");return;}
  busy=true;arm();
  final String token=UUID.randomUUID().toString();
  // The only native channel is a fresh port delivered to the exact HTTPS origin.
  // Acknowledgments bound both memory consumption and the queued message count.
  String js="(function(){const token="+JSONObject.quote(token)+",url="+JSONObject.quote(url)+";"
   +"const listener=async function(e){if(e.data!==token||!e.ports||!e.ports.length)return;"
   +"window.removeEventListener('message',listener);const p=e.ports[0];"
   +"let resolve; p.onmessage=function(e){if(e.data==='ok'&&resolve){const r=resolve;resolve=null;r();}};"
   +"function send(s){return new Promise(r=>{resolve=r;p.postMessage(s);});}"
   +"try{const res=await fetch(url);if(!res.ok)throw Error('fetch');const b=await res.blob();"
   +"await send('start:'+JSON.stringify({type:b.type,size:b.size}));"
   +"for(let i=0;i<b.size;i+=131072){const a=new Uint8Array(await b.slice(i,i+131072).arrayBuffer());"
   +"let s='';for(let j=0;j<a.length;j+=8192)s+=String.fromCharCode.apply(null,a.subarray(j,j+8192));"
   +"await send('chunk:'+btoa(s));}p.postMessage('done');}"
   +"catch(e){p.postMessage('error:read');}};"
   +"window.addEventListener('message',listener);setTimeout(()=>window.removeEventListener('message',listener),15000);return true;})()";
  try{
   WebMessagePort[] pair=web.createWebMessageChannel();
   port=pair[0];
   port.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){
    @Override public void onMessage(WebMessagePort source,WebMessage message){if(source==port)receive(message.getData(),mime,disposition);}
   });
   web.evaluateJavascript(js,result->{
    if(!busy||port!=pair[0]){try{pair[1].close();}catch(Exception ignored){}return;}
    if(!"true".equals(result)){try{pair[1].close();}catch(Exception ignored){}fail("Could not prepare media download.");return;}
    try{web.postWebMessage(new WebMessage(token,new WebMessagePort[]{pair[1]}),Uri.parse(origin));toast("Saving media to Downloads…");}
    catch(Exception e){try{pair[1].close();}catch(Exception ignored){}fail("Could not connect to the media download.");}
   });
  }catch(Exception e){fail("Could not start media download.");}
 }
}
