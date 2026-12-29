package br.com.painel.auto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/** Controle de mídia via iMotor. Chamadas continuam a cargo da central. */
final class OsdVolume {
    static final String TAG="FiestaVolume";
    private static final String TELEFONE="com.imotor.action.THIRD_PARTY_PHONE_STATE_CHANGED";
    private static final int MUSICA=AudioManager.STREAM_MUSIC;
    private static volatile OsdVolume ativo;
    private final TeclasPainel ctx;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final WindowManager wm;
    private final Barra barra;
    private volatile boolean chamada;
    private boolean ouvindo;
    private long ultimoMute;
    private final Runnable esconder=this::ocultar;
    private final Runnable atualizar=this::mostrar;
    private final BroadcastReceiver receptor=new BroadcastReceiver(){
        public void onReceive(Context c, Intent i){
            if(TELEFONE.equals(i.getAction())){
                chamada=i.getIntExtra("phone_state",0)==2;
                if(chamada)ocultar();
            }else if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))ocultar();
            else if(i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE",-1)==MUSICA
                    &&barra.isAttachedToWindow()){
                // A alteração chega também pelo broadcast. Só atualizar a barra já aberta.
                ui.removeCallbacks(atualizar);
                ui.post(atualizar);
            }
        }
    };

    OsdVolume(TeclasPainel c){
        ctx=c;
        audio=c.getSystemService(AudioManager.class);
        wm=c.getSystemService(WindowManager.class);
        barra=new Barra(c);
        IntentFilter f=new IntentFilter(TELEFONE);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction("android.media.VOLUME_CHANGED_ACTION");
        f.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        try{
            if(Build.VERSION.SDK_INT>=33)c.registerReceiver(receptor,f,Context.RECEIVER_EXPORTED);
            else c.registerReceiver(receptor,f);
            ouvindo=true;
        }catch(RuntimeException e){Log.w(TAG,"Registro do áudio",e);}
        if(audio!=null&&wm!=null)ativo=this;
    }
    static boolean tecla(int codigo){
        return codigo==KeyEvent.KEYCODE_VOLUME_UP||codigo==KeyEvent.KEYCODE_VOLUME_DOWN
            ||codigo==KeyEvent.KEYCODE_VOLUME_MUTE;
    }
    static int ajuste(int codigo){
        switch(codigo){
            case KeyEvent.KEYCODE_VOLUME_UP:return AudioManager.ADJUST_RAISE;
            case KeyEvent.KEYCODE_VOLUME_DOWN:return AudioManager.ADJUST_LOWER;
            case KeyEvent.KEYCODE_VOLUME_MUTE:return AudioManager.ADJUST_TOGGLE_MUTE;
            default:return AudioManager.ADJUST_SAME;
        }
    }
    static float fracao(int atual,int maximo,boolean mudo){
        return mudo||maximo<=0?0f:Math.max(0f,Math.min(1f,atual/(float)maximo));
    }
    static boolean interesse(int codigo){
        OsdVolume v=ativo;
        return v!=null&&tecla(codigo)&&!v.chamada;
    }
    private boolean midia(){
        return ativo==this&&!chamada&&audio.getMode()==AudioManager.MODE_NORMAL&&!audio.isVolumeFixed();
    }
    static boolean receber(int codigo,boolean pressionou){
        OsdVolume v=ativo;
        if(v==null||!tecla(codigo))return false;
        long token=Binder.clearCallingIdentity();
        try{
            if(!v.midia())return false;
            return !pressionou||v.ui.post(()->v.aplicar(codigo));
        }catch(RuntimeException e){
            Log.w(TAG,"Controle indisponível",e);
            return false;
        }finally{Binder.restoreCallingIdentity(token);}
    }
    private void aplicar(int codigo){
        try{
            if(!midia())return;
            if(codigo==KeyEvent.KEYCODE_VOLUME_MUTE){
                long agora=SystemClock.uptimeMillis();
                if(ultimoMute!=0&&agora-ultimoMute<300)return;
                ultimoMute=agora;
            }
            // Sem FLAG_SHOW_UI. O Android aplica os limites e o Fiesta desenha a barra.
            audio.adjustStreamVolume(MUSICA,ajuste(codigo),0);
            mostrar();
        }catch(RuntimeException e){Log.w(TAG,"Ajuste de mídia",e);}
    }
    private void mostrar(){
        try{
            if(!midia()){ocultar();return;}
            int nivel=audio.getStreamVolume(MUSICA),max=audio.getStreamMaxVolume(MUSICA);
            boolean mudo=audio.isStreamMute(MUSICA)||nivel==0;
            barra.atualizar(nivel,max,mudo,new Tema(Painel.noiteAtual(ctx)));
            if(barra.getParent()==null){
                DisplayMetrics d=ctx.getResources().getDisplayMetrics();
                float s=Math.min(d.widthPixels/1280f,d.heightPixels/720f);
                WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
                    Math.round(520*s),Math.round(78*s),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
                lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
                lp.y=Math.round(82*s);
                if(ClienteVeiculo.portas!=0)lp.x=-Math.round(80*s);
                lp.setTitle("Fiesta · Volume");
                wm.addView(barra,lp);
            }
            Log.d(TAG,"OSD "+nivel+"/"+max+" mudo="+mudo);
            ui.removeCallbacks(esconder);
            ui.postDelayed(esconder,1500);
        }catch(RuntimeException e){Log.w(TAG,"Barra indisponível",e);ocultar();}
    }
    private void ocultar(){
        ui.removeCallbacks(esconder);
        ui.removeCallbacks(atualizar);
        if(barra.getParent()!=null)try{wm.removeViewImmediate(barra);}
        catch(RuntimeException e){Log.d(TAG,"Barra já fechada");}
    }
    void fechar(){
        if(ativo==this)ativo=null;
        ui.removeCallbacksAndMessages(null);
        if(ouvindo){ctx.unregisterReceiver(receptor);ouvindo=false;}
        ocultar();
    }

    /** Mesmas medidas, ícones e cores da barra original do Fiesta. */
    static final class Barra extends View {
        final Paint tinta=new Paint(Paint.ANTI_ALIAS_FLAG);
        Tema tema;
        Emblema icone;
        String texto;
        float parte;
        Barra(Context c){
            super(c);
            tinta.setTextAlign(Paint.Align.RIGHT);
            tinta.setTypeface(Typeface.DEFAULT_BOLD);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void atualizar(int nivel,int max,boolean mudo,Tema t){
            tema=t;
            icone=new Emblema(mudo?"Mudo":"Volume",t.ice);
            icone.setBounds(20,19,60,59);
            texto=mudo?"Mudo":Integer.toString(nivel);
            tinta.setTextSize(mudo?26:32);
            parte=fracao(nivel,max,mudo);
            setBackground(t.caixa(t.card,t.border,1));
            invalidate();
        }
        protected void onDraw(Canvas c){
            if(tema==null)return;
            c.save();
            c.scale(getWidth()/520f,getHeight()/78f);
            icone.draw(c);
            float fim=500-Math.max(56,tinta.measureText(texto))-16;
            tinta.setColor(tema.divider);
            c.drawRect(76,33,fim,45,tinta);
            tinta.setColor(tema.ice);
            c.drawRect(76,33,76+(fim-76)*parte,45,tinta);
            tinta.setColor(tema.ink);
            c.drawText(texto,500,39-(tinta.ascent()+tinta.descent())/2,tinta);
            c.restore();
        }
    }
}
