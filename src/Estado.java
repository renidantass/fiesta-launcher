package br.com.painel.auto;

import android.bluetooth.*;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.content.Intent;
import android.graphics.*;
import android.view.View;

final class Estado {
    final Painel p;
    final Icone wifi,bt;
    long next;
    Estado(Painel host){
        p=host;
        wifi=new Icone(true,1036,Settings.ACTION_WIFI_SETTINGS);
        bt=new Icone(false,964,Settings.ACTION_BLUETOOTH_SETTINGS);
        update();
    }
    final class Icone extends View {
        final boolean wireless;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path glyph=new Path();
        int state=-2;

        Icone(boolean wireless,int x,String action){
            super(Estado.this.p);
            this.wireless=wireless;
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            if(wireless){
                for(int r:new int[]{24,17,10})
                    glyph.addArc(24-r,37-r,24+r,37+r,224,92);
            }else{
                glyph.moveTo(13,13);glyph.lineTo(34,33);glyph.lineTo(23,43);
                glyph.lineTo(23,5);glyph.lineTo(34,15);glyph.lineTo(13,35);
            }
            setFocusable(true);
            p.tema.toque(this);
            setOnClickListener(v->p.open(new Intent(action)));
            p.place(this,x,0,72,72,0);
        }
        protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            canvas.save();
            canvas.translate(getWidth()/2f,getHeight()/2f);
            float scale=Math.min(getWidth(),getHeight())/96f;
            canvas.scale(scale,scale);
            canvas.translate(-24,-24);
            pen.setColor(state>0?p.tema.ice:p.tema.inkMuted);
            pen.setStrokeWidth(wireless?4.2f:3.8f);
            canvas.drawPath(glyph,pen);
            if(wireless){
                pen.setStrokeWidth(6);
                canvas.drawPoint(24,36,pen);
            }
            if(state==0){
                int color=pen.getColor();
                pen.setColor(p.tema.bar);pen.setStrokeWidth(9);canvas.drawLine(7,7,41,41,pen);
                pen.setColor(color);pen.setStrokeWidth(3.6f);canvas.drawLine(7,7,41,41,pen);
            }
            canvas.restore();
        }
    }
    void display(Icone icon,String label,int state,String description){
        if(icon.state==state)return;
        icon.state=state;
        icon.setContentDescription(label+", "+description);
        icon.invalidate();
    }
    void update(){
        if(SystemClock.elapsedRealtime()<next)return;
        next=SystemClock.elapsedRealtime()+4000;
        try{
            ConnectivityManager cm=p.getSystemService(ConnectivityManager.class);
            boolean connected=false;
            for(Network n:cm.getAllNetworks()){
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)){connected=true;break;}
            }
            display(wifi,"Wi-Fi",connected?1:0,connected?"Conectado":"Desconectado");
        }catch(RuntimeException e){display(wifi,"Wi-Fi",-1,"Indisponível");}
        try{
            BluetoothManager bm=p.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=bm==null?null:bm.getAdapter();
            if(adapter==null||Build.VERSION.SDK_INT>=31&&p.checkSelfPermission("android.permission.BLUETOOTH_CONNECT")!=0){
                display(bt,"Bluetooth",-1,"Indisponível");return;
            }
            boolean enabled=adapter.isEnabled();
            display(bt,"Bluetooth",enabled?1:0,enabled?"Ativado":"Desativado");
        }catch(RuntimeException e){display(bt,"Bluetooth",-1,"Indisponível");}
    }
}
