package app.off.local;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Usage : PdfTest DOSSIER. Crée des JPEG et le PDF que l'intégration continue contrôle ensuite. */
public class PdfTest {
 static File image(File dir,String name,int w,int h,int type)throws IOException{
  BufferedImage b=new BufferedImage(w,h,type);Graphics2D g=b.createGraphics();
  // Cas difficile : table claire avec un reflet, sol sombre en bas, feuille un peu tournée
  g.setPaint(new RadialGradientPaint(w/2f,0,h*.8f,new float[]{0,1},new Color[]{new Color(212,212,206),new Color(150,150,146)}));g.fillRect(0,0,w,h);
  g.setColor(new Color(24,20,18));g.fillRect(0,h*24/25,w,h/25+1);
  g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.rotate(.05,w/2.,h/2.);
  g.setColor(new Color(240,240,236));g.fillRect(w/8,h/8,w*3/4,h*3/4);
  g.setColor(Color.BLACK);g.setFont(new Font("SansSerif",Font.PLAIN,w/22));
  for(int i=0;i<12;i++)g.drawString("Ligne "+(i+1)+" du document",w/6,h/5+i*h/20);
  g.dispose();File f=new File(dir,name);
  if(!ImageIO.write(b,"jpg",f))throw new IOException(name);
  return f;
 }
 static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
 public static void main(String[] a)throws Exception{
  File dir=new File(a[0]);
  File portrait=image(dir,"feuille.jpg",1500,2100,BufferedImage.TYPE_INT_RGB);
  File paysage=image(dir,"paysage.jpg",1800,1200,BufferedImage.TYPE_INT_RGB);
  File gris=image(dir,"gris.jpg",700,900,BufferedImage.TYPE_BYTE_GRAY);
  check(Arrays.equals(Pdf.size(portrait),new int[]{1500,2100,3}),"taille couleur");
  check(Arrays.equals(Pdf.size(gris),new int[]{700,900,1}),"taille gris");
  File pdf=new File(dir,"essai.pdf");
  Pdf.write(pdf,"Reçu été (1)",Arrays.asList(portrait,paysage,gris));
  long images=portrait.length()+paysage.length()+gris.length();
  check(pdf.length()-images<4096,"surcoût du PDF");
  File faux=new File(dir,"faux.jpg");
  try(FileWriter w=new FileWriter(faux)){w.write("pas un JPEG");}
  for(java.util.List<File> bad:Arrays.asList(Arrays.asList(faux),Collections.<File>emptyList())){
   boolean refused=false;
   try{Pdf.write(new File(dir,"refus.pdf"),"x",bad);}catch(IOException e){refused=true;}
   check(refused,"entrée invalide acceptée");
  }
  System.out.println("PDF : 3 pages, "+pdf.length()+" octets");
 }
}
