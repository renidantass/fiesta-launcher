package br.com.painel.auto;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.Resources;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Chime Ford repetido enquanto houver porta/porta-malas aberta. */
final class Chime {
    static final String TAG="FiestaChime";
    static final long PAUSA=250;
    static Context ctx;
    static Handler ui;
    static MediaPlayer player;
    static volatile boolean ativo;

    private Chime(){}

    static void sincronizar(Context contexto,boolean portasAbertas,boolean abriu){
        if(contexto!=null)ctx=contexto.getApplicationContext();
        if(ui==null)ui=new Handler(Looper.getMainLooper());
        if(!portasAbertas){parar();return;}
        if(ctx==null)return;
        if(ativo&&!abriu)return;
        ativo=true;
        ui.removeCallbacksAndMessages(null);
        soltar();
        if(abriu&&ui!=null)Log.i(TAG,"chime recomeca");
        tocar();
    }

    static void parar(){
        if(ui!=null)ui.removeCallbacksAndMessages(null);
        if(ativo||player!=null)Log.i(TAG,"chime parado");
        ativo=false;
        soltar();
    }

    private static void soltar(){
        MediaPlayer atual=player;
        player=null;
        if(atual!=null){
            try{atual.setOnCompletionListener(null);}catch(RuntimeException ignored){}
            try{atual.setOnErrorListener(null);}catch(RuntimeException ignored){}
            try{atual.stop();}catch(RuntimeException ignored){}
            try{atual.release();}catch(RuntimeException ignored){}
        }
    }

    private static void tocar(){
        if(!ativo||ctx==null||ui==null)return;
        try{
            Resources res=ctx.getResources();
            int id=res.getIdentifier("chime_ford","raw",ctx.getPackageName());
            if(id==0){Log.i(TAG,"chime raw ausente");ativo=false;return;}
            MediaPlayer mp=new MediaPlayer();
            player=mp;
            AudioAttributes attrs=new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
            mp.setAudioAttributes(attrs);
            AssetFileDescriptor afd=null;
            try{
                afd=res.openRawResourceFd(id);
                if(afd!=null)mp.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),afd.getLength());
            }finally{
                if(afd!=null)try{afd.close();}catch(Exception ignored){}
            }
            if(afd==null)mp.setDataSource(ctx,Uri.parse("android.resource://"+ctx.getPackageName()+"/"+id));
            mp.setVolume(1f,1f);
            mp.setLooping(true);
            mp.setOnErrorListener((p,what,extra)->{
                Log.i(TAG,"chime erro "+what+"/"+extra);
                if(p==player)player=null;
                try{p.release();}catch(RuntimeException ignored){}
                if(ativo&&ui!=null)ui.postDelayed(Chime::tocar,PAUSA);
                return true;
            });
            mp.prepare();
            mp.start();
            Log.i(TAG,"chime loop");
        }catch(Throwable erro){
            Log.i(TAG,"chime falha "+erro);
            soltar();
            if(ativo&&ui!=null)ui.postDelayed(Chime::tocar,PAUSA);
        }
    }
}
