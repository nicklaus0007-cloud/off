package app.off.local;

import android.graphics.*;
import java.io.*;

/** Image : lecture, détection de la feuille, redressement et filtres. Coins en proportions de l'image (0 à 1). */
final class Scan {
 static final float[] FULL={0,0,1,0,1,1,0,1};
 private static boolean loaded;
 private static synchronized boolean engine(){
  if(!loaded)try{System.loadLibrary("off_lib");loaded=true;}catch(UnsatisfiedLinkError e){return false;}
  return true;
 }
 private static native float[] detectCorners(byte[] gray,int width,int height);
 private static native boolean cleanPage(int[] pixels,int width,int height,int mode);

 /** Coins trouvés dans une image de luminance réduite (512 px au plus), ou null. */
 static float[] corners(byte[] gray,int w,int h){
  if(w<32||h<32||!engine())return null;
  float[] p=detectCorners(gray,w,h);
  if(p==null||p.length!=8)return null;
  float[] c=new float[8];
  for(int i=0;i<8;i+=2){
   // Légèrement à l'intérieur de la feuille, pour ne pas garder un liseré du fond
   c[i]=clamp((p[i]+.5f+(i==0||i==6?.6f:-.6f))/w);
   c[i+1]=clamp((p[i+1]+.5f+(i<4?.6f:-.6f))/h);
  }
  return valid(c)?c:null;
 }
 static float[] corners(Bitmap page){
  float scale=Math.min(1f,400f/Math.max(page.getWidth(),page.getHeight()));
  int w=Math.round(page.getWidth()*scale),h=Math.round(page.getHeight()*scale);
  if(w<32||h<32)return null;
  Bitmap small=Bitmap.createScaledBitmap(page,w,h,true);
  int[] pixels=new int[w*h];small.getPixels(pixels,0,w,0,0,w,h);
  if(small!=page)small.recycle();
  byte[] gray=new byte[w*h];
  for(int i=0;i<gray.length;i++){
   int c=pixels[i];
   gray[i]=(byte)((77*Color.red(c)+150*Color.green(c)+29*Color.blue(c))>>8);
  }
  return corners(gray,w,h);
 }
 private static float clamp(float v){return Math.max(0,Math.min(1,v));}

 /** Les quatre coins forment-ils un quadrilatère convexe, dans l'ordre ? */
 static boolean valid(float[] p){
  if(p==null||p.length!=8)return false;
  for(float v:p)if(!(v>=0&&v<=1))return false;
  for(int i=0;i<8;i+=2){
   int j=(i+2)%8,k=(i+4)%8;
   if((p[j]-p[i])*(p[k+1]-p[j+1])-(p[j+1]-p[i+1])*(p[k]-p[j])<.002f)return false;
  }
  return true;
 }
 static Bitmap read(ImageDecoder.Source src,int limit)throws IOException{
  return ImageDecoder.decodeBitmap(src,(d,i,s)->{
   int w=i.getSize().getWidth(),h=i.getSize().getHeight();
   double scale=Math.min(1.,(double)limit/Math.max(w,h));
   d.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
   d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
  });
 }
 static Bitmap read(File f,int limit)throws IOException{return read(ImageDecoder.createSource(f),limit);}

 /** Nombre de filtres : 0 original, 1 gris, 2 magique, 3 noir et blanc, 4 éclaircir, 5 améliorer, 6 sans ombre,
  *  7 éco, 8 inverser, 9 sans filigrane, 10 sans stylo couleur. Mêmes numéros dans cleanup.rs et app.js. */
 static final int FILTERS=11;
 /** Redresse et filtre. */
 static Bitmap render(Bitmap page,float[] corners,int filter,int turn,int limit){
  if(!valid(corners))throw new IllegalArgumentException("Coins invalides");
  float[] p=new float[8];
  for(int i=0;i<8;i+=2){p[i]=corners[i]*page.getWidth();p[i+1]=corners[i+1]*page.getHeight();}
  double wide=Math.max(side(p,0,2),side(p,6,4)),high=Math.max(side(p,0,6),side(p,2,4));
  double scale=Math.min(1,limit/Math.max(wide,high));
  int w=Math.max(1,(int)Math.round(wide*scale)),h=Math.max(1,(int)Math.round(high*scale));
  Matrix m=new Matrix();
  if(!m.setPolyToPoly(p,0,new float[]{0,0,w,0,w,h,0,h},0,4))throw new IllegalArgumentException("Coins invalides");
  Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(b);c.drawColor(Color.WHITE);
  Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  if(filter==1){
   ColorMatrix cm=new ColorMatrix();cm.setSaturation(0);
   paint.setColorFilter(new ColorMatrixColorFilter(cm));
  }
  c.drawBitmap(page,m,paint);
  if(filter>=2){
   int[] pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);
   if(!engine()||!cleanPage(pixels,w,h,filter))throw new IllegalStateException("Filtre indisponible");
   b.setPixels(pixels,0,w,0,0,w,h);
  }
  if(turn%360==0)return b;
  Matrix r=new Matrix();r.postRotate(turn);
  Bitmap turned=Bitmap.createBitmap(b,0,0,w,h,r,true);
  if(turned!=b)b.recycle();
  return turned;
 }
 private static double side(float[] p,int i,int j){return Math.hypot(p[i]-p[j],p[i+1]-p[j+1]);}

 static void jpeg(Bitmap b,File target,int quality)throws IOException{
  try(FileOutputStream out=new FileOutputStream(target)){
   if(!b.compress(Bitmap.CompressFormat.JPEG,quality,out))throw new IOException("Écriture impossible");
   out.getFD().sync();
  }
 }
}
