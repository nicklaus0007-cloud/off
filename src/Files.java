package app.off.local;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.List;

/** Prête un document ou une conversion en lecture seule à l'application choisie par l'utilisateur. */
public class Files extends ContentProvider {
 static String mime(File f){
  String n=f.getName();
  switch(n.substring(n.lastIndexOf('.')+1)){
   case "jpg":return "image/jpeg";
   case "txt":return "text/plain";
   case "docx":return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
   case "xlsx":return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
   case "pptx":return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
   default:return "application/pdf";
  }
 }
 static Uri uri(File pdf){
  return new Uri.Builder().scheme("content").authority("app.off.local.files")
   // Les conversions sont dans le cache, sous « .export »
   .appendPath(pdf.getParentFile().getName()).appendPath(pdf.getName()).build();
 }
 private File file(Uri u)throws FileNotFoundException{
  List<String> path=u.getPathSegments();
  boolean export=path.size()==2&&path.get(0).equals(".export");
  if(path.size()!=2||!export&&path.get(0).startsWith(".")||!export&&!path.get(1).endsWith(".pdf"))throw new FileNotFoundException();
  try{
   File root=(export?getContext().getCacheDir():getContext().getNoBackupFilesDir()).getCanonicalFile();
   File f=new File(new File(root,path.get(0)),path.get(1)).getCanonicalFile();
   File folder=f.getParentFile();
   if(folder==null||!root.equals(folder.getParentFile())||!f.isFile())throw new FileNotFoundException();
   return f;
  }catch(FileNotFoundException e){throw e;}
  catch(IOException e){throw new FileNotFoundException();}
 }
 public boolean onCreate(){return true;}
 public String getType(Uri u){return mime(new File(String.valueOf(u.getLastPathSegment())));}
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
  if(!"r".equals(mode))throw new FileNotFoundException("Lecture seule");
  return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){
  String[] columns=p==null?new String[]{"_display_name","_size"}:p;
  MatrixCursor c=new MatrixCursor(columns);
  try{
   File f=file(u);Object[] row=new Object[columns.length];
   for(int i=0;i<row.length;i++){
    if("_display_name".equals(columns[i]))row[i]=f.getName();
    if("_size".equals(columns[i]))row[i]=f.length();
   }
   c.addRow(row);
  }catch(FileNotFoundException ignored){}
  return c;
 }
 public Uri insert(Uri u,ContentValues v){return null;}
 public int delete(Uri u,String s,String[] a){return 0;}
 public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
}
