package app.odf.local;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class Main extends Activity {
 static final int INK=0xff103e3d, LIGHT=0xffe1f3eb;
 LinearLayout column; File root,folder,draft,selected;
 SharedPreferences prefs;
 boolean busy,detail;
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 public void onCreate(Bundle b){
  super.onCreate(b);
  root=getNoBackupFilesDir();prefs=getSharedPreferences("state",0);
  String last=getIntent().getStringExtra("folder");
  if(last==null)last=prefs.getString("folder","");
  if(!last.isEmpty())enter(new File(root,last));else home();
 }
 void screen(String title){
  detail=false;
  ScrollView scroll=new ScrollView(this);
  scroll.setBackgroundColor(0xfff6f8f6);
  scroll.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  column=new LinearLayout(this);column.setOrientation(1);
  column.setPadding(dp(20),dp(22),dp(20),dp(36));scroll.addView(column);setContentView(scroll);
  label("ODF     /     OFFLINE DOSSIER FLOW",12).setLetterSpacing(.1f);
  label(title,29);
 }
 TextView label(String t,int size){
  TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(INK);
  v.setPadding(0,dp(9),0,dp(9));if(size>=18)v.setTypeface(Typeface.DEFAULT_BOLD);
  column.addView(v);return v;
 }
 Button button(String t,boolean primary,Runnable action){
  Button v=new Button(this);v.setAllCaps(false);v.setText(t);v.setTextSize(16);
  v.setTextColor(primary?Color.WHITE:INK);
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(14));bg.setColor(primary?INK:LIGHT);v.setBackground(bg);
  v.setPadding(dp(12),dp(12),dp(12),dp(12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);column.addView(v,lp);
  v.setOnClickListener(x->{if(!busy)try{action.run();}catch(Exception e){toast("Action indisponible sur cet appareil");}});return v;
 }
 void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
 void confirm(String msg,Runnable yes){
  new AlertDialog.Builder(this).setMessage(msg).setNegativeButton("Annuler",null).setPositiveButton("Continuer",(d,i)->yes.run()).show();
 }
 interface Named{void accept(String s);}
 void ask(String title,String value,Named done){
  EditText e=new EditText(this);e.setSingleLine();e.setText(value);e.selectAll();
  new AlertDialog.Builder(this).setTitle(title).setView(e).setNegativeButton("Annuler",null).setPositiveButton("Valider",(d,i)->{
   String s=e.getText().toString().trim();
   if(!s.matches("[\\p{L}\\p{N} _()-]{1,48}"))toast("Utilisez 1 à 48 lettres, chiffres, espaces, tirets ou parenthèses.");
   else done.accept(s);
  }).show();
 }
 File[] list(File dir,String ext){
  File[] files=dir.listFiles(f->ext==null?f.isDirectory():f.getName().endsWith(ext));
  if(files==null)return new File[0];Arrays.sort(files);return files;
 }
 void home(){
  if(getIntent().hasExtra("folder")){finish();return;}
  folder=null;prefs.edit().remove("folder").apply();screen("Mes dossiers");
  label("Sur cet appareil  ·  Sans compte",15);
  button("＋   Nouveau dossier",true,()->ask("Nom du dossier","",s->enter(new File(root,s))));
  for(File f:list(root,null))button(f.getName()+"    ·    "+list(f,".pdf").length+" PDF",false,()->enter(f));
  label("Exportez vos documents avant de désinstaller ODF.",14);
 }
 void enter(File f){
  if(!f.isDirectory()&&!f.mkdir()){toast("Création impossible");home();return;}
  folder=f;draft=new File(f,"pages");draft.mkdir();
  prefs.edit().putString("folder",f.getName()).apply();library();
 }
 public void onBackPressed(){if(busy)return;if(detail)library();else if(folder!=null)home();else super.onBackPressed();}
 void library(){
  screen(folder.getName());button("‹   Mes dossiers",false,this::home);
  File[] pages=list(draft,".jpg");
  label(pages.length==0?"Nouveau document":"Brouillon   ·   "+pages.length+" page(s)",19);
  button("Scanner une page",true,()->{
   Capture.file(this).delete();
   Intent i=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,Capture.URI);
   i.setClipData(ClipData.newRawUri("ODF",Capture.URI));i.addFlags(3);startActivityForResult(i,1);
  });
  button("Importer une image",false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),2));
  if(pages.length>0){
   button("Voir et ordonner les pages",false,()->review(0));
   button("Créer le PDF",true,()->ask("Titre du PDF",new java.text.SimpleDateFormat("'Scan' yyyy-MM-dd HHmm",Locale.FRANCE).format(new Date()),s->
    new AlertDialog.Builder(this).setTitle("Qualité du PDF")
     .setItems(new String[]{"Haute qualité · 2 100 px max.","Compact · 1 200 px max."},
       (dialog,choice)->work(()->pdf(pages,s,choice==1))).show()));
  }
  label("Documents",19);
  File[] docs=list(folder,".pdf");
  if(docs.length==0)label("Les PDF créés ou reçus apparaîtront ici.",15);
  for(File f:docs)button(f.getName(),false,()->preview(f,0));
  label("Échange de PDF",19);
  label("Choisissez un dossier dédié, local ou sur un drive compatible. Les PDF circulent dans les deux sens, sans suppression.",14);
  button("Choisir un dossier et synchroniser",false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),4));
 }
 void review(int i){
  File[] p=list(draft,".jpg");File f=p[i];screen("Page "+(i+1)+" / "+p.length);detail=true;
  BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;show(BitmapFactory.decodeFile(f.getPath(),opts));
  if(i>0)button("Déplacer avant",false,()->swap(f,p[i-1],i-1));
  if(i+1<p.length)button("Page suivante   ›",true,()->review(i+1));
  if(i>0)button("Page précédente",false,()->review(i-1));
  button("Exporter cette page en JPEG",false,()->{
   prefs.edit().putString("jpeg",f.getName()).apply();
   startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/jpeg")
    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,folder.getName()+" - page "+(i+1)+".jpg"),5);
  });
  button("Retirer cette page",false,()->confirm("Retirer la page du brouillon ?",()->{f.delete();library();}));
  button("Retour au dossier",false,this::library);
 }
 void swap(File f,File g,int i){
  File tmp=new File(draft,"swap.tmp");
  if(tmp.exists()||!f.renameTo(tmp)){toast("Déplacement impossible");return;}
  if(!g.renameTo(f)){tmp.renameTo(f);toast("Déplacement impossible");return;}
  if(!tmp.renameTo(g)){f.renameTo(g);tmp.renameTo(f);toast("Déplacement impossible");return;}
  review(i);
 }
 void show(Bitmap b){
  ImageView v=new ImageView(this);v.setImageBitmap(b);column.addView(v,-1,dp(340));
 }
 void preview(File f,int i){
  try(PdfRenderer pdf=new PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY));PdfRenderer.Page page=pdf.openPage(i)){
   float scale=1600f/Math.max(page.getWidth(),page.getHeight());
   Bitmap b=Bitmap.createBitmap(Math.max(1,(int)(page.getWidth()*scale)),Math.max(1,(int)(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
   b.eraseColor(Color.WHITE);page.render(b,null,null,1);
   screen(f.getName());detail=true;show(b);label("Page "+(i+1)+" / "+pdf.getPageCount(),15);
   if(i+1<pdf.getPageCount())button("Suivante",false,()->preview(f,i+1));
   if(i>0)button("Précédente",false,()->preview(f,i-1));
  }catch(Exception e){screen(f.getName());detail=true;label("Aperçu indisponible",16);}
  button("Exporter une copie",true,()->{
   prefs.edit().putString("export",f.getName()).apply();
   startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pdf").putExtra(Intent.EXTRA_TITLE,f.getName()).addCategory(Intent.CATEGORY_OPENABLE),3);
  });
  button("Retour au dossier",false,this::library);
 }
 void edit(ImageDecoder.Source src)throws IOException{
  Scan scan=new Scan(this,Scan.read(src,2100));screen("Cadrage");detail=true;
  TextView hint=label("",15);
  Runnable detect=()->hint.setText(scan.autoCrop()?
    "Contours proposés. Ajustez les points si nécessaire.":
    "Contours incertains. Placez les points sur les quatre coins.");
  detect.run();
  column.addView(scan,-1,dp(360));
  button("Aperçu et filtres",true,()->filters(scan));
  button("Pivoter de 90°",false,()->{
   Matrix m=new Matrix();m.postRotate(90);Bitmap b=scan.page;
   scan.page=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);scan.reset();detect.run();
  });
  button("Détecter les contours",false,detect);
  button("Conserver toute l’image",false,()->{scan.reset();hint.setText("Image complète. Ajustez les points si nécessaire.");});
  button("Annuler",false,this::library);
 }
 void filters(Scan scan){
  String[] names={"Couleur d’origine","Niveaux de gris","Couleur améliorée · ombres atténuées","Noir et blanc · texte"};
  LinearLayout box=new LinearLayout(this);box.setOrientation(1);
  box.setPadding(dp(12),dp(8),dp(12),dp(4));
  Spinner choice=new Spinner(this);
  ArrayAdapter<String> options=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
  options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
  choice.setAdapter(options);choice.setSelection(prefs.getInt("mode",0));
  box.addView(choice,-1,dp(52));
  ImageView image=new ImageView(this);
  image.setContentDescription("Aperçu de la feuille redressée");
  box.addView(image,-1,Math.min(dp(390),getResources().getDisplayMetrics().heightPixels/2));
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Rendu de la page").setView(box)
   .setNegativeButton("Recadrer",null).setPositiveButton("Ajouter au brouillon",null).create();
  dialog.show();
  Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
  try{
   image.setImageBitmap(scan.render(choice.getSelectedItemPosition(),840));
  }catch(IllegalArgumentException ex){dialog.dismiss();toast("Vérifiez les quatre coins");return;}
  catch(IllegalStateException|UnsatisfiedLinkError ex){save.setEnabled(false);toast("Choisissez la couleur d’origine.");}
  choice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
   public void onNothingSelected(AdapterView<?> v){}
   public void onItemSelected(AdapterView<?> v,View row,int mode,long id){
    save.setEnabled(false);
    try{
     image.setImageBitmap(scan.render(mode,840));
     save.setEnabled(true);
    }catch(IllegalArgumentException ex){dialog.dismiss();toast("Vérifiez les quatre coins");}
    catch(IllegalStateException|UnsatisfiedLinkError ex){image.setImageDrawable(null);toast("Filtre indisponible. Choisissez la couleur d’origine.");}
   }
  });
  save.setOnClickListener(v->{
   int mode=choice.getSelectedItemPosition();
   dialog.dismiss();
   work(()->{
    Bitmap b=scan.render(mode,2100);
    File tmp=File.createTempFile("page",".part",draft);
    try{
     try(FileOutputStream out=new FileOutputStream(tmp)){
      if(!b.compress(Bitmap.CompressFormat.JPEG,93,out))throw new IOException();
     }
     if(!tmp.renameTo(new File(draft,System.currentTimeMillis()+".jpg")))throw new IOException();
     prefs.edit().putInt("mode",mode).apply();
     Capture.file(this).delete();return "Page ajoutée";
    }finally{b.recycle();tmp.delete();}
   });
  });
 }
 String pdf(File[] pages,String title,boolean compact)throws Exception{
  File target=Exchange.next(folder,title),tmp=File.createTempFile("pdf",".part",folder);
  PdfDocument doc=new PdfDocument();
  try{
   int n=0;
   for(File file:pages){
    Bitmap b=Scan.read(ImageDecoder.createSource(file),compact?1200:2100);
    if(b==null)throw new IOException();
    int w=b.getWidth()>b.getHeight()?842:595,h=w==842?595:842;
    PdfDocument.Page p=doc.startPage(new PdfDocument.PageInfo.Builder(w,h,++n).create());
    Matrix m=new Matrix();m.setRectToRect(new RectF(0,0,b.getWidth(),b.getHeight()),new RectF(8,8,w-8,h-8),Matrix.ScaleToFit.CENTER);
    p.getCanvas().drawBitmap(b,m,new Paint(3));doc.finishPage(p);b.recycle();
   }
   try(FileOutputStream out=new FileOutputStream(tmp)){doc.writeTo(out);}
   if(!tmp.renameTo(target))throw new IOException();
  }finally{doc.close();tmp.delete();}
  for(File file:pages)file.delete();
  return String.format(Locale.FRANCE,"PDF enregistré · %.2f Mo",target.length()/1048576.0);
 }
 interface Task{String run()throws Exception;}
 void work(Task job){
  busy=true;screen("Traitement…");label("Gardez ODF ouvert pendant cette opération.",15);
  new Thread(()->{
   String result;
   try{result=job.run();}catch(Exception e){result="Opération interrompue. Vérifiez le stockage et les accès.";}
   String msg=result;
   runOnUiThread(()->{busy=false;if(!isDestroyed()){library();toast(msg);}});
  }).start();
 }
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==1)revokeUriPermission(Capture.URI,3);
  if(result!=RESULT_OK)return;
  try{
   if(request==1){edit(ImageDecoder.createSource(Capture.file(this)));return;}
   Uri uri=data.getData();
   if(request==2)edit(ImageDecoder.createSource(getContentResolver(),uri));
   if(request==5){
    File f=new File(draft,prefs.getString("jpeg",""));
    work(()->{Exchange.copy(new FileInputStream(f),getContentResolver().openOutputStream(uri));return "JPEG exporté";});
   }
   if(request==3){
    File f=new File(folder,prefs.getString("export",""));
    work(()->{Exchange.copy(new FileInputStream(f),getContentResolver().openOutputStream(uri));return "Copie transmise";});
   }
   if(request==4)confirm("Envoyer tous les PDF de « "+folder.getName()+" » vers le dossier choisi et importer les siens ? Les versions différentes seront conservées. Les fichiers supprimés d’un seul côté pourront revenir.",()->work(()->Exchange.sync(getContentResolver(),folder,uri)));
  }catch(Exception e){toast("Lecture impossible");}
 }
}
