package app.odf.local;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;

final class Scan extends View {
 Bitmap page;
 final float[] corners=new float[8];
 final Paint pen=new Paint(3);
 int active;
 Scan(Context c,Bitmap b){super(c);page=b;reset();}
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
  m.setRectToRect(new RectF(0,0,page.getWidth(),page.getHeight()),new RectF(20,20,getWidth()-20,getHeight()-20),Matrix.ScaleToFit.CENTER);
  return m;
 }
 protected void onDraw(Canvas c){
  Matrix m=fit();c.drawBitmap(page,m,null);
  float[] p=corners.clone();m.mapPoints(p);
  pen.setColor(0xff00c895);pen.setStrokeWidth(5);
  for(int i=0;i<8;i+=2){
   c.drawLine(p[i],p[i+1],p[(i+2)%8],p[(i+3)%8],pen);
   c.drawCircle(p[i],p[i+1],15,pen);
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
 Bitmap render(boolean mono){
  float[] p=corners;
  for(int i=0;i<8;i+=2){
   int j=(i+2)%8,k=(i+4)%8;
   if((p[j]-p[i])*(p[k+1]-p[j+1])-(p[j+1]-p[i+1])*(p[k]-p[j])<100)throw new IllegalArgumentException();
  }
  int w=Math.max(side(0,2),side(6,4)),h=Math.max(side(0,6),side(2,4));
  Matrix m=new Matrix();
  if(!m.setPolyToPoly(p,0,new float[]{0,0,w,0,w,h,0,h},0,4))throw new IllegalArgumentException();
  Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(b);c.drawColor(Color.WHITE);
  Paint paint=new Paint(3);
  if(mono){
   ColorMatrix cm=new ColorMatrix();cm.setSaturation(0);
   paint.setColorFilter(new ColorMatrixColorFilter(cm));
  }
  c.drawBitmap(page,m,paint);return b;
 }
}
