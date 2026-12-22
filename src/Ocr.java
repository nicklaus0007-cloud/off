package app.off.local;

import android.content.Context;
import android.graphics.*;
import com.googlecode.tesseract.android.*;
import java.io.*;
import java.util.*;

/** Reconnaissance de texte sur le téléphone, en français et en anglais. */
final class Ocr implements Closeable {
 private final TessBaseAPI tess=new TessBaseAPI();
 Ocr(Context c)throws IOException{
  File base=Store.hidden(c,".ocr"),data=new File(base,"tessdata");data.mkdirs();
  for(String lang:new String[]{"fra","eng"}){
   File f=new File(data,lang+".traineddata");
   if(f.length()>0)continue;
   File tmp=Store.temp(data);
   try(InputStream in=c.getAssets().open("tessdata/"+lang+".traineddata")){Store.copy(in,tmp);Store.replace(tmp,f);}
   finally{tmp.delete();}
  }
  if(!tess.init(base.getAbsolutePath(),"fra+eng")){tess.recycle();throw new IOException("Reconnaissance indisponible");}
 }
 /** Mots avec leur position en pixels. y désigne le bas de la ligne. */
 List<Office.Word> read(Bitmap b){
  List<Office.Word> words=new ArrayList<>();
  tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
  tess.setImage(b);
  if(tess.getUTF8Text()==null)return words;
  ResultIterator it=tess.getResultIterator();
  if(it==null)return words;
  int word=TessBaseAPI.PageIteratorLevel.RIL_WORD,line=TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
  it.begin();
  do{
   String t=it.getUTF8Text(word);
   if(t==null||t.trim().isEmpty()||it.confidence(word)<30)continue;
   Rect w=it.getBoundingRect(word),l=it.getBoundingRect(line);
   words.add(new Office.Word(t.trim(),w.left,l.bottom-l.height()*.2f,w.width(),Math.max(6,l.height()*.8f)));
  }while(it.next(word));
  it.delete();tess.clear();
  return words;
 }
 public void close(){tess.recycle();}
}
