from pathlib import Path
p=Path("mage-build/MageStudio")
j=p/"app/src/main/java/com/magestudio/browser/MainActivity.java"
s=j.read_text()
def replace(a,b):
 global s
 assert s.count(a)==1, "Unexpected source: "+a
 s=s.replace(a,b)
replace(" private WebView web;"," private WebView web;\n private BrowserDownload browserDownload;")
replace("  web.setDownloadListener((url,agent,disposition,mime,length)->{","  browserDownload=new BrowserDownload(this,web);\n  web.setDownloadListener((url,agent,disposition,mime,length)->{\n   if(url!=null && (url.startsWith(\"blob:\") || url.startsWith(\"data:\"))){browserDownload.start(url,mime,disposition);return;}")
replace('This download format is not supported. Try opening the image directly.','Unsupported download link. Open the generated media and try again.')
replace(" @Override protected void onDestroy(){ finishUpload(null); super.onDestroy(); }"," @Override protected void onDestroy(){ finishUpload(null); if(browserDownload!=null)browserDownload.cancel(); super.onDestroy(); }")
j.write_text(s)
(j.parent/"BrowserDownload.java").write_text(Path("mage-studio-patches/BrowserDownload.java").read_text())
g=p/"app/build.gradle"
v=g.read_text()
assert "versionCode 2" in v and "versionName '1.1'" in v
g.write_text(v.replace("versionCode 2","versionCode 3").replace("versionName '1.1'","versionName '1.2'"))
