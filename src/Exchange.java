package app.odf.local;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import static android.provider.DocumentsContract.Document.*;
import java.io.*;
import java.util.*;

final class Exchange {
 static File next(File dir,String title){
  String name=title.replaceAll("[^\\p{L}\\p{N} ._()-]","_").trim();
  if(name.length()>52)name=name.substring(0,52);
  if(name.isEmpty())name="Document";
  File f=new File(dir,name+".pdf");
  for(int n=2;f.exists();n++) f=new File(dir,name+" ("+n+").pdf");
  return f;
 }
 static void copy(InputStream input, OutputStream output)throws IOException{
  try(InputStream in=input; OutputStream out=output){
   if(in==null||out==null)throw new IOException("Accès refusé");
   byte[] buf=new byte[65536]; int n;
   while((n=in.read(buf))!=-1)out.write(buf,0,n);
  }
 }
 static String id(File file)throws Exception{
  java.security.MessageDigest md=java.security.MessageDigest.getInstance("SHA-256");
  try(InputStream in=new FileInputStream(file)){
   byte[] b=new byte[65536]; int n;
   while((n=in.read(b))!=-1)md.update(b,0,n);
  }
  return android.util.Base64.encodeToString(md.digest(),2);
 }
 static String sync(ContentResolver r,File folder,Uri tree)throws Exception{
  Map<String,File> local=new LinkedHashMap<>();
  Set<String> remote=new HashSet<>();
  Set<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
  for(File f:folder.listFiles())if(f.getName().endsWith(".pdf"))local.put(id(f),f);
  Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
  int received=0,sent=0;
  try(Cursor c=r.query(children,new String[]{COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME},null,null,null)){
   if(c==null||c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING)||c.getExtras().containsKey(DocumentsContract.EXTRA_ERROR))
    throw new IOException("Dossier indisponible ou en cours de chargement");
   while(c.moveToNext()){
    String name=c.getString(1);
    if(name!=null)names.add(name);
    if(name==null||!name.toLowerCase(Locale.ROOT).endsWith(".pdf"))continue;
    Uri u=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));
    File tmp=File.createTempFile("in-",".part",folder);
    try{
     copy(r.openInputStream(u),new FileOutputStream(tmp));
     try(DataInputStream d=new DataInputStream(new FileInputStream(tmp))){
      if(d.readInt()!=0x25504446)throw new IOException("PDF non reconnu");
     }
     String hash=id(tmp);
     if(remote.add(hash)&&!local.containsKey(hash)){
      if(!tmp.renameTo(next(folder,name.substring(0,name.length()-4))))throw new IOException("Stockage indisponible");
      received++;
     }
    }finally{tmp.delete();}
   }
  }
  for(Map.Entry<String,File> e:local.entrySet())if(!remote.contains(e.getKey())){
   File f=e.getValue();
   String title=f.getName();
   for(int n=2;!names.add(title);n++)title=f.getName().substring(0,f.getName().length()-4)+" ("+n+").pdf";
   Uri dest=DocumentsContract.createDocument(r,DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree)),"application/pdf",title);
   if(dest==null)throw new IOException("Création refusée");
   copy(new FileInputStream(f),r.openOutputStream(dest));
   sent++;
  }
  return received+" reçu(s)  ·  "+sent+" envoyé(s) au fournisseur";
 }
}
