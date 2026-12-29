package br.com.painel.auto;

import android.graphics.*;
import android.location.*;
import android.os.*;
import android.view.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;


final class Mapa extends View {
    final Painel host;
    final LocationManager gps;
    final Localizador locator;
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    final Atlas atlas=new Atlas(this);
    ExecutorService pool;
    Location fix;
    int zoom=16,overview=6;
    boolean located(){return fix!=null&&fix.getLatitude()>=-25.5&&fix.getLatitude()<=-19.6&&fix.getLongitude()>=-53.2&&fix.getLongitude()<=-44;}
    View centerButton;
    boolean free;
    double focusX,focusY;
    float originX,originY,prevX,prevY;
    int size(){return Math.max(128,host.u(256));}
    int level(){return located()?zoom:overview;}
    void center(){
        free=false;if(!located())overview=6;else zoom=host.prefs().getInt("zoom",16);
        if(centerButton!=null)centerButton.setVisibility(GONE);
        invalidate();
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN)pinch=false;
        if(e.getPointerCount()>1){
            float d=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
            if(!pinch){cancelLongPress();setPressed(false);span=d;pinch=true;}
            if(span>0&&(d>span*1.45f||d<span*.69f)){adjust(d>span?1:-1);span=d;}
            return true;
        }
        if(pinch){dragging=false;return true;}
        if(action==MotionEvent.ACTION_DOWN){
            originX=prevX=e.getX();originY=prevY=e.getY();dragging=false;
        }
        if(action==MotionEvent.ACTION_MOVE){
            if(!dragging&&Math.hypot(e.getX()-originX,e.getY()-originY)>ViewConfiguration.get(host).getScaledTouchSlop()){
                dragging=true;cancelLongPress();setPressed(false);
            }
            if(dragging){
                free=true;centerButton.setVisibility(VISIBLE);
                double span=(double)size()*(1<<level());
                focusX=(focusX+(prevX-e.getX())/span+1)%1;
                focusY=Math.max(0,Math.min(1,focusY+(prevY-e.getY())/span));
                focusX=Math.max(126.8/360,Math.min(136.0/360,focusX));
                focusY=Math.max(.5555,Math.min(.5735,focusY));
                prevX=e.getX();prevY=e.getY();invalidate();return true;
            }
        }
        if(dragging&&(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)){
            dragging=false;
            MotionEvent cancel=MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);super.onTouchEvent(cancel);cancel.recycle();return true;
        }
        return super.onTouchEvent(e);
    }
    boolean dragging,pinch;
    float span;
    Location speedFix;
    int ultimoKmh=-2;
    private android.widget.TextView ultimaVelocidade;
    long provAte;
    boolean provOk;
    double fixLat=Double.NaN,fixLon=Double.NaN;

    boolean precise(){return host.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION")==0;}
    boolean enabled(){
        try{return gps.isProviderEnabled("gps");}catch(RuntimeException e){return false;}
    }
    void adjust(int delta){
        if(!located())overview=Math.min(18,Math.max(6,overview+delta));
        else {zoom=Math.min(18,Math.max(6,zoom+delta));host.prefs().edit().putInt("zoom",zoom).apply();}
        invalidate();
    }
    long age(Location loc){
        long delta=SystemClock.elapsedRealtimeNanos()-loc.getElapsedRealtimeNanos();
        if(loc.getElapsedRealtimeNanos()>0&&delta>=0)return delta/1000000;
        return Math.abs(System.currentTimeMillis()-loc.getTime());
    }
    void update(){
        if(host.speed==null||(host.drawer&&host.contaGiros==null))return;
        long agora=SystemClock.elapsedRealtime();
        if(agora>=provAte){provOk=enabled()&&precise();provAte=agora+4000;}
        boolean fresh=speedFix!=null&&age(speedFix)<4000&&provOk;
        int kmh;
        if(fresh)kmh=Math.round(speedFix.getSpeed()*3.6f);
        else if(speedFix!=null&&provOk&&age(speedFix)<15000&&speedFix.hasSpeed()&&speedFix.getSpeed()<1f)kmh=0;
        else kmh=-1;
        if(kmh!=ultimoKmh||host.speed!=ultimaVelocidade){ultimaVelocidade=host.speed;ultimoKmh=kmh;host.speed.setText(kmh>=0?String.valueOf(kmh):"—");}
        if(host.scv!=null)host.scv.atualizar(kmh,agora);
    }

    Mapa(Painel p){
        super(p); host=p;zoom=p.prefs().getInt("zoom",16); gps=p.getSystemService(LocationManager.class);locator=new Localizador(this);
        setContentDescription("Mapa · abrir navegador");
    }
    boolean allowed(){
        return host.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION")==0;
    }
    void start(){
        stop();
        if(!allowed()){fix=null;speedFix=null;center();}
        pool=Executors.newSingleThreadExecutor();
        locator.start();
        invalidate();
    }
    void stop(){

        if(pool!=null)pool.shutdownNow();
        pool=null;atlas.rendering=false;atlas.error="";
    }
    public void onLocationChanged(Location l){
        if(!allowed())return;
        if(l.hasAccuracy()&&("gps".equals(l.getProvider())||"fused".equals(l.getProvider()))){
            if(host.viagem!=null)host.viagem.registrarGps(l.getLatitude(),l.getLongitude(),l.getAccuracy(),l.hasSpeed()?l.getSpeed():0f,SystemClock.elapsedRealtime());
        }
        if(l.hasSpeed()&&l.getSpeed()>=0&&l.getSpeed()<100&&l.hasAccuracy()&&l.getAccuracy()<=50&&
           ("gps".equals(l.getProvider())||"fused".equals(l.getProvider()))&&
           (speedFix==null||age(l)<=age(speedFix))&&
           (Build.VERSION.SDK_INT<26||!l.hasSpeedAccuracy()||l.getSpeedAccuracyMetersPerSecond()<=3))speedFix=l;
        if(fix!=null && (age(l)>age(fix) ||
           (l.getAccuracy()>100 && fix.getAccuracy()<50 && age(fix)-age(l)<15000)))return;
        if(!located()&&!free)center();
        fix=l;update();
        if(l.getLatitude()!=fixLat||l.getLongitude()!=fixLon){fixLat=l.getLatitude();fixLon=l.getLongitude();invalidate();}
    }
    void city(int x,int y){
        free=true;focusX=x/(double)BaseSP.WORLD;focusY=y/(double)BaseSP.WORLD;
        if(located())zoom=14;else overview=14;
        centerButton.setVisibility(VISIBLE);invalidate();
    }
    protected void onDraw(Canvas c){
        c.drawColor(host.tile);
        int x=getWidth()/2,y=getHeight()/2;
        paint.setColor(host.ink);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(host.u(23));
        boolean waiting=!located();
        int zoom=waiting?overview:this.zoom;
        double latitude=waiting?-22.35:fix.getLatitude();
        double longitude=waiting?-48.64:fix.getLongitude();
        int n=1<<zoom;
        double lat=Math.toRadians(Math.max(-85,Math.min(85,latitude)));
        double px=(longitude+180)/360*n;
        double py=(1-Math.log(Math.tan(lat)+1/Math.cos(lat))/Math.PI)/2*n;

        int size=size();
        double actualX=px,actualY=py;
        if(!free){focusX=px/n;focusY=py/n;}
        else{px=focusX*n;py=focusY*n;}
        int markerX=x+(int)Math.round((actualX-px)*size);
        int markerY=y+(int)Math.round((actualY-py)*size);
        atlas.draw(c,px/n,py/n,zoom,size);
        if(pool!=null&&(waiting||age(fix)>25000))postInvalidateDelayed(5000);
        boolean stale=waiting||age(fix)>30000;
        if(!waiting){
            paint.setColor(Color.WHITE);c.drawCircle(markerX,markerY,host.u(18),paint);
            paint.setColor(stale?Color.GRAY:0xff1164cf);c.drawCircle(markerX,markerY,host.u(13),paint);
            if(!stale&&fix.hasBearing()&&fix.hasSpeed()&&fix.getSpeed()>1.5f){
                c.save();c.translate(markerX,markerY);c.rotate(fix.getBearing());
                Path arrow=new Path();arrow.moveTo(0,-host.u(35));arrow.lineTo(-host.u(11),-host.u(20));arrow.lineTo(host.u(11),-host.u(20));arrow.close();
                c.drawPath(arrow,paint);c.restore();
            }
        }
    }
}
