package br.com.painel.auto;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import android.os.SystemClock;

final class ContaGiros extends View {
    private final Tema tema;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] marcas={"0","1","2","3","4","5","6","7"};
    private int rpm=-1;
    private String leitura="— rpm";
    private long ultima;
    ContaGiros(Painel p){
        super(p);
        tema=p.tema;
        pen.setTypeface(Typeface.DEFAULT_BOLD);
        setContentDescription("Rotação indisponível");
    }
    void atualizar(int valor){
        ultima=SystemClock.elapsedRealtime();
        if(valor==rpm)return;
        rpm=valor;
        leitura=valor<0?"— rpm":(valor<1000?String.valueOf(valor):
            valor/1000+"."+String.valueOf(1000+valor%1000).substring(1))+" rpm";
        setContentDescription(valor<0?"Rotação indisponível":leitura);
        invalidate();
    }
    void expirar(){
        if(rpm>=0&&SystemClock.elapsedRealtime()-ultima>3000)atualizar(-1);
    }
    @Override protected void onDraw(Canvas c){
        c.save();
        c.scale(getWidth()/800f,getHeight()/64f);
        pen.setTextAlign(Paint.Align.LEFT);
        pen.setTextSize(21);
        pen.setColor(rpm<0?tema.inkMuted:tema.ink);
        c.drawText(leitura,0,28,pen);
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setTextSize(18);
        for(int i=0;i<=70;i++){
            boolean major=i%10==0;
            float x=130+i*9.4f;
            pen.setColor(rpm>0&&i*100<=rpm?tema.ice:tema.inkMuted);
            pen.setAlpha(rpm<0?90:255);
            pen.setStrokeWidth(major?4:3);
            c.drawLine(x,major?6:14,x,major?34:26,pen);
            if(major)c.drawText(marcas[i/10],x,57,pen);
        }
        c.restore();
    }
}
