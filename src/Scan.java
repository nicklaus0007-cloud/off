package app.off.local;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;

final class Scan extends View {
 Bitmap page;
 final float[] corners=new float[8];
 final Paint pen=new Paint(3);
 int active;
 final float unit;
 Scan(Context c,Bitmap b){super(c);page=b;unit=c.getResources().getDisplayMetrics().density;reset();}
 private static boolean engine(){
  try{System.loadLibrary("off_lib");return true;}catch(UnsatisfiedLinkError e){return false;}
 }
 private static native int[] detectCorners(byte[] gray,int width,int height);
 boolean autoCrop(){
  int width=page.getWidth(),height=page.getHeight();
  float scale=Math.min(1f,400f/Math.max(width,height));
  int w=Math.round(width*scale),h=Math.round(height*scale);
  if(w<32||h<32)return false;
  Bitmap sample=Bitmap.createScaledBitmap(page,w,h,true);
  int[] pixels=new int[w*h];
  sample.getPixels(pixels,0,w,0,0,w,h);
  if(sample!=page)sample.recycle();
  byte[] gray=new byte[w*h];
  for(int i=0;i<gray.length;i++){
   int c=pixels[i];
   gray[i]=(byte)((77*Color.red(c)+150*Color.green(c)+29*Color.blue(c))>>8);
  }
  if(!engine())return false;
  int[] points=detectCorners(gray,w,h);
  if(points==null||points.length!=8)return false;
  for(int i=0;i<8;i+=2){
   // Légèrement à l'intérieur de la feuille, pour ne pas garder un liseré du fond
   float x=points[i]+(i==0||i==6?1:0);
   float y=points[i+1]+(i<4?1:0);
   corners[i]=Math.max(0,Math.min(width,x*width/w));
   corners[i+1]=Math.max(0,Math.min(height,y*height/h));
  }
  invalidate();return true;
 }
 static Bitmap read(ImageDecoder.Source src,int limit)throws IOException{
  return ImageDecoder.decodeBitmap(src,(d,i,s)->{
   int w=i.getSize().getWidth(),h=i.getSize().getHeight();
   double scale=Math.min(1.,(double)limit/Math.max(w,h));
   d.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
   d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
  });
 }
 void reset(){
  float w=page.getWidth(),h=page.getHeight();
  System.arraycopy(new float[]{0,0,w,0,w,h,0,h},0,corners,0,8);invalidate();
 }
 Matrix fit(){
  Matrix m=new Matrix();
  m.setRectToRect(new RectF(0,0,page.getWidth(),page.getHeight()),new RectF(16*unit,16*unit,getWidth()-16*unit,getHeight()-16*unit),Matrix.ScaleToFit.CENTER);
  return m;
 }
 protected void onDraw(Canvas c){
  Matrix m=fit();c.drawBitmap(page,m,null);
  float[] p=corners.clone();m.mapPoints(p);
  pen.setColor(0xff009c94);pen.setStrokeWidth(2*unit);
  for(int i=0;i<8;i+=2){
   c.drawLine(p[i],p[i+1],p[(i+2)%8],p[(i+3)%8],pen);
   c.drawCircle(p[i],p[i+1],10*unit,pen);
  }
 }
 public boolean onTouchEvent(MotionEvent e){
  getParent().requestDisallowInterceptTouchEvent(true);
  Matrix inv=new Matrix();fit().invert(inv);
  float[] p={e.getX(),e.getY()};inv.mapPoints(p);
  if(e.getAction()==0){
   double min=Double.MAX_VALUE;
   for(int i=0;i<8;i+=2){
    double d=Math.hypot(p[0]-corners[i],p[1]-corners[i+1]);
    if(d<min){min=d;active=i;}
   }
  }
  if(e.getAction()==2){
   corners[active]=Math.min(page.getWidth(),Math.max(0,p[0]));
   corners[active+1]=Math.min(page.getHeight(),Math.max(0,p[1]));invalidate();
  }
  return true;
 }
 int side(int i,int j){return (int)Math.hypot(corners[i]-corners[j],corners[i+1]-corners[j+1]);}
 private static native boolean cleanPage(int[] pixels,int width,int height,int mode);
 /** Les quatre coins forment-ils un quadrilatère convexe, dans l'ordre ? */
 boolean valid(){
  float[] p=corners;
  for(int i=0;i<8;i+=2){
   int j=(i+2)%8,k=(i+4)%8;
   if((p[j]-p[i])*(p[k+1]-p[j+1])-(p[j+1]-p[i+1])*(p[k]-p[j])<100)return false;
  }
  return true;
 }
 /** Redresse et filtre la page. À appeler hors du fil de l'interface. */
 Bitmap render(int mode,int limit){
  float[] p=corners;
  if(!valid())throw new IllegalArgumentException();
  int w=Math.max(side(0,2),side(6,4)),h=Math.max(side(0,6),side(2,4));
  float scale=Math.min(1f,(float)limit/Math.max(w,h));
  w=Math.max(1,Math.round(w*scale));h=Math.max(1,Math.round(h*scale));
  Matrix m=new Matrix();
  if(!m.setPolyToPoly(p,0,new float[]{0,0,w,0,w,h,0,h},0,4))throw new IllegalArgumentException();
  Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(b);c.drawColor(Color.WHITE);
  Paint paint=new Paint(3);
  if(mode==1){
   ColorMatrix cm=new ColorMatrix();cm.setSaturation(0);
   paint.setColorFilter(new ColorMatrixColorFilter(cm));
  }
  c.drawBitmap(page,m,paint);
  if(mode==2||mode==3){
   int[] pixels=new int[w*h];
   b.getPixels(pixels,0,w,0,0,w,h);
   if(!engine()||!cleanPage(pixels,w,h,mode))throw new IllegalStateException("Filtre indisponible");
   b.setPixels(pixels,0,w,0,0,w,h);
  }
  return b;
 }
}
