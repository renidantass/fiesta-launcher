package br.com.painel.auto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/** Avisos de porta e climatização sobre outros apps (Android Auto, CarPlay, Ajustes). */
final class AvisoFlutuante {
    static final String TAG="AvisoFlutuante";
    static AvisoFlutuante instancia;

    final Context ctx;
    final WindowManager wm;
    final SharedPreferences prefs;
    final float escala;
    final int deslocX,deslocY;
    final Handler ui=new Handler(Looper.getMainLooper());

    TextView porta;
    int portaMask,portaNoite=-1;
    AvisoClima clima;
    long climaAte;
    final Runnable ocultarClima=new Runnable(){
        public void run(){
            climaAte=0;
            if(clima!=null)clima.esconder();
        }
    };

    private AvisoFlutuante(Context c){
        ctx=c.getApplicationContext();
        wm=(WindowManager)ctx.getSystemService(Context.WINDOW_SERVICE);
        prefs=ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE);
        DisplayMetrics dm=ctx.getResources().getDisplayMetrics();
        int w=dm.widthPixels,h=dm.heightPixels;
        escala=Math.min(w/1280f,h/720f);
        deslocX=Math.max(0,(w-u(1280))/2);
        deslocY=Math.max(0,(h-u(720))/2);
    }

    static synchronized AvisoFlutuante obter(Context c){
        if(instancia==null&&c!=null)instancia=new AvisoFlutuante(c);
        return instancia;
    }

    static synchronized void esconderTudo(){
        if(instancia==null)return;
        instancia.esconderPorta();
        instancia.esconderClima();
    }

    int u(int v){return Math.round(v*escala);}

    Tema tema(){return new Tema(Painel.noiteAtual(ctx));}

    int tipoOverlay(){
        return Build.VERSION.SDK_INT>=26
            ?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            :WindowManager.LayoutParams.TYPE_PHONE;
    }

    int flagsOverlay(){
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            |WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
    }

    void atualizarPorta(boolean permitir){
        if(!permitir){
            esconderPorta();
            return;
        }
        int mask=ClienteVeiculo.conectado?ClienteVeiculo.portas:0;
        if(mask==0){
            esconderPorta();
            return;
        }
        Tema t=tema();
        int noite=t.night?1:0;
        if(porta!=null&&portaMask==mask&&portaNoite==noite)return;
        esconderPorta();
        TextView v=new TextView(ctx);
        v.setGravity(Gravity.CENTER);
        v.setText(AvisoPorta.titulo(mask));
        v.setTextSize(0,u(22));
        v.setTextColor(t.ink);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(u(14),0,u(18),0);
        Drawable car=new Silhueta(mask);
        car.setBounds(0,0,u(76),u(91));
        v.setCompoundDrawables(car,null,null,null);
        v.setBackground(t.caixa(t.card,0xffdc3c42,u(3)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
            u(414),u(116),tipoOverlay(),flagsOverlay(),PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.START;
        lp.x=deslocX+u(844);
        lp.y=deslocY+u(87);
        try{
            wm.addView(v,lp);
            porta=v;
            AvisosFord.alinhar();
            portaMask=mask;
            portaNoite=noite;
        }catch(RuntimeException e){
            Log.w(TAG,"addView porta: "+e);
        }
    }

    void esconderPorta(){
        if(porta!=null){
            try{wm.removeView(porta);}catch(RuntimeException ignored){}
            porta=null;
            AvisosFord.alinhar();
        }
        portaMask=0;
        portaNoite=-1;
    }

    void mostrarClima(String campo){mostrarClima(campo,3000);}

    void mostrarClima(String campo,long duracao){
        if(campo==null||!ClienteVeiculo.conectado)return;
        if(clima==null)clima=new AvisoClima(ctx,this::u,prefs);
        if(!clima.temDados()){
            esconderClima();
            return;
        }
        if(clima.faixa.getParent()==null){
            WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
                u(AvisoClima.LARGURA),u(AvisoClima.ALTURA),tipoOverlay(),flagsOverlay(),PixelFormat.TRANSLUCENT);
            lp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
            lp.y=deslocY+u(112);
            try{wm.addView(clima.faixa,lp);}
            catch(RuntimeException e){
                Log.w(TAG,"addView clima: "+e);
                return;
            }
        }
        clima.mostrar(tema(),campo,!clima.visivel);
        long tempo=Math.max(300,Math.min(3000,duracao));
        climaAte=SystemClock.uptimeMillis()+tempo;
        ui.removeCallbacks(ocultarClima);
        ui.postDelayed(ocultarClima,tempo);
    }

    void esconderClima(){
        ui.removeCallbacks(ocultarClima);
        climaAte=0;
        if(clima==null)return;
        clima.esconder();
    }

}
