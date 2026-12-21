package app.off.local;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Écrit un PDF A4 en y plaçant les fichiers JPEG tels quels. PdfDocument d'Android recode chaque
 * image sans perte : fichiers bien plus lourds et toutes les pages en mémoire. Ici, une page
 * n'occupe que le tampon de copie. Aucune dépendance Android, testable avec un JDK seul.
 */
final class Pdf {
 private static final int MARGIN=8;
 private final CountingStream out;
 private final List<Long> offsets=new ArrayList<>();

 private Pdf(OutputStream o){out=new CountingStream(o);}

 static void write(File target,String title,List<File> jpegs)throws IOException{
  if(jpegs.isEmpty())throw new IOException("Aucune page");
  try(FileOutputStream file=new FileOutputStream(target)){
   Pdf pdf=new Pdf(new BufferedOutputStream(file,65536));
   pdf.document(title,jpegs);
   pdf.out.flush();
   file.getFD().sync();
  }
 }

 private void document(String title,List<File> jpegs)throws IOException{
  text("%PDF-1.4\n%");out.write(new byte[]{(byte)0xe2,(byte)0xe3,(byte)0xcf,(byte)0xd3,'\n'});
  // 1 catalogue, 2 pages, 3 informations, puis 3 objets par page : page, contenu, image
  begin(1);text("<</Type/Catalog/Pages 2 0 R>>\nendobj\n");
  StringBuilder kids=new StringBuilder();
  for(int i=0;i<jpegs.size();i++)kids.append(4+i*3).append(" 0 R ");
  begin(2);text("<</Type/Pages/Count "+jpegs.size()+"/Kids["+kids+"]>>\nendobj\n");
  begin(3);text("<</Title<"+hex(title)+">/Producer(OFF)>>\nendobj\n");
  for(int i=0;i<jpegs.size();i++)page(4+i*3,jpegs.get(i));
  long xref=out.count;
  text("xref\n0 "+(offsets.size()+1)+"\n0000000000 65535 f \n");
  for(long at:offsets)text(String.format(Locale.ROOT,"%010d 00000 n \n",at));
  text("trailer\n<</Size "+(offsets.size()+1)+"/Root 1 0 R/Info 3 0 R>>\nstartxref\n"+xref+"\n%%EOF\n");
 }

 private void page(int id,File jpeg)throws IOException{
  int[] size=size(jpeg);
  int w=size[0]>size[1]?842:595,h=w==842?595:842;
  double scale=Math.min((w-2.0*MARGIN)/size[0],(h-2.0*MARGIN)/size[1]);
  double iw=size[0]*scale,ih=size[1]*scale;
  String draw=String.format(Locale.ROOT,"q %.3f 0 0 %.3f %.3f %.3f cm /I Do Q",iw,ih,(w-iw)/2,(h-ih)/2);
  begin(id);
  text("<</Type/Page/Parent 2 0 R/MediaBox[0 0 "+w+" "+h+"]/Contents "+(id+1)+" 0 R"
      +"/Resources<</XObject<</I "+(id+2)+" 0 R>>>>>>\nendobj\n");
  begin(id+1);
  text("<</Length "+draw.length()+">>\nstream\n"+draw+"\nendstream\nendobj\n");
  begin(id+2);
  text("<</Type/XObject/Subtype/Image/Width "+size[0]+"/Height "+size[1]
      +"/ColorSpace/"+(size[2]==1?"DeviceGray":"DeviceRGB")
      +"/BitsPerComponent 8/Filter/DCTDecode/Length "+jpeg.length()+">>\nstream\n");
  try(InputStream in=new FileInputStream(jpeg)){
   byte[] buffer=new byte[65536];int n;
   while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
  }
  text("\nendstream\nendobj\n");
 }

 /** Largeur, hauteur et nombre de composantes, lus dans l'en-tête JPEG. */
 static int[] size(File jpeg)throws IOException{
  try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(jpeg)))){
   if(in.readUnsignedShort()!=0xffd8)throw new IOException("JPEG attendu");
   while(true){
    if(in.readUnsignedByte()!=0xff)throw new IOException("JPEG invalide");
    int marker;
    do marker=in.readUnsignedByte();while(marker==0xff);
    int length=in.readUnsignedShort()-2;
    boolean frame=marker>=0xc0&&marker<=0xcf&&marker!=0xc4&&marker!=0xc8&&marker!=0xcc;
    if(frame){
     in.readUnsignedByte();
     int h=in.readUnsignedShort(),w=in.readUnsignedShort(),parts=in.readUnsignedByte();
     if(w==0||h==0||(parts!=1&&parts!=3))throw new IOException("JPEG non pris en charge");
     return new int[]{w,h,parts};
    }
    if(length<0||marker==0xda)throw new IOException("JPEG invalide");
    in.readFully(new byte[length]);
   }
  }
 }

 private void begin(int id)throws IOException{
  if(id!=offsets.size()+1)throw new IllegalStateException();
  offsets.add(out.count);text(id+" 0 obj\n");
 }
 private void text(String s)throws IOException{out.write(s.getBytes(StandardCharsets.ISO_8859_1));}
 private static String hex(String s){
  StringBuilder b=new StringBuilder("FEFF");
  for(char c:s.toCharArray())b.append(String.format(Locale.ROOT,"%04X",(int)c));
  return b.toString();
 }

 private static final class CountingStream extends FilterOutputStream {
  long count;
  CountingStream(OutputStream o){super(o);}
  @Override public void write(int b)throws IOException{out.write(b);count++;}
  @Override public void write(byte[] b,int from,int n)throws IOException{out.write(b,from,n);count+=n;}
 }
}
