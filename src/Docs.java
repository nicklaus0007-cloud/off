package app.off.local;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.text.*;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.*;
import com.tom_roush.pdfbox.pdmodel.font.*;
import com.tom_roush.pdfbox.pdmodel.graphics.image.*;
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode;
import com.tom_roush.pdfbox.text.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Opérations sur les PDF. Chaque écriture passe par un fichier temporaire, puis remplace l'original. */
final class Docs {
 private static final Object RENDER=new Object();
 interface Edit{void run(PDDocument d)throws Exception;}

 static PDDocument open(File f)throws IOException{
  try{return PDDocument.load(f,MemoryUsageSetting.setupTempFileOnly());}
  catch(InvalidPasswordException e){throw new Store.Problem("Ce PDF est protégé. Retire d'abord son mot de passe.");}
 }
 private static void store(PDDocument d,File target)throws IOException{
  File tmp=Store.temp(target.getParentFile());
  try{d.save(tmp);Store.replace(tmp,target);}finally{tmp.delete();}
 }
 static void edit(File f,Edit change)throws Exception{
  try(PDDocument d=open(f)){change.run(d);store(d,f);}
 }
 static boolean locked(File f)throws IOException{
  try(PDDocument d=PDDocument.load(f,MemoryUsageSetting.setupTempFileOnly())){return false;}
  catch(InvalidPasswordException e){return true;}
 }

