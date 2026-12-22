package app.off.local;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.print.*;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.*;
import java.util.*;
import org.json.*;

/** Point d'entrée unique de l'interface : une opération, des paramètres JSON, un résultat JSON. */
final class Engine {
 static volatile String progress="";
 private static boolean ready;

 private static synchronized void prepare(Context c)throws Exception{
  if(ready)return;
  com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(c.getApplicationContext());
  Store.erase(Store.exports(c));
  File[] folders=Store.root(c).listFiles(f->f.isDirectory()&&!f.getName().startsWith("."));
  if(folders!=null)for(File f:folders){
   for(File part:Store.list(f,".part"))part.delete();
   // Brouillons de la version 0.7 : transformés en PDF pour ne rien perdre
   File old=new File(f,"pages"),swap=new File(old,"swap.tmp");
   if(!old.isDirectory())continue;
   if(swap.exists())swap.renameTo(new File(old,System.currentTimeMillis()+".jpg"));
   File[] pages=Store.list(old,".jpg");
   if(pages.length>0){
    File tmp=Store.temp(f);Pdf.write(tmp,"Brouillon",Arrays.asList(pages));Store.replace(tmp,Store.next(f,"Brouillon récupéré"));
   }
   Store.erase(old);
  }
  ready=true;
 }
 private static JSONObject doc(File f)throws JSONException{return new JSONObject().put("doc",Store.id(f));}
 private static String data(Bitmap b,int quality){
  ByteArrayOutputStream o=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,quality,o);b.recycle();
  return "data:image/jpeg;base64,"+Base64.encodeToString(o.toByteArray(),Base64.NO_WRAP);
 }
 private static Bitmap layer(String png){
  byte[] b=Base64.decode(png.substring(png.indexOf(',')+1),Base64.DEFAULT);
  Bitmap image=BitmapFactory.decodeByteArray(b,0,b.length);
  if(image==null)throw new Store.Problem("Dessin illisible");
  return image;
 }
 private static List<File> docs(Context c,JSONArray a)throws JSONException{
  List<File> l=new ArrayList<>();for(int i=0;i<a.length();i++)l.add(Store.doc(c,a.getString(i)));return l;
 }

 static JSONObject run(Activity c,String op,JSONObject a)throws Exception{
  prepare(c);
  if(!op.equals("image")&&!op.equals("scanImage")&&!op.equals("scanLooks"))progress="";
  switch(op){
   case "prepare":return new JSONObject();
   // Scan en cours
   case "scan":return Session.state(c);
   case "scanImage":return new JSONObject().put("src",data(Session.image(c,a.getString("id"),a.optBoolean("raw"),a.optInt("size",900)),82));
   case "scanPlain":return new JSONObject().put("src",data(Session.looks(c,a.getString("id"),a.optInt("size",900),0)[0],82));
   case "scanLooks":{
    int[] all=new int[Scan.FILTERS];for(int i=0;i<all.length;i++)all[i]=i;
    JSONArray looks=new JSONArray();
    for(Bitmap b:Session.looks(c,a.getString("id"),260,all))looks.put(data(b,70));
    return new JSONObject().put("looks",looks);
   }
   case "scanDetect":{
    float[] q=Session.detect(c,a.getString("id"));JSONObject o=new JSONObject().put("found",q!=null);
    if(q!=null){JSONArray corners=new JSONArray();for(float v:q)corners.put((double)v);o.put("corners",corners);}
    return o;
   }
   case "scanChange":return Session.change(c,a);
   case "scanOrder":return Session.order(c,a.getJSONArray("ids"));
   case "scanClear":Session.clear(c);return new JSONObject();
   case "scanSave":return doc(Session.finish(c,a));
   // Bibliothèque
   case "folderNew":return new JSONObject().put("name",Store.folder(c,a.getString("name")).getName());
   case "folderRename":{
    File from=Store.folder(c,a.getString("name")),to=new File(Store.root(c),Store.check(a.getString("to")));
    if(to.exists()||!from.renameTo(to))throw new Store.Problem("Ce nom est déjà utilisé");
    return new JSONObject().put("name",to.getName());
   }
   case "folderDelete":Store.erase(Store.folder(c,a.getString("name")));return new JSONObject();
   case "rename":case "move":{
    File from=Store.doc(c,a.getString("doc")),folder=op.equals("move")?Store.folder(c,a.getString("folder")):from.getParentFile();
    String title=op.equals("move")?Store.title(from):Store.check(a.getString("title"));
    if(folder.equals(from.getParentFile())&&title.equals(Store.title(from)))return doc(from);
    File to=Store.next(folder,title),text=Store.text(from);
    Store.replace(from,to);if(text.exists())Store.replace(text,Store.text(to));
    return doc(to);
   }
   case "delete":for(File f:docs(c,a.getJSONArray("docs"))){f.delete();Store.text(f).delete();}return new JSONObject();
   case "search":{
    JSONArray found=new JSONArray();String term=fold(a.getString("term"));
    File[] folders=Store.root(c).listFiles(f->f.isDirectory()&&!f.getName().startsWith("."));
    if(folders!=null&&term.length()>1)for(File f:folders)for(File d:Store.list(f,".pdf"))if(fold(Store.read(Store.text(d))).contains(term))found.put(Store.id(d));
    return new JSONObject().put("docs",found);
   }
   // Affichage
   case "image":{
    File f=Store.doc(c,a.getString("doc"));int page=a.optInt("page"),size=Math.min(2600,a.optInt("size",320));
    if(Docs.locked(f))return new JSONObject().put("locked",true).put("pages",0);
    File cache=new File(c.getCacheDir(),"thumb");cache.mkdirs();
    String key=Integer.toHexString((f.getPath()+f.lastModified()+":"+f.length()).hashCode())+"-"+page+"-"+size;
    File kept=new File(cache,key+".jpg");int count=Docs.count(f);
    if(size<=400&&kept.length()>0)return new JSONObject().put("pages",count).put("src","data:image/jpeg;base64,"+Base64.encodeToString(java.nio.file.Files.readAllBytes(kept.toPath()),Base64.NO_WRAP));
    Bitmap b=Docs.page(f,page,size);
    if(size<=400)Scan.jpeg(b,kept,80);
    return new JSONObject().put("pages",count).put("src",data(b,85));
   }
   // Outils PDF
   case "merge":return doc(Docs.merge(Store.folder(c,a.optString("folder")),a.getString("title"),docs(c,a.getJSONArray("docs"))));
   case "extract":{
    File f=Store.doc(c,a.getString("doc")),to=Store.next(f.getParentFile(),Store.title(f)+" extrait");
    Docs.arrange(f,to,Docs.range(a.getString("range"),Docs.count(f)));return doc(to);
   }
   case "arrange":{File f=Store.doc(c,a.getString("doc"));Docs.arrange(f,f,a.getJSONArray("pages"));return doc(f);}
   case "protect":return doc(Docs.protect(Store.doc(c,a.getString("doc")),a.getString("password")));
   case "unlock":{File f=Store.doc(c,a.getString("doc"));Docs.unlock(f,a.getString("password"));return doc(f);}
   case "watermark":{
    // Sur une copie : un filigrane ne s'enlève plus
    File f=Store.doc(c,a.getString("doc")),to=Store.next(f.getParentFile(),Store.title(f)+" filigrane"),tmp=Store.temp(f.getParentFile());
    try{try(InputStream in=new FileInputStream(f)){Store.copy(in,tmp);}Docs.watermark(tmp,a.getString("text"));Store.replace(tmp,to);}finally{tmp.delete();}
    return doc(to);
   }
   case "overlay":{
    File f=Store.doc(c,a.getString("doc"));Bitmap b=layer(a.getString("png"));
    try{Docs.overlay(f,a.getInt("page"),b);}finally{b.recycle();}
    return doc(f);
   }
   case "compress":return doc(Docs.compress(Store.doc(c,a.getString("doc"))));
   case "sheet":return doc(Docs.sheet(Store.doc(c,a.getString("doc")),a.optInt("per",2)));
   case "text":{File f=Store.doc(c,a.getString("doc"));Docs.words(c,f);return new JSONObject().put("text",Store.read(Store.text(f)));}
   case "convert":return convert(c,Store.doc(c,a.getString("doc")),a.getString("to"));
   // Signature
   case "signature":return new JSONObject().put("png",Store.read(new File(Store.hidden(c,".sign"),"signature.txt")));
   case "signatureSave":Store.write(new File(Store.hidden(c,".sign"),"signature.txt"),a.getString("png"));return new JSONObject();
   // Sorties
   case "share":case "open":case "download":case "print":return out(c,op,files(c,a));
   default:throw new Store.Problem("Action inconnue");
  }
 }
 private static String fold(String s){
  return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).trim();
 }
 private static JSONObject convert(Context c,File f,String to)throws Exception{
  File dir=Store.exports(c);JSONArray names=new JSONArray();String title=Store.title(f);
  File target=new File(dir,title+"."+to);
  if(to.equals("jpg")||to.equals("pptx")){
   List<File> images=new ArrayList<>();int n=Docs.count(f);
   for(int i=0;i<n;i++){
    progress="Page "+(i+1)+" sur "+n;
    File j=to.equals("pptx")?Store.temp(dir):new File(dir,title+(n>1?" - page "+(i+1):"")+".jpg");
    Bitmap b=Docs.page(f,i,to.equals("pptx")?1800:2480);
    try{Scan.jpeg(b,j,88);}finally{b.recycle();}
    images.add(j);if(to.equals("jpg"))names.put(j.getName());
   }
   if(to.equals("pptx"))try{Office.pptx(target,images);names.put(target.getName());}finally{for(File j:images)j.delete();}
  }else{
   List<Office.Page> pages=Docs.words(c,f);boolean any=false;
   for(Office.Page p:pages)any|=!p.words.isEmpty();
   if(!any)throw new Store.Problem("Aucun texte trouvé dans ce document");
   progress="Création du fichier";
   switch(to){
    case "docx":Office.docx(target,pages);break;
    case "xlsx":Office.xlsx(target,pages);break;
    case "txt":Store.write(target,Store.read(Store.text(f)));break;
    default:throw new Store.Problem("Format inconnu");
   }
   names.put(target.getName());
  }
  return new JSONObject().put("files",names);
 }
 /** Fichiers désignés par « docs » (bibliothèque) ou « files » (conversions). */
 static List<File> files(Context c,JSONObject a)throws Exception{
  if(a.has("docs"))return docs(c,a.getJSONArray("docs"));
  List<File> l=new ArrayList<>();JSONArray names=a.getJSONArray("files");
  for(int i=0;i<names.length();i++){
   File f=new File(Store.exports(c),names.getString(i));
   if(!f.getCanonicalFile().getParentFile().equals(Store.exports(c).getCanonicalFile())||!f.isFile())throw new Store.Problem("Fichier introuvable");
   l.add(f);
  }
  return l;
 }
 private static JSONObject out(Activity c,String how,List<File> files)throws Exception{
  if(files.isEmpty())throw new Store.Problem("Aucun fichier");
  File first=files.get(0);
  if(how.equals("download")){
   for(File f:files)Exchange.export(c.getContentResolver(),f,f.getName(),Files.mime(f));
   return new JSONObject().put("message",files.size()>1?files.size()+" fichiers enregistrés dans Téléchargements/OFF":"Enregistré dans Téléchargements/OFF");
  }
  c.runOnUiThread(()->{
   try{
    if(how.equals("print")){
     ((PrintManager)c.getSystemService(Context.PRINT_SERVICE)).print(Store.title(first),new Printer(first),null);return;
    }
    ArrayList<Uri> uris=new ArrayList<>();for(File f:files)uris.add(Files.uri(f));
    ClipData clip=ClipData.newRawUri(first.getName(),uris.get(0));
    for(int i=1;i<uris.size();i++)clip.addItem(new ClipData.Item(uris.get(i)));
    Intent i;
    if(how.equals("open"))i=new Intent(Intent.ACTION_VIEW).setDataAndType(uris.get(0),Files.mime(first));
    else if(uris.size()>1)i=new Intent(Intent.ACTION_SEND_MULTIPLE).setType(Files.mime(first)).putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
    else i=new Intent(Intent.ACTION_SEND).setType(Files.mime(first)).putExtra(Intent.EXTRA_STREAM,uris.get(0));
    i.setClipData(clip);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    c.startActivity(how.equals("open")?i:Intent.createChooser(i,"Partager"));
   }catch(Exception e){android.widget.Toast.makeText(c,"Aucune application disponible pour cette action",android.widget.Toast.LENGTH_LONG).show();}
  });
  return new JSONObject();
 }
 private static final class Printer extends PrintDocumentAdapter{
  final File file;Printer(File f){file=f;}
  @Override public void onLayout(PrintAttributes o,PrintAttributes n,CancellationSignal s,LayoutResultCallback done,Bundle b){
   if(s.isCanceled()){done.onLayoutCancelled();return;}
   done.onLayoutFinished(new PrintDocumentInfo.Builder(file.getName()).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(),true);
  }
  @Override public void onWrite(PageRange[] p,ParcelFileDescriptor to,CancellationSignal s,WriteResultCallback done){
   try(InputStream in=new FileInputStream(file);OutputStream o=new FileOutputStream(to.getFileDescriptor())){
    byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)o.write(b,0,n);
    done.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
   }catch(IOException e){done.onWriteFailed(e.getMessage());}
  }
 }

 /** Fichiers choisis dans le sélecteur d'Android : images vers le scan, PDF et bureautique vers la bibliothèque. */
 static JSONObject take(Context c,List<Uri> uris,JSONObject a)throws Exception{
  prepare(c);
  JSONArray docs=new JSONArray(),errors=new JSONArray();int pages=0,n=0;
  for(Uri uri:uris){
   progress="Import "+(++n)+" sur "+uris.size();
   String name="Document",mime=String.valueOf(c.getContentResolver().getType(uri));
   try(android.database.Cursor q=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
    if(q!=null&&q.moveToFirst()&&q.getString(0)!=null)name=q.getString(0);
   }catch(Exception e){/* nom absent : « Document » convient */}
   File tmp=File.createTempFile("import",null,c.getCacheDir());
   try{
    try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Lecture impossible");Store.copy(in,tmp);}
    String title=name.replaceAll("\\.[^.]{1,5}$","");
    if(mime.startsWith("image/")){
     File raw=Session.photo(c);
     try(InputStream in=new FileInputStream(tmp)){Store.copy(in,raw);}
     pages=Session.add(c,raw,a.optString("mode","document"));
    }else{
     File folder=Store.folder(c,a.optString("folder"));
     if(mime.equals("application/pdf")||name.toLowerCase(Locale.ROOT).endsWith(".pdf")){
      if(!Docs.locked(tmp))Docs.count(tmp);
      File to=Store.next(folder,title),near=Store.temp(folder);
      try{try(InputStream in=new FileInputStream(tmp)){Store.copy(in,near);}Store.replace(near,to);}finally{near.delete();}
      docs.put(Store.id(to));
     }else docs.put(Store.id(Docs.fromOffice(tmp,folder,title)));
    }
   }catch(Exception|OutOfMemoryError e){
    android.util.Log.w("OFF","Import",e);errors.put(name+" : "+(e instanceof Store.Problem?e.getMessage():"fichier illisible"));
   }finally{tmp.delete();}
  }
  return new JSONObject().put("docs",docs).put("pages",pages).put("errors",errors);
 }
}
