package app.off.local;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

/** Lecture et écriture des fichiers Word, Excel et PowerPoint. Sans dépendance Android, testable avec un JDK. */
final class Office {
 static final class Word{
  final String text;final float x,y,w,h;
  /** x : gauche, y : ligne de base depuis le haut, h : taille du texte. */
  Word(String text,float x,float y,float w,float h){this.text=text;this.x=x;this.y=y;this.w=w;this.h=h;}
 }
 static final class Page{
  final float w,h;final List<Word> words=new ArrayList<>();
  Page(float w,float h){this.w=w;this.h=h;}
 }
 static final class Block{
  final List<String> cells;final float size;final boolean bold,table,breakBefore;
  Block(List<String> cells,float size,boolean bold,boolean table,boolean breakBefore){
   this.cells=cells;this.size=size;this.bold=bold;this.table=table;this.breakBefore=breakBefore;
  }
 }

 static List<List<Word>> lines(Page p){
  List<Word> sorted=new ArrayList<>(p.words);
  sorted.sort((a,b)->Float.compare(a.y,b.y));
  List<List<Word>> lines=new ArrayList<>();
  for(Word w:sorted){
   List<Word> last=lines.isEmpty()?null:lines.get(lines.size()-1);
   if(last!=null&&Math.abs(last.get(0).y-w.y)<.5f*Math.max(last.get(0).h,w.h))last.add(w);
   else lines.add(new ArrayList<>(Collections.singletonList(w)));
  }
  for(List<Word> l:lines)l.sort((a,b)->Float.compare(a.x,b.x));
  return lines;
 }
 private static String join(List<Word> l){
  StringBuilder b=new StringBuilder();
  for(Word w:l)b.append(b.length()==0?"":" ").append(w.text);
  return b.toString();
 }
 /** Un grand espace sépare deux cellules d'un tableau. */
 private static boolean gap(Word a,Word b){return b.x-(a.x+a.w)>1.2f*Math.max(a.h,b.h);}
 private static float height(List<Word> l){
  float[] h=new float[l.size()];for(int i=0;i<h.length;i++)h[i]=l.get(i).h;
  Arrays.sort(h);return h[h.length/2];
 }
 /** Lignes découpées en cellules, alignées sur les colonnes repérées dans toute la page. */
 static List<List<String>> table(Page p){
  List<List<Word>> cells=new ArrayList<>();List<Integer> row=new ArrayList<>();
  int n=0;
  for(List<Word> line:lines(p)){
   List<Word> cell=null;Word before=null;
   for(Word w:line){
    if(before==null||gap(before,w)){cell=new ArrayList<>();cells.add(cell);row.add(n);}
    cell.add(w);before=w;
   }
   n++;
  }
  int[] perRow=new int[n];for(int r:row)perRow[r]++;
  // Les colonnes viennent des lignes à plusieurs cellules : un titre large ne doit pas les fusionner
  List<Integer> order=new ArrayList<>();for(int i=0;i<cells.size();i++)if(perRow[row.get(i)]>1)order.add(i);
  order.sort((a,b)->Float.compare(left(cells.get(a)),left(cells.get(b))));
  int[] column=new int[cells.size()];List<Float> starts=new ArrayList<>();float end=0;
  for(int i:order){
   float l=left(cells.get(i)),r=right(cells.get(i));
   if(starts.isEmpty()||l>end){starts.add(l);end=r;}else end=Math.max(end,r);
   column[i]=starts.size()-1;
  }
  // Une ligne à une seule cellule rejoint la colonne où elle commence
  for(int i=0;i<cells.size();i++)if(perRow[row.get(i)]==1)
   for(int k=1;k<starts.size();k++)if(left(cells.get(i))>=starts.get(k)-height(cells.get(i)))column[i]=k;
  int col=Math.max(0,starts.size()-1);
  List<List<String>> out=new ArrayList<>();
  for(int r=0;r<n;r++)out.add(new ArrayList<>(Collections.nCopies(col+1,"")));
  for(int i=0;i<cells.size();i++){
   List<String> target=out.get(row.get(i));String old=target.get(column[i]);
   target.set(column[i],(old.isEmpty()?"":old+" ")+join(cells.get(i)));
  }
  return out;
 }
 private static float left(List<Word> c){return c.get(0).x;}
 private static float right(List<Word> c){Word w=c.get(c.size()-1);return w.x+w.w;}

