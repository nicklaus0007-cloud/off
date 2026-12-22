package app.off.local;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Scan en cours, gardé sur disque : une fermeture ou un appel ne fait rien perdre. */
final class Session {
 static final int SOURCE=3000,PAGE=2480,COMPACT=1600;
 private static File dir(Context c){return Store.hidden(c,".scan");}
 private static File raw(Context c,String name){return new File(dir(c),name);}
 private static File done(Context c,String id){return new File(dir(c),id+".jpg");}
 static synchronized JSONObject state(Context c)throws Exception{
  String s=Store.read(new File(dir(c),"state.json"));
  return s.isEmpty()?new JSONObject().put("mode","document").put("pages",new JSONArray()):new JSONObject(s);
 }
 private static void save(Context c,JSONObject s)throws Exception{Store.write(new File(dir(c),"state.json"),s.toString());}
 static synchronized void clear(Context c){Store.erase(dir(c));}
 static File photo(Context c){return raw(c,"raw-"+UUID.randomUUID()+".img");}

 /** Ajoute une photo. Un livre donne deux pages issues de la même photo. */
 static synchronized int add(Context c,File photo,String mode)throws Exception{
  Bitmap b=Scan.read(photo,SOURCE);
  try{
   float[] q=Scan.corners(b);boolean found=q!=null;
   if(!found)q=Scan.FULL.clone();
   JSONObject s=state(c);JSONArray pages=s.getJSONArray("pages");
   s.put("mode",mode);
   int filter="id".equals(mode)||"photo".equals(mode)?0:5;
   List<float[]> quads=new ArrayList<>();
   if("book".equals(mode)){
    float tx=(q[0]+q[2])/2,ty=(q[1]+q[3])/2,bx=(q[6]+q[4])/2,by=(q[7]+q[5])/2;
    quads.add(new float[]{q[0],q[1],tx,ty,bx,by,q[6],q[7]});
    quads.add(new float[]{tx,ty,q[2],q[3],q[4],q[5],bx,by});
   }else quads.add(q);
   for(float[] quad:quads){
    JSONObject p=new JSONObject().put("id",UUID.randomUUID().toString()).put("raw",photo.getName())
     .put("filter",filter).put("turn",0).put("found",found).put("corners",array(quad));
    render(c,p,b);pages.put(p);
   }
   save(c,s);return pages.length();
  }finally{b.recycle();}
 }
 private static JSONArray array(float[] q)throws JSONException{
  JSONArray a=new JSONArray();for(float v:q)a.put((double)v);return a;
 }
 private static float[] quad(JSONArray a)throws JSONException{
  if(a.length()!=8)throw new Store.Problem("Vérifie les quatre coins");
  float[] q=new float[8];for(int i=0;i<8;i++)q[i]=(float)a.getDouble(i);return q;
 }
 private static void render(Context c,JSONObject p,Bitmap source)throws Exception{
  float[] q=quad(p.getJSONArray("corners"));
  if(!Scan.valid(q))throw new Store.Problem("Vérifie les quatre coins");
  Bitmap b=Scan.render(source,q,p.getInt("filter"),p.getInt("turn"),PAGE);
  File tmp=Store.temp(dir(c));
  try{Scan.jpeg(b,tmp,88);Store.replace(tmp,done(c,p.getString("id")));}
  finally{b.recycle();tmp.delete();}
 }
 private static JSONObject find(JSONArray pages,String id)throws JSONException{
  for(int i=0;i<pages.length();i++)if(pages.getJSONObject(i).getString("id").equals(id))return pages.getJSONObject(i);
  throw new Store.Problem("Page introuvable");
 }
 static synchronized Bitmap image(Context c,String id,boolean original,int size)throws Exception{
  JSONObject p=find(state(c).getJSONArray("pages"),id);
  return Scan.read(original?raw(c,p.getString("raw")):done(c,id),size);
 }
 /** Aperçu d'une page redressée, avec le filtre donné : une seule image, ou toutes pour les vignettes. */
 static Bitmap[] looks(Context c,String id,int size,int... filters)throws Exception{
  File photo;float[] q;int turn;
  synchronized(Session.class){
   JSONObject p=find(state(c).getJSONArray("pages"),id);
   photo=raw(c,p.getString("raw"));q=quad(p.getJSONArray("corners"));turn=p.getInt("turn");
  }
  Bitmap source=Scan.read(photo,Math.min(SOURCE,size*2));
  try{
   Bitmap[] out=new Bitmap[filters.length];
   for(int i=0;i<out.length;i++)out[i]=Scan.render(source,q,filters[i],turn,size);
   return out;
  }finally{source.recycle();}
 }
 /** Coins repérés sur la photo d'origine, ou null. */
 static float[] detect(Context c,String id)throws Exception{
  Bitmap b=image(c,id,true,1200);
  try{return Scan.corners(b);}finally{b.recycle();}
 }
 /** Modifie une page. Avec « all », le filtre s'applique à toutes. */
 static synchronized JSONObject change(Context c,JSONObject a)throws Exception{
  JSONObject s=state(c);JSONArray pages=s.getJSONArray("pages");
  JSONObject chosen=find(pages,a.getString("id"));
  List<JSONObject> targets=new ArrayList<>();
  if(a.optBoolean("all"))for(int i=0;i<pages.length();i++)targets.add(pages.getJSONObject(i));else targets.add(chosen);
  int n=0;
  for(JSONObject p:targets){
   Engine.progress="Page "+(++n)+" sur "+targets.size();
   if(a.has("filter"))p.put("filter",Math.max(0,Math.min(Scan.FILTERS-1,a.getInt("filter"))));
   if(a.has("turn"))p.put("turn",((a.getInt("turn")%360)+360)%360);
   if(a.has("corners"))p.put("corners",a.getJSONArray("corners"));
   Bitmap b=Scan.read(raw(c,p.getString("raw")),SOURCE);
   try{render(c,p,b);}finally{b.recycle();}
  }
  save(c,s);return s;
 }
 static synchronized JSONObject order(Context c,JSONArray ids)throws Exception{
  JSONObject s=state(c);JSONArray old=s.getJSONArray("pages"),now=new JSONArray();
  for(int i=0;i<ids.length();i++)now.put(find(old,ids.getString(i)));
  for(int i=0;i<old.length();i++){
   String id=old.getJSONObject(i).getString("id");
   if(!ids.toString().contains(id))done(c,id).delete();
  }
  save(c,s.put("pages",now));return s;
 }
 /** Écrit le PDF, ou ajoute les pages au document « append », puis vide le scan. */
 static synchronized File finish(Context c,JSONObject a)throws Exception{
  JSONObject s=state(c);JSONArray pages=s.getJSONArray("pages");
  if(pages.length()==0)throw new Store.Problem("Aucune page à enregistrer");
  boolean compact=a.optBoolean("compact");
  List<File> images=new ArrayList<>(),temporary=new ArrayList<>();
  File scan=dir(c);
  try{
   for(int i=0;i<pages.length();i++){
    File page=done(c,pages.getJSONObject(i).getString("id"));
    if("id".equals(s.getString("mode"))){
     File second=i+1<pages.length()?done(c,pages.getJSONObject(++i).getString("id")):null;
     page=card(scan,page,second);temporary.add(page);
    }
    if(compact){
     Bitmap b=Scan.read(page,COMPACT);File small=Store.temp(scan);temporary.add(small);
     try{Scan.jpeg(b,small,70);}finally{b.recycle();}
     page=small;
    }
    images.add(page);
   }
   String append=a.optString("append");
   File folder=append.isEmpty()?Store.folder(c,a.optString("folder")):Store.doc(c,append).getParentFile();
   File tmp=Store.temp(folder);
   try{
    Pdf.write(tmp,a.optString("title","Scan"),images);
    int count=Docs.count(tmp);
    if(count!=images.size())throw new IOException("PDF incomplet");
    File target;
    if(append.isEmpty()){target=Store.next(folder,a.optString("title","Scan"));Store.replace(tmp,target);}
    else{target=Store.doc(c,append);Docs.append(target,tmp);}
    clear(c);return target;
   }finally{tmp.delete();}
  }finally{for(File f:temporary)f.delete();}
 }
 /** Recto et verso d'une carte, à leur taille réelle, sur une feuille A4 à 300 ppp. */
 private static File card(File dir,File front,File back)throws IOException{
  Bitmap sheet=Bitmap.createBitmap(2480,3508,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(sheet);canvas.drawColor(Color.WHITE);
  File[] sides={front,back};
  for(int i=0;i<2;i++){
   if(sides[i]==null)continue;
   Bitmap b=Scan.read(sides[i],1600);
   float w=b.getWidth()>=b.getHeight()?1011:638,h=w*b.getHeight()/b.getWidth();
   float x=(2480-w)/2,y=(i==0?1100:2300)-h/2;
   canvas.drawBitmap(b,null,new RectF(x,y,x+w,y+h),new Paint(Paint.FILTER_BITMAP_FLAG));b.recycle();
  }
  File f=Store.temp(dir);
  try{Scan.jpeg(sheet,f,92);}finally{sheet.recycle();}
  return f;
 }
}
