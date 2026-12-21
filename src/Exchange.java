package app.odf.local;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;

final class Exchange {
 static File next(File dir,String title){
  String name=title.replaceAll("[^\\p{L}\\p{N} ._()-]","_").trim();
  if(name.length()>52)name=name.substring(0,52);
  if(name.isEmpty())name="Document";
  File f=new File(dir,name+".pdf");
  for(int n=2;f.exists();n++) f=new File(dir,name+" ("+n+").pdf");
  return f;
 }

 static boolean localImage(Uri uri){
  if(uri==null||!"content".equals(uri.getScheme()))return false;
  String provider=uri.getAuthority();
  return "com.android.externalstorage.documents".equals(provider)
      || "com.android.providers.media.documents".equals(provider)
      || "com.android.providers.downloads.documents".equals(provider);
 }

 static String export(ContentResolver resolver,File file,String name,String mime)throws IOException{
  ContentValues values=new ContentValues();
  values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
  values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
  values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/ODF/");
  values.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri dest=resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),values);
  if(dest==null)throw new IOException("Stockage indisponible");
  boolean done=false;
  try{
   try(InputStream in=new FileInputStream(file); OutputStream out=resolver.openOutputStream(dest)){
    if(out==null)throw new IOException("Écriture impossible");
    byte[] buffer=new byte[65536];int n;
    while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
   }
   values.clear();
   values.put(MediaStore.MediaColumns.IS_PENDING,0);
   if(resolver.update(dest,values,null,null)!=1)throw new IOException("Export incomplet");
   done=true;
   return "Copie enregistrée dans Téléchargements/ODF";
  }finally{
   if(!done)resolver.delete(dest,null,null);
  }
 }
}
