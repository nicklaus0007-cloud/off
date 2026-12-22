package app.off.local;

import android.content.Context;
import java.io.*;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** Emplacements et noms. Un document est désigné par « dossier/titre.pdf ». */
final class Store {
 static final String DEFAULT="Mes scans";
 private static final String NAME="[\\p{L}\\p{N} _()'’-]{1,48}";
 static File root(Context c){return c.getNoBackupFilesDir();}
 static File hidden(Context c,String name){File f=new File(root(c),name);f.mkdirs();return f;}
 static File exports(Context c){File f=new File(c.getCacheDir(),".export");f.mkdirs();return f;}

 static String clean(String s){
  String t=s.replaceAll("[^\\p{L}\\p{N} _()'’-]"," ").replaceAll(" +"," ").trim();
  if(t.length()>48)t=t.substring(0,48).trim();
  return t.isEmpty()?"Document":t;
 }
 static String check(String s){
  s=s==null?"":s.trim();
  if(!s.matches(NAME))throw new Problem("Nom invalide. Utilise 1 à 48 lettres, chiffres, espaces, apostrophes, tirets ou parenthèses.");
  return s;
 }
 static File folder(Context c,String name){
  File f=new File(root(c),check(name==null||name.isEmpty()?DEFAULT:name));
  if(!f.isDirectory()&&!f.mkdir())throw new Problem("Création du dossier impossible");
  return f;
 }
 static File doc(Context c,String id){
  int cut=id.indexOf('/');
  if(cut<1||id.indexOf('/',cut+1)>=0||id.contains("..")||!id.endsWith(".pdf")||id.startsWith("."))throw new Problem("Document introuvable");
  File f=new File(new File(root(c),id.substring(0,cut)),id.substring(cut+1));
  if(!f.isFile())throw new Problem("Document introuvable");
  return f;
 }
 static String id(File f){return f.getParentFile().getName()+"/"+f.getName();}
 static String title(File f){String n=f.getName();int dot=n.lastIndexOf('.');return dot<1?n:n.substring(0,dot);}
 static File next(File folder,String title){
  title=clean(title);
  File f=new File(folder,title+".pdf");
  for(int i=2;f.exists();i++)f=new File(folder,title+" ("+i+").pdf");
  return f;
 }
 /** Texte reconnu, gardé à côté du document pour la recherche. */
 static File text(File doc){return new File(doc.getParentFile(),doc.getName()+".txt");}
 static File temp(File near)throws IOException{return File.createTempFile("off",".part",near);}
 static void replace(File from,File to)throws IOException{
  java.nio.file.Files.move(from.toPath(),to.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
 }
 static void erase(File f){
  File[] inside=f.listFiles();
  if(inside!=null)for(File x:inside)erase(x);
  f.delete();
 }
 static File[] list(File dir,String ext){
  File[] files=dir.listFiles(f->f.isFile()&&f.getName().endsWith(ext));
  if(files==null)return new File[0];
  Arrays.sort(files);return files;
 }
 static void write(File f,String s)throws IOException{
  File tmp=temp(f.getParentFile());
  try{
   try(FileOutputStream o=new FileOutputStream(tmp)){o.write(s.getBytes("UTF-8"));o.getFD().sync();}
   replace(tmp,f);
  }finally{tmp.delete();}
 }
 static String read(File f)throws IOException{
  return f.isFile()?new String(java.nio.file.Files.readAllBytes(f.toPath()),"UTF-8"):"";
 }
 static void copy(InputStream in,File to)throws IOException{
  try(FileOutputStream o=new FileOutputStream(to)){
   byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)o.write(b,0,n);
  }
 }
 /** Message destiné à l'utilisateur. */
 static final class Problem extends RuntimeException{Problem(String m){super(m);}}
}
