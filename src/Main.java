package app.off.local;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Activity {
 // Couleurs de l'écran affiché, choisies par palette() selon le thème du téléphone
 int back,ink,soft,strong,onStrong;
 static final int PHOTO=1, IMPORT=2, SAVE=3;
 // Grand côté en pixels : image source, page enregistrée (environ 210 ppp en A4), PDF compact, écran
 static final int SOURCE=3000, PAGE=2480, COMPACT=1600, SCREEN=1400;
 final ExecutorService io=Executors.newSingleThreadExecutor();
 final Handler ui=new Handler(Looper.getMainLooper());
 final ArrayDeque<Uri> imports=new ArrayDeque<>();
 int ticket;
 LinearLayout column; File root,folder,draft,selected;
 SharedPreferences prefs;
 boolean busy,detail;
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 public void onCreate(Bundle b){
  super.onCreate(b);
  root=getNoBackupFilesDir();prefs=getSharedPreferences("state",0);
  // Après un renommage, l'intention d'origine porte encore l'ancien nom du dossier
  String last=b==null?null:b.getString("folder");
  if(last==null)last=getIntent().getStringExtra("folder");
  if(last==null)last=prefs.getString("folder","");
  if(!last.isEmpty())enter(new File(root,last));else home();
 }
 void palette(){
  boolean night=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  back=night?0xff101724:0xfff7f9fc;
  ink=night?0xffe8eef6:0xff19253a;
  soft=night?0xff1d3538:0xffdef2ef;
  strong=night?0xff8fd8cf:0xff19253a;
  onStrong=night?0xff101724:Color.WHITE;
  getWindow().setStatusBarColor(back);getWindow().setNavigationBarColor(back);
  getWindow().getDecorView().setSystemUiVisibility(night?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }
 public void onConfigurationChanged(Configuration c){
  super.onConfigurationChanged(c);
  // Un cadrage en cours n'est pas interrompu : les couleurs changent à l'écran suivant
  if(busy||detail||column==null)return;
  if(folder!=null)library();else home();
 }
 protected void onSaveInstanceState(Bundle b){
  super.onSaveInstanceState(b);
  if(folder!=null)b.putString("folder",folder.getName());
 }
 protected void onDestroy(){super.onDestroy();io.shutdown();}
 interface Result<T>{void show(T value);}
 /** Calcule hors du fil de l'interface. Le résultat est ignoré si l'écran a changé entre-temps. */
 <T> void load(Callable<T> job,Result<T> done,Runnable failed){
  int mine=ticket;
  io.execute(()->{
   T value=null;boolean ok=false;
   try{value=job.call();ok=true;}catch(Exception|OutOfMemoryError e){android.util.Log.w("OFF","Chargement",e);}
   T result=value;boolean success=ok;
   ui.post(()->{
    if(isDestroyed()||mine!=ticket)return;
    if(success)done.show(result);else failed.run();
   });
  });
 }
 void screen(String title){
  detail=false;ticket++;palette();
  ScrollView scroll=new ScrollView(this);
  scroll.setBackgroundColor(back);
  scroll.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  column=new LinearLayout(this);column.setOrientation(1);
  column.setPadding(dp(20),dp(22),dp(20),dp(36));scroll.addView(column);setContentView(scroll);
  TextView brand=label("OFF   /   OFFLINE FILE FLOW",12);
  brand.setTypeface(Typeface.DEFAULT_BOLD);
  brand.setLetterSpacing(.065f);
  brand.setGravity(Gravity.CENTER_VERTICAL);
  int mark=getResources().getIdentifier("off_mark","drawable",getPackageName());
  if(mark!=0){
   android.graphics.drawable.Drawable logo=getDrawable(mark);
   logo.setBounds(0,0,dp(42),dp(42));
   brand.setCompoundDrawables(logo,null,null,null);
   brand.setCompoundDrawablePadding(dp(10));
  }
  label(title,29);
 }
 TextView label(String t,int size){
  TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(ink);
  v.setPadding(0,dp(9),0,dp(9));if(size>=18)v.setTypeface(Typeface.DEFAULT_BOLD);
  column.addView(v);return v;
 }
 Button button(String t,boolean primary,Runnable action){
  Button v=new Button(this);v.setAllCaps(false);v.setText(t);v.setTextSize(16);
  v.setTextColor(primary?onStrong:ink);
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(14));bg.setColor(primary?strong:soft);v.setBackground(bg);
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
  label("Exportez vos documents avant de désinstaller OFF.",14);
 }
 void enter(File f){
  if(!f.isDirectory()&&!f.mkdir()){toast("Création impossible");home();return;}
  folder=f;draft=new File(f,"pages");draft.mkdir();
  if(!busy)repair();
  prefs.edit().putString("folder",f.getName()).apply();library();
 }
 /** Récupère une page restée en attente et retire les fichiers partiels après un arrêt brutal. */
 void repair(){
  File swap=new File(draft,"swap.tmp");
  if(swap.exists())swap.renameTo(new File(draft,System.currentTimeMillis()+".jpg"));
  for(File dir:new File[]{folder,draft})for(File part:list(dir,".part"))part.delete();
 }
 static void erase(File f){
  File[] inside=f.listFiles();
  if(inside!=null)for(File x:inside)erase(x);
  f.delete();
 }
 void capture(){
  Capture.file(this).delete();
  Intent i=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,Capture.URI);
  i.setClipData(ClipData.newRawUri("OFF",Capture.URI));
  i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
  startActivityForResult(i,PHOTO);
 }
 public void onBackPressed(){if(busy)return;imports.clear();if(detail)library();else if(folder!=null)home();else super.onBackPressed();}
 void library(){
  screen(folder.getName());button("‹   Mes dossiers",false,this::home);
  File[] pages=list(draft,".jpg");
  label(pages.length==0?"Nouveau document":"Brouillon   ·   "+pages.length+" page(s)",19);
  button("Scanner une page",true,this::capture);
  button("Importer des images",false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
   .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),IMPORT));
  if(pages.length>0){
   button("Voir et ordonner les pages",false,()->review(0));
   button("Créer le PDF",true,()->ask("Titre du PDF",new java.text.SimpleDateFormat("'Scan' yyyy-MM-dd HHmm",Locale.FRANCE).format(new Date()),s->
    new AlertDialog.Builder(this).setTitle("Qualité du PDF")
     .setItems(new String[]{"Haute qualité","Compact · fichier léger"},
       (dialog,choice)->work(()->pdf(pages,s,choice==1))).show()));
  }
  label("Documents",19);
  File[] docs=list(folder,".pdf");
  if(docs.length==0)label("Les PDF créés apparaîtront ici.",15);
  for(File f:docs)button(f.getName(),false,()->preview(f,0));
  if(docs.length>1)button("Enregistrer tous les PDF dans Téléchargements/OFF",false,()->work(()->{
   for(File f:docs)Exchange.export(getContentResolver(),f,f.getName(),"application/pdf");
   return docs.length+" PDF enregistrés dans Téléchargements/OFF";
  }));
  label("Dossier",19);
  button("Renommer le dossier",false,()->ask("Nom du dossier",folder.getName(),s->{
   File to=new File(root,s);
   if(to.exists()||!folder.renameTo(to)){toast("Ce nom est déjà utilisé.");return;}
   enter(to);
  }));
  button("Supprimer le dossier",false,()->confirm("Supprimer définitivement « "+folder.getName()+" », ses "
   +docs.length+" PDF et son brouillon ?",()->{erase(folder);home();}));
 }
 void review(int i){
  File[] p=list(draft,".jpg");File f=p[i];screen("Page "+(i+1)+" / "+p.length);detail=true;
  ImageView image=show(null);
  load(()->Scan.read(ImageDecoder.createSource(f),SCREEN),image::setImageBitmap,()->toast("Lecture impossible"));
  if(i>0)button("Déplacer avant",false,()->swap(f,p[i-1],i-1));
  if(i+1<p.length)button("Page suivante   ›",true,()->review(i+1));
  if(i>0)button("Page précédente",false,()->review(i-1));
  button("Enregistrer le JPEG dans Téléchargements/OFF",false,()->
   work(()->Exchange.export(getContentResolver(),f,folder.getName()+" - page "+(i+1)+".jpg","image/jpeg")));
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
 ImageView show(Bitmap b){
  ImageView v=new ImageView(this);v.setImageBitmap(b);column.addView(v,-1,dp(440));return v;
 }
 static final class Sheet{Bitmap image;int count;}
 static Sheet sheet(File f,int i)throws IOException{
  try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
      PdfRenderer pdf=new PdfRenderer(fd);PdfRenderer.Page page=pdf.openPage(i)){
   float scale=(float)SCREEN/Math.max(page.getWidth(),page.getHeight());
   Sheet s=new Sheet();s.count=pdf.getPageCount();
   s.image=Bitmap.createBitmap(Math.max(1,(int)(page.getWidth()*scale)),Math.max(1,(int)(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
   s.image.eraseColor(Color.WHITE);page.render(s.image,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
   return s;
  }
 }
 Intent lend(String action,File f){
  Intent i=new Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  i.setClipData(ClipData.newRawUri(f.getName(),Files.uri(f)));return i;
 }
 void preview(File f,int i){
  load(()->sheet(f,i),s->{
   screen(f.getName());detail=true;show(s.image);label("Page "+(i+1)+" / "+s.count,15);
   if(i+1<s.count)button("Suivante",false,()->preview(f,i+1));
   if(i>0)button("Précédente",false,()->preview(f,i-1));
   actions(f);
  },()->{screen(f.getName());detail=true;label("Aperçu indisponible",16);actions(f);});
 }
 void actions(File f){
  button("Enregistrer le PDF dans Téléchargements/OFF",true,()->
   work(()->Exchange.export(getContentResolver(),f,f.getName(),"application/pdf")));
  button("Partager",false,()->startActivity(Intent.createChooser(
   lend(Intent.ACTION_SEND,f).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,Files.uri(f)),"Partager le PDF")));
  button("Enregistrer vers… Drive, OneDrive, dossier",false,()->{
   prefs.edit().putString("export",f.getName()).apply();
   startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
    .setType("application/pdf").putExtra(Intent.EXTRA_TITLE,f.getName()),SAVE);
  });
  button("Ouvrir dans un lecteur PDF",false,()->startActivity(
   lend(Intent.ACTION_VIEW,f).setDataAndType(Files.uri(f),"application/pdf")));
  button("Renommer",false,()->{
   String name=f.getName();
   ask("Titre du PDF",name.substring(0,name.length()-4),s->{
    if(name.equals(s+".pdf"))return;
    File to=Exchange.next(folder,s);
    if(f.renameTo(to))preview(to,0);else toast("Renommage impossible");
   });
  });
  button("Supprimer",false,()->confirm("Supprimer définitivement « "+f.getName()+" » ?",()->{f.delete();library();}));
  button("Retour au dossier",false,this::library);
 }
 void open(ImageDecoder.Source src){
  screen("Ouverture…");detail=true;
  load(()->Scan.read(src,SOURCE),this::edit,()->{toast("Lecture impossible");library();next();});
 }
 /** Passe à l'image importée suivante, s'il en reste. */
 void next(){
  Uri uri=imports.poll();
  if(uri!=null)open(ImageDecoder.createSource(getContentResolver(),uri));
 }
 void edit(Bitmap page){
  Scan scan=new Scan(this,page);screen("Cadrage");detail=true;
  TextView hint=label("",15);
  Runnable detect=()->hint.setText(scan.autoCrop()?
    "Contours proposés. Ajustez les points si nécessaire.":
    "Contours incertains. Placez les points sur les quatre coins.");
  detect.run();
  column.addView(scan,-1,dp(420));
  button("Aperçu et filtres",true,()->filters(scan));
  button("Pivoter de 90°",false,()->{
   Matrix m=new Matrix();m.postRotate(90);Bitmap b=scan.page;
   scan.page=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);scan.reset();detect.run();
  });
  button("Détecter les contours",false,detect);
  button("Conserver toute l’image",false,()->{scan.reset();hint.setText("Image complète. Ajustez les points si nécessaire.");});
  button("Annuler",false,()->{imports.clear();library();});
 }
 void filters(Scan scan){
  if(!scan.valid()){toast("Vérifiez les quatre coins");return;}
  String[] names={"Couleur d’origine","Niveaux de gris","Couleur améliorée · ombres atténuées","Noir et blanc · texte"};
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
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
   .setNegativeButton("Recadrer",null).setNeutralButton("Ajouter et scanner",null)
   .setPositiveButton("Ajouter",null).create();
  dialog.show();
  Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE),more=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
  if(!imports.isEmpty())more.setVisibility(View.GONE);
  int[] latest={0};
  choice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
   public void onNothingSelected(AdapterView<?> v){}
   public void onItemSelected(AdapterView<?> v,View row,int mode,long id){
    int mine=++latest[0];
    save.setEnabled(false);more.setEnabled(false);
    load(()->mine==latest[0]?scan.render(mode,840):null,b->{
     if(mine!=latest[0]||b==null)return;
     image.setImageBitmap(b);save.setEnabled(true);more.setEnabled(true);
    },()->{if(mine==latest[0]){image.setImageDrawable(null);toast("Filtre indisponible. Choisissez la couleur d’origine.");}});
   }
  });
  save.setOnClickListener(v->{dialog.dismiss();add(scan,choice.getSelectedItemPosition(),this::next);});
  more.setOnClickListener(v->{dialog.dismiss();add(scan,choice.getSelectedItemPosition(),()->{
   try{capture();}catch(Exception e){toast("Aucune application photo disponible");}
  });});
 }
 void add(Scan scan,int mode,Runnable then){
  work(()->{
   Bitmap b=scan.render(mode,PAGE);
   File tmp=File.createTempFile("page",".part",draft);
   try{
    jpeg(b,tmp,90);
    if(!tmp.renameTo(new File(draft,System.currentTimeMillis()+".jpg")))throw new IOException();
    prefs.edit().putInt("mode",mode).apply();
    Capture.file(this).delete();return "Page ajoutée";
   }finally{b.recycle();tmp.delete();}
  },then);
 }
 static void jpeg(Bitmap b,File target,int quality)throws IOException{
  try(FileOutputStream out=new FileOutputStream(target)){
   if(!b.compress(Bitmap.CompressFormat.JPEG,quality,out))throw new IOException();
   out.getFD().sync();
  }
 }
 String pdf(File[] pages,String title,boolean compact)throws Exception{
  File target=Exchange.next(folder,title),tmp=File.createTempFile("pdf",".part",folder);
  List<File> images=new ArrayList<>();
  try{
   for(File page:pages){
    if(!compact){images.add(page);continue;}
    File small=File.createTempFile("compact",".part",folder);images.add(small);
    Bitmap b=Scan.read(ImageDecoder.createSource(page),COMPACT);
    try{jpeg(b,small,70);}finally{b.recycle();}
   }
   Pdf.write(tmp,title,images);
   // Le brouillon n'est supprimé qu'une fois le PDF relu avec toutes ses pages
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(tmp,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer check=new PdfRenderer(fd)){
    if(check.getPageCount()!=pages.length)throw new IOException("PDF incomplet");
   }
   if(!tmp.renameTo(target))throw new IOException();
  }finally{
   tmp.delete();
   if(compact)for(File small:images)small.delete();
  }
  for(File file:pages)file.delete();
  return String.format(Locale.FRANCE,"PDF enregistré · %.2f Mo",target.length()/1048576.0);
 }
 interface Task{String run()throws Exception;}
 void work(Task job){work(job,()->{});}
 void work(Task job,Runnable then){
  busy=true;screen("Traitement…");label("Gardez OFF ouvert pendant cette opération.",15);
  io.execute(()->{
   String message;boolean ok=false;
   try{message=job.run();ok=true;}
   catch(Exception|OutOfMemoryError e){
    android.util.Log.w("OFF","Opération",e);
    message="Opération interrompue. Vérifiez l’espace de stockage.";
   }
   String text=message;boolean success=ok;
   ui.post(()->{busy=false;if(!isDestroyed()){library();toast(text);if(success)then.run();}});
  });
 }
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==PHOTO)revokeUriPermission(Capture.URI,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
  if(result!=RESULT_OK||folder==null)return;
  if(request==PHOTO)open(ImageDecoder.createSource(Capture.file(this)));
  if(data==null)return;
  if(request==IMPORT){
   imports.clear();
   ClipData many=data.getClipData();
   if(many!=null)for(int i=0;i<many.getItemCount();i++)imports.add(many.getItemAt(i).getUri());
   else if(data.getData()!=null)imports.add(data.getData());
   next();
  }
  if(request==SAVE&&data.getData()!=null){
   File f=new File(folder,prefs.getString("export",""));Uri dest=data.getData();
   if(f.isFile())work(()->Exchange.copy(getContentResolver(),f,dest));
  }
 }
}