 // Affichage
 interface Drawn<T>{T run(PdfRenderer r)throws Exception;}
 static <T> T render(File f,Drawn<T> job)throws Exception{
  synchronized(RENDER){
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer r=new PdfRenderer(fd)){return job.run(r);}
   catch(SecurityException e){throw new Store.Problem("Ce PDF est protégé. Retire d'abord son mot de passe.");}
  }
 }
 static int count(File f)throws Exception{return render(f,PdfRenderer::getPageCount);}
 static Bitmap page(PdfRenderer r,int i,int size){
  try(PdfRenderer.Page p=r.openPage(i)){
   float scale=(float)size/Math.max(p.getWidth(),p.getHeight());
   Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(p.getWidth()*scale)),Math.max(1,Math.round(p.getHeight()*scale)),Bitmap.Config.ARGB_8888);
   b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return b;
  }
 }
 static Bitmap page(File f,int i,int size)throws Exception{return render(f,r->page(r,i,size));}

 // Pages
 static void append(File target,File extra)throws Exception{
  try(PDDocument d=open(target);PDDocument more=open(extra)){
   new PDFMergerUtility().appendDocument(d,more);store(d,target);
  }
  Store.text(target).delete();
 }
 static File merge(File folder,String title,List<File> docs)throws Exception{
  if(docs.size()<2)throw new Store.Problem("Choisis au moins deux documents");
  File target=Store.next(folder,title);
  List<PDDocument> open=new ArrayList<>();
  try(PDDocument all=new PDDocument()){
   for(File f:docs){PDDocument d=open(f);open.add(d);new PDFMergerUtility().appendDocument(all,d);}
   store(all,target);
  }finally{for(PDDocument d:open)d.close();}
  return target;
 }
 /** Reconstruit le document avec les pages données, dans l'ordre : [{i, turn}]. */
 static void arrange(File source,File target,JSONArray pages)throws Exception{
  if(pages.length()==0)throw new Store.Problem("Garde au moins une page");
  try(PDDocument from=open(source);PDDocument to=new PDDocument()){
   for(int n=0;n<pages.length();n++){
    JSONObject p=pages.getJSONObject(n);
    PDPage old=from.getPage(p.getInt("i")),page=to.importPage(old);
    page.setResources(old.getResources());page.setMediaBox(old.getMediaBox());page.setCropBox(old.getCropBox());
    page.setRotation(((old.getRotation()+p.optInt("turn"))%360+360)%360);
   }
   store(to,target);
  }
  Store.text(target).delete();
 }
 /** « 1-3, 5 » donne les pages 0, 1, 2 et 4. */
 static JSONArray range(String s,int count)throws Exception{
  JSONArray out=new JSONArray();
  for(String part:s.split("[,;]")){
   part=part.replace(" ","");if(part.isEmpty())continue;
   if(!part.matches("\\d{1,5}(-\\d{1,5})?"))throw new Store.Problem("Écris les pages ainsi : 1-3, 5");
   String[] ends=part.split("-");int a=Integer.parseInt(ends[0]),b=Integer.parseInt(ends[ends.length-1]);
   if(a<1||b>count||a>b)throw new Store.Problem("Ce document a "+count+" page(s)");
   for(int i=a;i<=b;i++)out.put(new JSONObject().put("i",i-1));
  }
  if(out.length()==0)throw new Store.Problem("Écris les pages ainsi : 1-3, 5");
  return out;
 }

 // Protection
 static File protect(File f,String password)throws Exception{
  if(password.length()<4)throw new Store.Problem("Le mot de passe doit avoir au moins 4 caractères");
  File target=Store.next(f.getParentFile(),Store.title(f)+" protégé");
  try(PDDocument d=open(f)){
   StandardProtectionPolicy policy=new StandardProtectionPolicy(password,password,new AccessPermission());
   policy.setEncryptionKeyLength(256);d.protect(policy);store(d,target);
  }
  return target;
 }
 static void unlock(File f,String password)throws Exception{
  try(PDDocument d=PDDocument.load(f,password,MemoryUsageSetting.setupTempFileOnly())){
   d.setAllSecurityToBeRemoved(true);store(d,f);
  }catch(InvalidPasswordException e){throw new Store.Problem("Mot de passe incorrect");}
 }

 // Dessin sur une page, dans le sens où elle est affichée
 private static float[] shown(PDPage p){
  PDRectangle box=p.getCropBox();boolean turned=p.getRotation()%180!=0;
  return turned?new float[]{box.getHeight(),box.getWidth()}:new float[]{box.getWidth(),box.getHeight()};
 }
 private static PDPageContentStream over(PDDocument d,PDPage p)throws IOException{
  PDPageContentStream cs=new PDPageContentStream(d,p,PDPageContentStream.AppendMode.APPEND,true,true);
  PDRectangle b=p.getCropBox();float w=b.getWidth(),h=b.getHeight(),x=b.getLowerLeftX(),y=b.getLowerLeftY();
  com.tom_roush.pdfbox.util.Matrix m;
  switch(((p.getRotation()%360)+360)%360){
   case 90:m=new com.tom_roush.pdfbox.util.Matrix(0,1,-1,0,x+w,y);break;
   case 180:m=new com.tom_roush.pdfbox.util.Matrix(-1,0,0,-1,x+w,y+h);break;
   case 270:m=new com.tom_roush.pdfbox.util.Matrix(0,-1,1,0,x,y+h);break;
   default:m=new com.tom_roush.pdfbox.util.Matrix(1,0,0,1,x,y);
  }
  cs.transform(m);return cs;
 }
 static void overlay(File f,int index,Bitmap layer)throws Exception{
  edit(f,d->{
   PDPage p=d.getPage(index);float[] s=shown(p);
   PDImageXObject image=LosslessFactory.createFromImage(d,layer);
   try(PDPageContentStream cs=over(d,p)){cs.drawImage(image,0,0,s[0],s[1]);}
  });
 }
 static void watermark(File f,String text)throws Exception{
  if(text.trim().isEmpty())throw new Store.Problem("Écris le texte du filigrane");
  edit(f,d->{
   Map<String,PDImageXObject> layers=new HashMap<>();
   for(PDPage p:d.getPages()){
    float[] s=shown(p);String key=Math.round(s[0])+"x"+Math.round(s[1]);
    PDImageXObject image=layers.get(key);
    if(image==null){
     float k=1000/Math.max(s[0],s[1]);
     Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(s[0]*k)),Math.max(1,Math.round(s[1]*k)),Bitmap.Config.ARGB_8888);
     Canvas c=new Canvas(b);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
     paint.setColor(0x38506070);paint.setTextSize(44);paint.setTypeface(Typeface.DEFAULT_BOLD);
     c.rotate(-35,b.getWidth()/2f,b.getHeight()/2f);
     float step=paint.measureText(text)+120;
     for(int row=-8;row<14;row++)for(float x=-1000+(row%2)*step/2;x<2000;x+=step)c.drawText(text,x,row*150,paint);
     image=LosslessFactory.createFromImage(d,b);b.recycle();layers.put(key,image);
    }
    try(PDPageContentStream cs=over(d,p)){cs.drawImage(image,0,0,s[0],s[1]);}
   }
  });
 }

 // Réécriture en images
 private static File images(File f,String suffix,int perSheet,int size,int quality)throws Exception{
  File folder=f.getParentFile();List<File> pages=new ArrayList<>();
  File tmp=Store.temp(folder);
  try{
   render(f,r->{
    int n=r.getPageCount();
    for(int i=0;i<n;i+=perSheet){
     Engine.progress="Page "+(i+1)+" sur "+n;
     Bitmap b;
     if(perSheet==1)b=page(r,i,size);
     else{
      boolean two=perSheet==2;int w=two?size:Math.round(size/1.414f),h=two?Math.round(size/1.414f):size;
      b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.WHITE);
      int rows=two?1:2;float cw=w/2f,ch=(float)h/rows,gap=size/70f;
      for(int k=0;k<perSheet&&i+k<n;k++){
       Bitmap one=page(r,i+k,Math.round(Math.max(cw,ch)));
       float z=Math.min((cw-2*gap)/one.getWidth(),(ch-2*gap)/one.getHeight()),ow=one.getWidth()*z,oh=one.getHeight()*z;
       float x=(k%2)*cw+(cw-ow)/2,y=(k/2)*ch+(ch-oh)/2;
       c.drawBitmap(one,null,new RectF(x,y,x+ow,y+oh),new Paint(Paint.FILTER_BITMAP_FLAG));one.recycle();
      }
     }
     File j=Store.temp(folder);pages.add(j);
     try{Scan.jpeg(b,j,quality);}finally{b.recycle();}
    }
    return null;
   });
   Pdf.write(tmp,Store.title(f)+suffix,pages);
   if(suffix.equals(" compact")&&tmp.length()>=f.length())throw new Store.Problem("Ce PDF est déjà aussi léger que possible");
   File target=Store.next(folder,Store.title(f)+suffix);Store.replace(tmp,target);return target;
  }finally{tmp.delete();for(File p:pages)p.delete();}
 }
 static File compress(File f)throws Exception{return images(f," compact",1,Session.COMPACT,62);}
 static File sheet(File f,int per)throws Exception{return images(f," planche",per==4?4:2,2480,88);}

 // Texte
 static final class Words extends PDFTextStripper{
  final List<Office.Page> pages=new ArrayList<>();
  Words()throws IOException{super();setSortByPosition(true);}
  @Override protected void startPage(PDPage p){
   float[] s=shown(p);pages.add(new Office.Page(s[0],s[1]));
  }
  @Override protected void writeString(String text,List<TextPosition> at)throws IOException{
   if(!text.trim().isEmpty()&&!at.isEmpty()){
    TextPosition a=at.get(0),z=at.get(at.size()-1);
    pages.get(pages.size()-1).words.add(new Office.Word(text.trim(),a.getXDirAdj(),a.getYDirAdj(),
     z.getXDirAdj()+z.getWidthDirAdj()-a.getXDirAdj(),Math.max(4,Math.abs(a.getYScale()))));
   }
   super.writeString(text,at);
  }
 }
 /** Mots et positions. Les pages sans texte passent d'abord par la reconnaissance, qui y ajoute un texte invisible. */
 static List<Office.Page> words(Context c,File f)throws Exception{
  try(PDDocument d=open(f)){
   List<Integer> blank=new ArrayList<>();
   for(int i=1;i<=d.getNumberOfPages();i++){
    PDFTextStripper s=new PDFTextStripper();s.setStartPage(i);s.setEndPage(i);
    if(s.getText(d).trim().length()<3)blank.add(i-1);
   }
   if(!blank.isEmpty()){
    try(Ocr ocr=new Ocr(c)){
     int n=0;
     for(int i:blank){
      Engine.progress="Lecture de la page "+(++n)+" sur "+blank.size();
      Bitmap b=page(f,i,2480);
      try{layer(d,d.getPage(i),b,ocr.read(b));}finally{b.recycle();}
     }
    }
    store(d,f);
   }
   Words w=new Words();String text=w.getText(d).trim();
   Store.write(Store.text(f),text);
   return w.pages;
  }
 }
 private static void layer(PDDocument d,PDPage p,Bitmap b,List<Office.Word> words)throws IOException{
  float[] s=shown(p);float kx=s[0]/b.getWidth(),ky=s[1]/b.getHeight();
  PDFont font=PDType1Font.HELVETICA;
  try(PDPageContentStream cs=over(d,p)){
   cs.beginText();cs.setRenderingMode(RenderingMode.NEITHER);
   for(Office.Word w:words){
    String t=encodable(font,w.text);if(t.isEmpty())continue;
    float size=Math.max(2,w.h*ky),width=font.getStringWidth(t)/1000*size;
    if(width<=0)continue;
    cs.setFont(font,size);
    cs.setTextMatrix(new com.tom_roush.pdfbox.util.Matrix(w.w*kx/width,0,0,1,w.x*kx,s[1]-w.y*ky));
    cs.showText(t);
   }
   cs.endText();
  }
 }
 private static String encodable(PDFont font,String s){
  StringBuilder b=new StringBuilder();
  for(char ch:s.replace('’','\'').toCharArray()){
   try{font.encode(String.valueOf(ch));b.append(ch);}catch(Exception e){/* caractère absent de la police */}
  }
  return b.toString();
 }

 // Bureautique vers PDF : texte et tableaux, mise en page simplifiée
 static File fromOffice(File source,File folder,String title)throws Exception{
  List<Office.Block> blocks=Office.read(source);
  if(blocks.isEmpty())throw new Store.Problem("Aucun texte trouvé dans ce fichier");
  File target=Store.next(folder,title),tmp=Store.temp(folder);
  android.graphics.pdf.PdfDocument out=new android.graphics.pdf.PdfDocument();
  try{
   int margin=48,w=595,h=842,n=1;float y=margin;
   android.graphics.pdf.PdfDocument.Page page=out.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(w,h,n).create());
   for(Office.Block b:blocks){
    int cols=Math.max(1,b.cells.size());float cw=(w-2f*margin)/cols;
    TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setTextSize(cols>6?7:b.size);
    if(b.bold)paint.setTypeface(Typeface.DEFAULT_BOLD);
    List<StaticLayout> cells=new ArrayList<>();int lines=0;
    for(String t:b.cells){
     StaticLayout l=StaticLayout.Builder.obtain(t,0,t.length(),paint,Math.max(10,(int)cw-(b.table?8:0))).build();
     cells.add(l);lines=Math.max(lines,l.getLineCount());
    }
    // Un long paragraphe peut couvrir plusieurs pages : il est dessiné ligne par ligne
    boolean fresh=b.breakBefore;
    for(int line=0;line<Math.max(1,lines);line++){
     float lh=paint.getFontSpacing()+(b.table&&line==0?4:0);
     if(fresh&&y>margin||y+lh>h-margin){
      out.finishPage(page);y=margin;
      page=out.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(w,h,++n).create());
     }
     fresh=false;
     Canvas c=page.getCanvas();
     for(int k=0;k<cells.size();k++){
      StaticLayout l=cells.get(k);if(line>=l.getLineCount())continue;
      String t=l.getText().subSequence(l.getLineStart(line),l.getLineEnd(line)).toString().replace("\n","");
      c.drawText(t,margin+k*cw+(b.table?4:0),y+lh-paint.descent(),paint);
     }
     if(b.table){
      Paint rule=new Paint();rule.setColor(0xffb8c2cc);rule.setStrokeWidth(.5f);
      if(line==0)c.drawLine(margin,y,w-margin,y,rule);
      for(int k=0;k<=cols;k++)c.drawLine(margin+k*cw,y,margin+k*cw,y+lh,rule);
      if(line>=lines-1)c.drawLine(margin,y+lh,w-margin,y+lh,rule);
     }
     y+=lh;
    }
    if(!b.table)y+=b.size*.5f;
   }
   out.finishPage(page);
   try(FileOutputStream o=new FileOutputStream(tmp)){out.writeTo(o);}
   Store.replace(tmp,target);return target;
  }finally{out.close();tmp.delete();}
 }
}
