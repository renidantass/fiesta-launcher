package br.com.painel.auto;

import android.content.res.AssetFileDescriptor;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Atlas {
    final Mapa map;
    final int border=160;
    Bitmap image;
    int level=-1;
    boolean dark,rendering;
    double originX,originY;
    String error="";
    AssetFileDescriptor arquivo;
    FileInputStream entrada;
    BaseSP base;
    Atlas(Mapa m){map=m;}
    synchronized BaseSP base()throws IOException{
        if(base!=null)return base;
        AssetFileDescriptor fd=map.host.getAssets().openFd("sp.bin");
        FileInputStream in=new FileInputStream(fd.getFileDescriptor());
        try{
            BaseSP db=new BaseSP(in.getChannel(),fd.getStartOffset());
            arquivo=fd;entrada=in;base=db;
            return db;
        }catch(IOException|RuntimeException e){
            try{in.close();}catch(IOException ignored){}
            try{fd.close();}catch(IOException ignored){}
            throw e;
        }
    }
    synchronized void fechar(){
        base=null;
        if(entrada!=null)try{entrada.close();}catch(IOException ignored){}
        entrada=null;
        if(arquivo!=null)try{arquivo.close();}catch(IOException ignored){}
        arquivo=null;
    }
    void draw(Canvas screen,double x,double y,int z,int size){
        int w=map.getWidth(),h=map.getHeight();
        double world=(double)size*(1<<z);
        float dx=(float)((originX-x)*world),dy=(float)((originY-y)*world);
        boolean night=map.host.night;
        if(level==z&&night==dark&&image!=null){
            screen.drawBitmap(image,dx-border,dy-border,null);
            if(Math.abs(dx)<border-6&&Math.abs(dy)<border-6&&image.getWidth()==w+2*border&&image.getHeight()==h+2*border)return;
        }else{
            screen.drawText(error.isEmpty()?"Abrindo mapa de SP…":error,w/2,h/2,map.paint);
        }
        java.util.concurrent.ExecutorService worker=map.pool;
        if(worker==null||rendering||!error.isEmpty())return;
        rendering=true;
        worker.execute(()->{
            Bitmap result=null;
            try{
                result=new Frame(x,y,z,size,w+border*2,h+border*2,night).render(base());
            }catch(IOException|RuntimeException e){android.util.Log.w("Fiesta","Mapa SP",e);}
            Bitmap ready=result;
            map.host.runOnUiThread(()->{
                if(worker!=map.pool)return;
                rendering=false;
                if(ready!=null){Bitmap antiga=image;image=ready;level=z;dark=night;originX=x;originY=y;if(antiga!=null&&antiga!=ready)antiga.recycle();}
                else error="Não foi possível abrir o mapa local";
                map.invalidate();
            });
        });
    }
    static final class Label {
        float x,y,angle;int type;String text;
        Label(float x,float y,float a,int k,String s){this.x=x;this.y=y;angle=a;type=k;text=s;}
    }
    static final class Frame {
        final int w,h,z,grid;
        final double x,y,ratio;
        final boolean dark;
        final float scale;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final List<Label> labels=new ArrayList<>();
        final Path[] paths=new Path[10];
        final Set<String> seen=new HashSet<>();
        Frame(double nx,double ny,int zoom,int size,int width,int height,boolean night){
            x=nx*BaseSP.WORLD;y=ny*BaseSP.WORLD;z=zoom;w=width;h=height;dark=night;
            scale=size/256f;ratio=(double)size*(1<<z)/BaseSP.WORLD;
            grid=z<10?8:z<13?11:14;
            for(int i=0;i<paths.length;i++)paths[i]=new Path();
        }
        void load(byte[] data){
            ByteBuffer b=ByteBuffer.wrap(data);
            while(b.hasRemaining()){
                int k=b.get()&255,len=b.get()&255,n=b.get()&255,at=b.position();
                b.position(at+len);
                if((k==6&&z<15)||(k==5&&z<13)||(k==4&&z<11)||(k==2&&z<8)||(k==14&&z<15)){
                    b.position(b.position()+8*n);continue;
                }
                float lastX=0,lastY=0,lx=0,ly=0,angle=0,best=0;
                boolean in=false;
                for(int j=0;j<n;j++){
                    float px=(float)((b.getInt()-x)*ratio+w/2),py=(float)((b.getInt()-y)*ratio+h/2);
                    if(k>=10){lx=px;ly=py;continue;}
                    if(j>0&&Math.max(px,lastX)>=0&&Math.min(px,lastX)<=w&&Math.max(py,lastY)>=0&&Math.min(py,lastY)<=h){
                        if(!in)paths[k].moveTo(lastX,lastY);
                        paths[k].lineTo(px,py);in=true;
                        float d=(float)Math.hypot(px-lastX,py-lastY);
                        if(d>best){
                            best=d;lx=(px+lastX)/2;ly=(py+lastY)/2;
                            angle=(float)Math.toDegrees(Math.atan2(py-lastY,px-lastX));
                            if(angle>90)angle-=180;if(angle< -90)angle+=180;
                        }
                    }else in=false;
                    lastX=px;lastY=py;
                }
                if(len==0||lx<0||ly<0||lx>w||ly>h)continue;
                if(k<10&&(k>=6||best<36*scale||z<10||k>2&&z<14))continue;
                String name=new String(data,at,len,java.nio.charset.StandardCharsets.UTF_8);
                if(seen.add(name))labels.add(new Label(lx,ly,angle,k,name));
            }
        }
        Bitmap render(BaseSP db)throws IOException{
            int step=1<<(27-grid);
            for(int i=(int)((x-w/(2*ratio))/step);i<=(x+w/(2*ratio))/step;i++)
            for(int j=(int)((y-h/(2*ratio))/step);j<=(y+h/(2*ratio))/step;j++){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                byte[] data=db.cell(grid,i,j);if(data!=null)load(data);
            }
            Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565);
            Canvas c=new Canvas(result);c.drawColor(dark?0xff111e2e:0xffe3eae6);
            pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            for(int k:new int[]{7,9,6,5,4,3,2,1}){
                float width=scale*(k==7?2.2f:k==9?1.5f:Math.max(1,(7-k)*.62f+Math.max(0,z-13)*1.55f-(k==6?2:0)));
                pen.setStyle(Paint.Style.STROKE);
                if(k<=6&&z>=12){
                    pen.setColor(dark?0xff0c1727:0xffbac9d1);pen.setStrokeWidth(width+1.8f*scale);c.drawPath(paths[k],pen);
                }
                pen.setColor(k==7?(dark?0xff275785:0xff80c4e6):k==9?0xff829b9f:k<=2?(dark?0xffdb984c:0xffeda64b):k<=4?(dark?0xff577ca3:0xfffff9db):(dark?0xff364e6b:0xffffffff));
                pen.setStrokeWidth(width);c.drawPath(paths[k],pen);
            }
            Collections.sort(labels,(a,b)->Integer.compare(a.type<10?a.type+15:a.type,b.type<10?b.type+15:b.type));
            ArrayList<RectF> boxes=new ArrayList<>();
            pen.setTextAlign(Paint.Align.CENTER);
            for(Label l:labels){
                boolean city=l.type>=10;
                pen.setTypeface(l.type==10?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
                pen.setTextSize(scale*(l.type==10?19:city?16:14));
                float tw=pen.measureText(l.text)/2+6,th=pen.getTextSize()*.75f;
                float sin=Math.abs((float)Math.sin(Math.toRadians(l.angle))),cos=Math.abs((float)Math.cos(Math.toRadians(l.angle)));
                float a=tw*cos+th*sin,b=th*cos+tw*sin;
                RectF box=new RectF(l.x-a,l.y-b,l.x+a,l.y+b);
                boolean ok=true;for(RectF other:boxes)if(RectF.intersects(box,other)){ok=false;break;}
                if(!ok)continue;
                boxes.add(box);c.save();c.rotate(l.angle,l.x,l.y);
                pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(3*scale);pen.setColor(dark?0xff111e2e:Color.WHITE);
                c.drawText(l.text,l.x,l.y+th*.48f,pen);
                pen.setStyle(Paint.Style.FILL);pen.setColor(dark?0xffe2eeff:0xff203c53);
                c.drawText(l.text,l.x,l.y+th*.48f,pen);c.restore();
            }
            return result;
        }
    }
}
