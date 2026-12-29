package br.com.painel.auto;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

final class BarraProgresso extends View {
    float frac=0f;
    boolean ativo=true;
    int trilho=0xff1d3452,cor=0xff6ec4ff;
    final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    BarraProgresso(Context c){super(c);}
    void set(float f,boolean on,Tema t){
        float nf=Math.max(0f,Math.min(1f,f));
        int nt=t.track,nc=t.ice;
        if(nf==frac&&on==ativo&&nt==trilho&&nc==cor)return;
        frac=nf;ativo=on;trilho=nt;cor=nc;
        invalidate();
    }
    protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        float top=h*0.25f,bot=h*0.75f,r=(bot-top)/2f;
        pen.setColor(trilho);
        c.drawRoundRect(0,top,w,bot,r,r,pen);
        if(ativo&&frac>0f){
            float x=Math.max(r*2f,Math.min(w-r*2f,frac*w));
            pen.setColor(cor);
            c.drawRoundRect(0,top,x,bot,r,r,pen);
        }
        float kx=Math.max(r*1.8f,Math.min(w-r*1.8f,frac*w));
        pen.setColor(Color.WHITE);
        c.drawCircle(kx,h*0.5f,r*1.8f,pen);
    }
    static String tempo(long ms){
        long s=Math.max(0,ms)/1000L;
        return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    static long posAtual(long posMs,long durMs,int playState,long baseUptime){
        long pos=posMs;
        if(playState==1&&baseUptime>0)pos+=Math.max(0,SystemClock.elapsedRealtime()-baseUptime);
        if(durMs>0)pos=Math.min(pos,durMs);
        return Math.max(0,pos);
    }
}
