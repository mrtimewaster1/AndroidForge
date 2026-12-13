from pathlib import Path
p=Path("mage-build/MageStudio")
j=p/"app/src/main/java/com/magestudio/browser/MainActivity.java"
b=j.parent/"BrowserDownload.java"
s=j.read_text()
def replace_once(text,a,b):
 assert text.count(a)==1,"Unexpected source: "+a
 return text.replace(a,b)
s=replace_once(s,"  browserDownload=new BrowserDownload(this,web);","  browserDownload=new BrowserDownload(this,web);\n  browserDownload.installCapture();\n  reload.setOnLongClickListener(v->{browserDownload.testStorage();return true;});")
j.write_text(s)
s=b.read_text()
s=replace_once(s," private final Handler handler=new Handler(Looper.getMainLooper());"," private final Handler handler=new Handler(Looper.getMainLooper());\n private boolean captureInstalled;")
s=replace_once(s," private void toast(String text)",''' void installCapture(){
  if(!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))return;
  try(InputStream in=activity.getAssets().open("download-capture.js");ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[8192];int n;
   while((n=in.read(buf))!=-1)out.write(buf,0,n);
   androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web,out.toString("UTF-8"),new HashSet<>(Arrays.asList("https://mage.space","https://*.mage.space")));
   captureInstalled=true;
  }catch(Exception e){android.util.Log.w("MageDownload","Capture initialization failed",e);}
 }
 void testStorage(){
  if(busy){toast("Finish the active download before testing storage.");return;}
  Uri item=null;
  try{
   ContentValues cv=new ContentValues();
   cv.put(MediaStore.MediaColumns.DISPLAY_NAME,"MageStudio-storage-test-"+System.currentTimeMillis()+".txt");
   cv.put(MediaStore.MediaColumns.MIME_TYPE,"text/plain");
   cv.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Mage Studio");
   cv.put(MediaStore.MediaColumns.IS_PENDING,1);
   item=activity.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
   if(item==null)throw new IOException("Cannot create test");
   try(OutputStream out=activity.getContentResolver().openOutputStream(item,"w")){
    if(out==null)throw new IOException("Cannot open test");
    out.write(new byte[]{77,65,71,69});
   }
   try(InputStream in=activity.getContentResolver().openInputStream(item)){
    if(in==null||in.read()!=77||in.read()!=65||in.read()!=71||in.read()!=69||in.read()!=-1)throw new IOException("Readback mismatch");
   }
   ContentValues published=new ContentValues();published.put(MediaStore.MediaColumns.IS_PENDING,0);
   if(activity.getContentResolver().update(item,published,null,null)!=1)throw new IOException("Could not publish test");
   toast("Storage test PASSED. "+(captureInstalled?"Media capture enabled.":"Update Android System WebView for media capture."));
  }catch(Exception e){android.util.Log.w("MageDownload","Storage test failed",e);toast("Storage test FAILED: "+e.getClass().getSimpleName());}
  finally{if(item!=null)try{activity.getContentResolver().delete(item,null,null);}catch(Exception ignored){}}
 }
 private void toast(String text)''')
s=replace_once(s,'''   +"try{const res=await fetch(url);if(!res.ok)throw Error('fetch');const b=await res.blob();"''','''   +"let stage='read';try{let b;if(typeof window.__mageReadDownload==='function'){b=await window.__mageReadDownload(url);}else{const res=await fetch(url);if(!res.ok)throw Error('fetch');b=await res.blob();}stage='transfer';"''')
s=replace_once(s,'''   +"catch(e){p.postMessage('error:read');}};"''','''   +"catch(e){p.postMessage('error:'+stage);}};"''')
s=replace_once(s,'''    fail("Mage could not read this media. Try downloading it again.");''','''    if("error:read".equals(msg))fail(captureInstalled?"Media source unavailable (D101). Reload Mage and retry.":"Media capture unavailable (D102). Update Android System WebView.");
    else fail("Browser transfer failed (D201). Try again.");''')
s=replace_once(s,'''  }catch(Exception e){fail("Could not save media. Check available storage and try again.");}''','''  }catch(Exception e){android.util.Log.w("MageDownload","Native media transfer failed",e);fail("Could not save media (D301). Long-press Reload to test storage.");}''')
b.write_text(s)
assets=p/"app/src/main/assets"
assets.mkdir(parents=True,exist_ok=True)
(assets/"download-capture.js").write_bytes(Path("mage-studio-v13/download-capture.js").read_bytes())
g=p/"app/build.gradle"
v=g.read_text()
v=replace_once(v,"versionCode 3","versionCode 4")
v=replace_once(v,"versionName '1.2'","versionName '1.3'")
g.write_text(v+"\ndependencies { implementation 'androidx.webkit:webkit:1.12.1' }\n")
(p/"gradle.properties").write_text("android.useAndroidX=true\n")
