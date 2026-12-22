package app.off.local;

import java.io.*;
import java.util.*;

/** Usage : OfficeTest DOSSIER. Écrit Word, Excel et PowerPoint, puis les relit. Python les contrôle ensuite. */
public class OfficeTest {
 private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
 private static void line(Office.Page p,float y,float size,Object... cells){
  for(int i=0;i<cells.length;i+=2){
   float x=(Float)cells[i];
   for(String w:((String)cells[i+1]).split(" ")){float width=w.length()*size*.5f;p.words.add(new Office.Word(w,x,y,width,size));x+=width+size*.3f;}
  }
 }
 private static String all(List<Office.Block> blocks){StringBuilder b=new StringBuilder();for(Office.Block k:blocks)b.append(k.cells).append('\n');return b.toString();}
 public static void main(String[] a)throws Exception{
  File dir=new File(a[0]);
  Office.Page one=new Office.Page(595,842),two=new Office.Page(595,842);
  line(one,80,22,60f,"Facture n° 12 <test> & Cie");
  line(one,140,11,60f,"Produit",300f,"Quantité",450f,"Prix");
  line(one,160,11,60f,"Chêne massif",300f,"3",450f,"1 249,50");
  line(one,180,11,60f,"Colle",300f,"12",450f,"8,90");
  line(two,80,11,60f,"Deuxième page été");
  List<Office.Page> pages=Arrays.asList(one,two);
  List<List<String>> table=Office.table(one);
  check(table.get(2).equals(Arrays.asList("Chêne massif","3","1 249,50")),"colonnes : "+table);
  check("1249.50".equals(Office.number("1 249,50"))&&Office.number("0612345678")==null&&Office.number("12/03/2026")==null,"nombres");
  check(Office.column(0).equals("A")&&Office.column(27).equals("AB"),"nom de colonne");
  File docx=new File(dir,"essai.docx"),xlsx=new File(dir,"essai.xlsx"),pptx=new File(dir,"essai.pptx");
  Office.docx(docx,pages);Office.xlsx(xlsx,pages);
  Office.pptx(pptx,Arrays.asList(new File(dir,"feuille.jpg"),new File(dir,"paysage.jpg")));
  check(all(Office.read(docx)).contains("Facture n° 12 <test> & Cie"),"relecture Word");
  check(all(Office.read(docx)).contains("[Chêne massif    3    1 249,50]\n[Colle    12    8,90]"),"tableau Word : "+all(Office.read(docx)));
  String sheet=all(Office.read(xlsx));
  check(sheet.contains("[Chêne massif, 3, 1249,50]"),"relecture Excel : "+sheet);
  Office.read(pptx);
  boolean refused=false;
  try{Office.read(new File(dir,"feuille.jpg"));}catch(IOException e){refused=true;}
  check(refused,"image acceptée comme document");
  System.out.println("Word, Excel et PowerPoint : écriture et relecture réussies");
 }
}
