package app.off.local;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.core.resolutionselector.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

/** Appareil photo de OFF : cadre posé en direct sur la feuille, modes de scan, pages à la suite. */
public class Camera extends ComponentActivity {
 private static final String[] MODES={"document","id","book","board","photo"},NAMES={"Document","Carte d’identité","Livre","Tableau","Photo"};
 private static final int TEAL=0xff14b8a6;
 private final ExecutorService look=Executors.newSingleThreadExecutor(),work=Executors.newSingleThreadExecutor();
 private String mode="document";
 private int taken,pending;
 private boolean auto,flash,leaving,shooting;
 private float[] last;private int steady;
 private ImageCapture capture;
 private Frame frame;private TextView hint,done,autoButton,flashButton;private View shutter,white;private LinearLayout modes;private FrameLayout root;

 private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
 @Override protected void onCreate(Bundle b){
  super.onCreate(b);
  String asked=b!=null?b.getString("mode"):getIntent().getStringExtra("mode");
  if(asked!=null&&java.util.Arrays.asList(MODES).contains(asked))mode=asked;
  auto=getSharedPreferences("camera",0).getBoolean("auto",false);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
  root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  setContentView(root);
  if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)start();
  else requestPermissions(new String[]{Manifest.permission.CAMERA},1);
 }
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("mode",mode);}
 @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
  super.onRequestPermissionsResult(code,names,results);
  if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED){start();return;}
  root.removeAllViews();
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER);box.setPadding(dp(28),0,dp(28),0);
  TextView t=text("OFF a besoin de l’appareil photo pour scanner. Les images restent sur ce téléphone.",17);t.setGravity(Gravity.CENTER);box.addView(t);
  box.addView(pill("Ouvrir les réglages",()->{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null)));finish();}),margins(24));
  box.addView(pill("Importer des images",()->leave("gallery")),margins(12));
  box.addView(pill("Retour",this::finish),margins(12));
  root.addView(box,new FrameLayout.LayoutParams(-1,-1));
 }
 private LinearLayout.LayoutParams margins(int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.topMargin=dp(top);return p;}
 private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(size);return t;}
 private static GradientDrawable shape(int color,float radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(radius);return g;}
 private TextView pill(String s,Runnable tap){
  TextView t=text(s,15);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));t.setPadding(dp(16),0,dp(16),0);
  t.setBackground(shape(0x66303a48,dp(24)));t.setClickable(true);t.setOnClickListener(v->tap.run());return t;
 }

 private void start(){
  root.removeAllViews();
  LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(10),dp(8),dp(10),dp(8));
  TextView close=pill("✕",()->{if(taken>0)leave("done");else finish();});close.setContentDescription("Fermer");top.addView(close);
  top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
  flashButton=pill("",()->{flash=!flash;labels();if(capture!=null)capture.setFlashMode(flash?ImageCapture.FLASH_MODE_ON:ImageCapture.FLASH_MODE_OFF);});top.addView(flashButton);
  autoButton=pill("",()->{auto=!auto;steady=0;getSharedPreferences("camera",0).edit().putBoolean("auto",auto).apply();labels();});
  LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-2,-2);gap.leftMargin=dp(8);top.addView(autoButton,gap);
  page.addView(top);

  FrameLayout view=new FrameLayout(this);
  PreviewView preview=new PreviewView(this);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
  // Mode compatible : la vue suit exactement le même cadrage que l'analyse
  preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
  view.addView(preview,new FrameLayout.LayoutParams(-1,-1));
  frame=new Frame(this);view.addView(frame,new FrameLayout.LayoutParams(-1,-1));
  white=new View(this);white.setBackgroundColor(Color.WHITE);white.setAlpha(0);view.addView(white,new FrameLayout.LayoutParams(-1,-1));
  hint=text("",15);hint.setBackground(shape(0xaa101724,dp(18)));hint.setPadding(dp(16),dp(9),dp(16),dp(9));hint.setGravity(Gravity.CENTER);
  FrameLayout.LayoutParams h=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);h.bottomMargin=dp(14);view.addView(hint,h);
  page.addView(view,new LinearLayout.LayoutParams(-1,0,1));

  HorizontalScrollView strip=new HorizontalScrollView(this);strip.setHorizontalScrollBarEnabled(false);strip.setFillViewport(true);
  modes=new LinearLayout(this);modes.setGravity(Gravity.CENTER);
  for(int i=0;i<MODES.length;i++){
   String m=MODES[i];TextView t=text(NAMES[i],15);t.setPadding(dp(13),0,dp(13),0);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));t.setTag(m);
   t.setOnClickListener(v->{
    if(taken>0||pending>0){Toast.makeText(this,"Termine ce scan avant de changer de mode",Toast.LENGTH_SHORT).show();return;}
    mode=m;last=null;steady=0;labels();
   });
   modes.addView(t);
  }
  strip.addView(modes);page.addView(strip);

  LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER);bar.setPadding(dp(12),dp(8),dp(12),dp(18));
  FrameLayout left=new FrameLayout(this),middle=new FrameLayout(this),right=new FrameLayout(this);
  left.addView(pill("Importer",()->leave("gallery")),new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
  shutter=new View(this);GradientDrawable ring=shape(Color.WHITE,dp(38));ring.setStroke(dp(5),TEAL);shutter.setBackground(ring);shutter.setContentDescription("Prendre la photo");
  shutter.setClickable(true);shutter.setOnClickListener(v->shoot());middle.addView(shutter,new FrameLayout.LayoutParams(dp(76),dp(76),Gravity.CENTER));
  done=pill("Terminer",()->leave("done"));done.setBackground(shape(TEAL,dp(24)));done.setTextColor(0xff06231f);right.addView(done,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
  for(FrameLayout f:new FrameLayout[]{left,middle,right})bar.addView(f,new LinearLayout.LayoutParams(0,dp(80),1));
  page.addView(bar);root.addView(page,new FrameLayout.LayoutParams(-1,-1));
  labels();bind(preview);
 }
 private void labels(){
  flashButton.setText(flash?"Flash activé":"Flash");flashButton.setTextColor(flash?TEAL:Color.WHITE);
  autoButton.setText(auto?"Auto activé":"Auto");autoButton.setTextColor(auto?TEAL:Color.WHITE);
  for(int i=0;i<modes.getChildCount();i++){
   TextView t=(TextView)modes.getChildAt(i);boolean on=mode.equals(t.getTag());
   t.setTextColor(on?TEAL:0xffc3ccd8);t.setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);t.setSelected(on);
  }
  int count=taken+pending;
  done.setText(count>0?"Terminer ("+count+")":"Terminer");done.setVisibility(count>0?View.VISIBLE:View.INVISIBLE);
  say(last!=null);
 }
 private void say(boolean found){
  String s;
  if(leaving)s="Préparation des pages…";
  else if(mode.equals("id"))s=(taken+pending)%2==0?"Recto : cadre la carte":"Verso : retourne la carte";
  else if(mode.equals("photo"))s="Cadre librement";
  else if(found)s=auto?"Ne bouge plus…":"Feuille trouvée";
  else s=mode.equals("book")?"Cadre la double page":mode.equals("board")?"Cadre le tableau":"Cherche la feuille…";
  if(!s.contentEquals(hint.getText()))hint.setText(s);
 }
 private void bind(PreviewView view){
  ListenableFuture<ProcessCameraProvider> future=ProcessCameraProvider.getInstance(this);
  future.addListener(()->{
   if(isDestroyed())return;
   try{
    ResolutionSelector ratio=new ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build();
    Preview preview=new Preview.Builder().setResolutionSelector(ratio).build();preview.setSurfaceProvider(view.getSurfaceProvider());
    capture=new ImageCapture.Builder().setResolutionSelector(ratio).setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95).build();
    ImageAnalysis analysis=new ImageAnalysis.Builder().setResolutionSelector(ratio).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
    analysis.setAnalyzer(look,this::analyze);
    ProcessCameraProvider provider=future.get();provider.unbindAll();
    CameraSelector back=CameraSelector.DEFAULT_BACK_CAMERA;
    provider.bindToLifecycle(this,provider.hasCamera(back)?back:CameraSelector.DEFAULT_FRONT_CAMERA,preview,capture,analysis);
   }catch(Exception e){
    android.util.Log.w("OFF","Caméra",e);hint.setText("Appareil photo indisponible. Utilise Importer.");shutter.setEnabled(false);
   }
  },ContextCompat.getMainExecutor(this));
 }
 private void analyze(ImageProxy image){
  float[] found=null;float ratio=.75f;
  try{
   int turn=image.getImageInfo().getRotationDegrees(),iw=image.getWidth(),ih=image.getHeight(),step=Math.max(1,(int)Math.ceil(Math.max(iw,ih)/320.));
   int sw=iw/step,sh=ih/step,w=turn%180==0?sw:sh,h=turn%180==0?sh:sw;ratio=(float)w/h;
   if(!mode.equals("photo")){
    ImageProxy.PlaneProxy plane=image.getPlanes()[0];ByteBuffer y=plane.getBuffer();int stride=plane.getRowStride(),px=plane.getPixelStride();
    byte[] gray=new byte[w*h];
    for(int r=0;r<sh;r++)for(int c=0;c<sw;c++){
     byte v=y.get(r*step*stride+c*step*px);int nx,ny;
     switch(turn){case 90:nx=sh-1-r;ny=c;break;case 180:nx=sw-1-c;ny=sh-1-r;break;case 270:nx=r;ny=sw-1-c;break;default:nx=c;ny=r;}
     gray[ny*w+nx]=v;
    }
    found=Scan.corners(gray,w,h);
   }
  }catch(RuntimeException e){android.util.Log.w("OFF","Analyse",e);}
  finally{image.close();}
  float[] q=found;float shape=ratio;
  runOnUiThread(()->{
   if(isDestroyed()||leaving)return;
   float move=1;
   if(q!=null&&last!=null){move=0;for(int i=0;i<8;i++)move=Math.max(move,Math.abs(q[i]-last[i]));}
   // Le cadre suit la feuille sans trembler
   if(q!=null&&move<.08f)for(int i=0;i<8;i++)q[i]=last[i]*.6f+q[i]*.4f;
   last=q;steady=q!=null&&move<.02f?steady+1:0;
   frame.show(q,shape);say(q!=null);
   if(auto&&steady>=14&&!shooting){steady=-20;shoot();}
  });
 }
 private void shoot(){
  if(capture==null||shooting||leaving)return;
  shooting=true;shutter.setEnabled(false);
  File f=Session.photo(this);String m=mode;
  white.setAlpha(.8f);ObjectAnimator.ofFloat(white,"alpha",0).setDuration(220).start();
  capture.takePicture(new ImageCapture.OutputFileOptions.Builder(f).build(),ContextCompat.getMainExecutor(this),new ImageCapture.OnImageSavedCallback(){
   @Override public void onImageSaved(ImageCapture.OutputFileResults r){
    shooting=false;shutter.setEnabled(true);pending++;labels();
    Context app=getApplicationContext();
    work.execute(()->{
     boolean ok=false;
     try{Session.add(app,f,m);ok=true;}catch(Exception|OutOfMemoryError e){android.util.Log.w("OFF","Page",e);f.delete();}
     boolean saved=ok;
     runOnUiThread(()->{
      pending--;if(saved)taken++;else Toast.makeText(app,"Photo non enregistrée. Recommence.",Toast.LENGTH_LONG).show();
      if(isDestroyed())return;
      labels();
      if(m.equals("id")&&taken==2&&pending==0)leave("done");
      else if(leaving&&pending==0)end("done");
     });
    });
   }
   @Override public void onError(ImageCaptureException e){
    android.util.Log.w("OFF","Photo",e);shooting=false;shutter.setEnabled(true);f.delete();
    Toast.makeText(Camera.this,"Photo impossible. Recommence.",Toast.LENGTH_LONG).show();
   }
  });
 }
 private void leave(String how){
  if(how.equals("done")&&pending>0){leaving=true;labels();return;}
  end(how);
 }
 private void end(String how){setResult(RESULT_OK,new Intent().putExtra("how",how).putExtra("mode",mode));finish();}
 @Override protected void onDestroy(){super.onDestroy();look.shutdown();work.shutdown();}

 /** Cadre dessiné sur l'aperçu, centré et ajusté comme lui. */
 private static final class Frame extends View{
  private float[] q;private float ratio=.75f;private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),line=new Paint(Paint.ANTI_ALIAS_FLAG);
  Frame(Context c){super(c);fill.setColor(0x4014b8a6);line.setColor(TEAL);line.setStyle(Paint.Style.STROKE);line.setStrokeJoin(Paint.Join.ROUND);line.setStrokeWidth(3*c.getResources().getDisplayMetrics().density);}
  void show(float[] q,float ratio){this.q=q;this.ratio=ratio;invalidate();}
  @Override protected void onDraw(Canvas c){
   if(q==null)return;
   float w=Math.min(getWidth(),getHeight()*ratio),h=w/ratio,x=(getWidth()-w)/2,y=(getHeight()-h)/2;
   Path p=new Path();
   for(int i=0;i<8;i+=2){float px=x+q[i]*w,py=y+q[i+1]*h;if(i==0)p.moveTo(px,py);else p.lineTo(px,py);}
   p.close();c.drawPath(p,fill);c.drawPath(p,line);
  }
 }
}