 // Écriture
 private static final String HEAD="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
 private static final String TYPES="http://schemas.openxmlformats.org/package/2006/content-types";
 private static final String REL="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
 static String esc(String s){
  StringBuilder b=new StringBuilder();
  for(int i=0;i<s.length();){
   int c=s.codePointAt(i);i+=Character.charCount(c);
   if(c<32&&c!='\t'&&c!='\n'||c==0xfffe||c==0xffff||c>=0xd800&&c<=0xdfff)continue;
   switch(c){case '&':b.append("&amp;");break;case '<':b.append("&lt;");break;case '>':b.append("&gt;");break;
    case '"':b.append("&quot;");break;default:b.appendCodePoint(c);}
  }
  return b.toString();
 }
 private static void put(ZipOutputStream z,String name,String body)throws IOException{
  z.putNextEntry(new ZipEntry(name));z.write((HEAD+body).getBytes(StandardCharsets.UTF_8));z.closeEntry();
 }
 private static String type(String part,String kind){return "<Override PartName=\"/"+part+"\" ContentType=\"application/vnd.openxmlformats-officedocument."+kind+"+xml\"/>";}
 private static String types(String more){
  return "<Types xmlns=\""+TYPES+"\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
   +"<Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>"+more+"</Types>";
 }
 private static String rels(String... pairs){
  StringBuilder b=new StringBuilder("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
  for(int i=0;i<pairs.length;i+=2)b.append("<Relationship Id=\"rId").append(i/2+1).append("\" Type=\"").append(REL).append('/').append(pairs[i]).append("\" Target=\"").append(pairs[i+1]).append("\"/>");
  return b.append("</Relationships>").toString();
 }

 static void docx(File f,List<Page> pages)throws IOException{
  StringBuilder b=new StringBuilder("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
  for(int n=0;n<pages.size();n++){
   Page p=pages.get(n);boolean first=true;
   float k=p.w>0?595f/Math.min(p.w,p.h):1;
   StringBuilder text=new StringBuilder();float size=0;List<Word> before=null;boolean row=false;
   for(List<Word> line:lines(p)){
    float h=height(line);
    // Une ligne de tableau reste seule, avec une tabulation entre ses cellules
    StringBuilder content=new StringBuilder();boolean cells=false;
    for(int i=0;i<line.size();i++){
     boolean wide=i>0&&gap(line.get(i-1),line.get(i));cells|=wide;
     content.append(i==0?"":wide?"\t":" ").append(line.get(i).text);
    }
    // Même paragraphe : interligne normal, taille proche et ligne précédente presque pleine
    boolean same=before!=null&&!cells&&!row&&line.get(0).y-before.get(0).y<1.9f*h&&Math.abs(h-size)<.25f*size&&right(before)>.72f*p.w;
    if(!same&&before!=null){paragraph(b,text.toString(),size*k,first&&n>0);first=false;text.setLength(0);}
    if(text.length()>0){
     if(text.charAt(text.length()-1)=='-')text.setLength(text.length()-1);else text.append(' ');
    }
    if(!same)size=h;
    text.append(content);before=line;row=cells;
   }
   if(before!=null)paragraph(b,text.toString(),size*k,first&&n>0);
  }
  b.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
  try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
   put(z,"[Content_Types].xml",types(type("word/document.xml","wordprocessingml.document.main")));
   put(z,"_rels/.rels",rels("officeDocument","word/document.xml"));
   put(z,"word/document.xml",b.toString());
  }
 }
 private static void paragraph(StringBuilder b,String text,float size,boolean pageBreak){
  int half=Math.round(Math.max(8,Math.min(36,size))*2);
  b.append("<w:p>").append(pageBreak?"<w:pPr><w:pageBreakBefore/></w:pPr>":"")
   .append("<w:r><w:rPr><w:sz w:val=\"").append(half).append("\"/></w:rPr><w:t xml:space=\"preserve\">")
   .append(esc(text).replace("\t","</w:t><w:tab/><w:t xml:space=\"preserve\">")).append("</w:t></w:r></w:p>");
 }

 static void xlsx(File f,List<Page> pages)throws IOException{
  StringBuilder sheets=new StringBuilder(),parts=new StringBuilder();List<String> links=new ArrayList<>();
  try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
   for(int n=1;n<=pages.size();n++){
    StringBuilder b=new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");int r=0;
    for(List<String> row:table(pages.get(n-1))){
     b.append("<row r=\"").append(++r).append("\">");
     for(int c=0;c<row.size();c++){
      String v=row.get(c);if(v.isEmpty())continue;
      String ref=column(c)+r,num=number(v);
      if(num!=null)b.append("<c r=\"").append(ref).append("\"><v>").append(num).append("</v></c>");
      else b.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(v)).append("</t></is></c>");
     }
     b.append("</row>");
    }
    put(z,"xl/worksheets/sheet"+n+".xml",b.append("</sheetData></worksheet>").toString());
    sheets.append("<sheet name=\"Page ").append(n).append("\" sheetId=\"").append(n).append("\" r:id=\"rId").append(n).append("\"/>");
    parts.append(type("xl/worksheets/sheet"+n+".xml","spreadsheetml.worksheet"));
    links.add("worksheet");links.add("worksheets/sheet"+n+".xml");
   }
   put(z,"[Content_Types].xml",types(type("xl/workbook.xml","spreadsheetml.sheet.main")+parts));
   put(z,"_rels/.rels",rels("officeDocument","xl/workbook.xml"));
   put(z,"xl/workbook.xml","<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\""+REL+"\"><sheets>"+sheets+"</sheets></workbook>");
   put(z,"xl/_rels/workbook.xml.rels",rels(links.toArray(new String[0])));
  }
 }
 static String column(int c){return c<26?String.valueOf((char)('A'+c)):column(c/26-1)+(char)('A'+c%26);}
 /** Nombre écrit à la française ou à l'anglaise. Un code comme 0123 reste du texte. */
 static String number(String s){
  String t=s.replace("\u00a0"," ").replace("\u202f"," ").trim();
  if(!t.matches("-?(0|[1-9]\\d{0,2}( \\d{3})+|[1-9]\\d{0,14})([.,]\\d{1,6})?"))return null;
  return t.replace(" ","").replace(',','.');
 }

 /** Une diapositive par image. */
 static void pptx(File f,List<File> images)throws IOException{
  String ns=" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\""+REL+"\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\"";
  String root="<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>";
  int[] first=Pdf.size(images.get(0));
  long w=9144000,h=Math.max(914400,Math.min(51206400,w*first[1]/first[0]));
  StringBuilder ids=new StringBuilder(),parts=new StringBuilder();List<String> links=new ArrayList<>(Arrays.asList("slideMaster","slideMasters/slideMaster1.xml"));
  try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
   for(int n=1;n<=images.size();n++){
    int[] s=Pdf.size(images.get(n-1));double k=Math.min((double)w/s[0],(double)h/s[1]);long iw=(long)(s[0]*k),ih=(long)(s[1]*k);
    put(z,"ppt/slides/slide"+n+".xml","<p:sld"+ns+"><p:cSld><p:spTree>"+root+"<p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Page "+n+"\"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>"
     +"<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x=\""+(w-iw)/2+"\" y=\""+(h-ih)/2+"\"/><a:ext cx=\""+iw+"\" cy=\""+ih+"\"/></a:xfrm>"
     +"<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld></p:sld>");
    put(z,"ppt/slides/_rels/slide"+n+".xml.rels",rels("slideLayout","../slideLayouts/slideLayout1.xml","image","../media/image"+n+".jpg"));
    z.putNextEntry(new ZipEntry("ppt/media/image"+n+".jpg"));
    try(InputStream in=new FileInputStream(images.get(n-1))){byte[] b=new byte[65536];int r;while((r=in.read(b))!=-1)z.write(b,0,r);}
    z.closeEntry();
    ids.append("<p:sldId id=\"").append(255+n).append("\" r:id=\"rId").append(n+1).append("\"/>");
    parts.append(type("ppt/slides/slide"+n+".xml","presentationml.slide"));
    links.add("slide");links.add("slides/slide"+n+".xml");
   }
   put(z,"[Content_Types].xml",types(type("ppt/presentation.xml","presentationml.presentation.main")+type("ppt/slideMasters/slideMaster1.xml","presentationml.slideMaster")
    +type("ppt/slideLayouts/slideLayout1.xml","presentationml.slideLayout")+type("ppt/theme/theme1.xml","theme")+parts));
   put(z,"_rels/.rels",rels("officeDocument","ppt/presentation.xml"));
   put(z,"ppt/presentation.xml","<p:presentation"+ns+"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>"+ids+"</p:sldIdLst><p:sldSz cx=\""+w+"\" cy=\""+h+"\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>");
   put(z,"ppt/_rels/presentation.xml.rels",rels(links.toArray(new String[0])));
   put(z,"ppt/slideMasters/slideMaster1.xml","<p:sldMaster"+ns+"><p:cSld><p:spTree>"+root+"</p:spTree></p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>");
   put(z,"ppt/slideMasters/_rels/slideMaster1.xml.rels",rels("slideLayout","../slideLayouts/slideLayout1.xml","theme","../theme/theme1.xml"));
   put(z,"ppt/slideLayouts/slideLayout1.xml","<p:sldLayout"+ns+" type=\"blank\"><p:cSld><p:spTree>"+root+"</p:spTree></p:cSld></p:sldLayout>");
   put(z,"ppt/slideLayouts/_rels/slideLayout1.xml.rels",rels("slideMaster","../slideMasters/slideMaster1.xml"));
   StringBuilder colors=new StringBuilder();
   String[] names={"dk1","lt1","dk2","lt2","accent1","accent2","accent3","accent4","accent5","accent6","hlink","folHlink"},values={"000000","FFFFFF","19253A","F7F9FC","009C94","DF96A3","4472C4","ED7D31","A5A5A5","70AD47","0563C1","954F72"};
   for(int i=0;i<12;i++)colors.append("<a:").append(names[i]).append("><a:srgbClr val=\"").append(values[i]).append("\"/></a:").append(names[i]).append(">");
   String font="<a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/>",fill="<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>",line="<a:ln w=\"6350\">"+fill+"</a:ln>",effect="<a:effectStyle><a:effectLst/></a:effectStyle>";
   put(z,"ppt/theme/theme1.xml","<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"OFF\"><a:themeElements><a:clrScheme name=\"OFF\">"+colors+"</a:clrScheme><a:fontScheme name=\"OFF\"><a:majorFont>"+font+"</a:majorFont><a:minorFont>"+font+"</a:minorFont></a:fontScheme>"
    +"<a:fmtScheme name=\"OFF\"><a:fillStyleLst>"+fill+fill+fill+"</a:fillStyleLst><a:lnStyleLst>"+line+line+line+"</a:lnStyleLst><a:effectStyleLst>"+effect+effect+effect+"</a:effectStyleLst><a:bgFillStyleLst>"+fill+fill+fill+"</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>");
  }
 }

 // Lecture
 static List<Block> read(File f)throws Exception{
  try(ZipFile z=new ZipFile(f)){
   if(z.getEntry("word/document.xml")!=null)return readWord(z);
   if(z.getEntry("xl/workbook.xml")!=null)return readSheets(z);
   if(z.getEntry("ppt/presentation.xml")!=null)return readSlides(z);
  }catch(ZipException e){throw new IOException("Ancien format ou fichier illisible");}
  throw new IOException("Format non pris en charge");
 }
 private static Element xml(ZipFile z,String name)throws Exception{
  ZipEntry e=z.getEntry(name);
  if(e==null)return null;
  ByteArrayOutputStream o=new ByteArrayOutputStream();
  try(InputStream in=z.getInputStream(e)){
   byte[] b=new byte[65536];int n;
   while((n=in.read(b))!=-1){o.write(b,0,n);if(o.size()>64<<20)throw new IOException("Fichier trop volumineux");}
  }
  // Un document Office n'a jamais de DTD : la refuser bloque les entités externes
  if(new String(o.toByteArray(),StandardCharsets.ISO_8859_1).contains("<!DOCTYPE"))throw new IOException("Fichier refusé");
  return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(o.toByteArray())).getDocumentElement();
 }
 private static List<Element> children(Node n){
  List<Element> l=new ArrayList<>();
  for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())if(c instanceof Element)l.add((Element)c);
  return l;
 }
 private static String text(Element p,String prefix){
  StringBuilder b=new StringBuilder();NodeList all=p.getElementsByTagName("*");
  for(int i=0;i<all.getLength();i++){
   String t=all.item(i).getNodeName();
   if(t.equals(prefix+"t"))b.append(all.item(i).getTextContent());
   else if(t.equals("w:tab"))b.append("    ");
   else if(t.equals(prefix+"br"))b.append('\n');
  }
  return b.toString();
 }
 private static List<Block> readWord(ZipFile z)throws Exception{
  List<Block> out=new ArrayList<>();
  for(Element body:children(xml(z,"word/document.xml")))if(body.getNodeName().equals("w:body"))word(body,out);
  return out;
 }
 private static void word(Element parent,List<Block> out){
  for(Element e:children(parent)){
   String n=e.getNodeName();
   if(n.equals("w:p")){
    String t=text(e,"w:");if(t.trim().isEmpty())continue;
    NodeList style=e.getElementsByTagName("w:pStyle"),bold=e.getElementsByTagName("w:b"),list=e.getElementsByTagName("w:numPr");
    String s=style.getLength()>0?((Element)style.item(0)).getAttribute("w:val").toLowerCase(Locale.ROOT):"";
    boolean head=s.contains("titre")||s.contains("title")||s.contains("heading");
    out.add(new Block(Collections.singletonList((list.getLength()>0&&!head?"•  ":"")+t),head?(s.endsWith("1")||s.contains("title")?18:15):11,head||bold.getLength()>0,false,false));
   }else if(n.equals("w:tbl")){
    for(Element r:children(e))if(r.getNodeName().equals("w:tr")){
     List<String> cells=new ArrayList<>();
     for(Element c:children(r))if(c.getNodeName().equals("w:tc")){
      StringBuilder b=new StringBuilder();
      for(Element p:children(c))if(p.getNodeName().equals("w:p"))b.append(b.length()>0?"\n":"").append(text(p,"w:"));
      cells.add(b.toString());
     }
     if(!cells.isEmpty())out.add(new Block(cells,10,false,true,false));
    }
   }else if(n.equals("w:sdt")||n.equals("w:sdtContent"))word(e,out);
  }
 }
 private static int index(String ref){
  int c=0;for(char ch:ref.toCharArray()){if(ch<'A'||ch>'Z')break;c=c*26+ch-'A'+1;}return c-1;
 }
 private static List<Block> readSheets(ZipFile z)throws Exception{
  List<String> shared=new ArrayList<>();Element s=xml(z,"xl/sharedStrings.xml");
  if(s!=null)for(Element si:children(s))shared.add(text(si,""));
  List<Block> out=new ArrayList<>();
  for(int n=1;;n++){
   Element sheet=xml(z,"xl/worksheets/sheet"+n+".xml");
   if(sheet==null)break;
   List<List<String>> rows=new ArrayList<>();int width=0;
   NodeList all=sheet.getElementsByTagName("row");
   for(int i=0;i<all.getLength();i++){
    List<String> row=new ArrayList<>();
    for(Element c:children(all.item(i))){
     int at=c.hasAttribute("r")?index(c.getAttribute("r")):row.size();
     if(at<0||at>40)continue;
     while(row.size()<=at)row.add("");
     NodeList v=c.getElementsByTagName("v");String t=c.getAttribute("t"),val=v.getLength()>0?v.item(0).getTextContent():"";
     if(t.equals("s")&&!val.isEmpty())val=shared.get(Integer.parseInt(val.trim()));
     else if(t.equals("inlineStr"))val=text(c,"");
     else if(t.isEmpty()||t.equals("n"))val=val.replace('.',',');
     row.set(at,val);
    }
    boolean empty=true;for(String v:row)empty&=v.trim().isEmpty();
    if(!empty){rows.add(row);width=Math.max(width,row.size());}
   }
   boolean first=true;
   for(List<String> row:rows){
    while(row.size()<width)row.add("");
    out.add(new Block(row,9,false,true,first&&!out.isEmpty()));first=false;
   }
  }
  return out;
 }
 private static List<Block> readSlides(ZipFile z)throws Exception{
  List<Block> out=new ArrayList<>();
  for(int n=1;;n++){
   Element slide=xml(z,"ppt/slides/slide"+n+".xml");
   if(slide==null)break;
   boolean first=true;NodeList all=slide.getElementsByTagName("a:p");
   for(int i=0;i<all.getLength();i++){
    String t=text((Element)all.item(i),"a:");if(t.trim().isEmpty())continue;
    out.add(new Block(Collections.singletonList(t),first?20:13,first,false,first&&!out.isEmpty()));first=false;
   }
  }
  return out;
 }
}
