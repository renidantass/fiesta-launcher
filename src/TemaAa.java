package br.com.painel.auto;

import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.ComponentName;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * Sincroniza o tema com o Android Auto (CarLetter).
 * O CarLetter lê Settings.System "carletter_night_mode" (0=dia, 1=noite)
 * e expõe o binder ICarletterService.setDayNightMode(int) = transação 41.
 */
final class TemaAa {
    private static final String TAG="FiestaTemaAa";
    private static final String PKG="com.carletter.car";
    private static final String ACAO="com.carletter.car.action.CarletterService";
    private static final String SERVICO="com.carletter.car.service.CarletterService";
    private static final String DESCRITOR="com.carletter.car.ICarletterService";
    private static final String CHAVE="carletter_night_mode";
    private static final int TRANS_SET_DAY_NIGHT=41;
    private static final long TIMEOUT_BIND_MS=5000;

    private static Boolean ultimoEstado=null;
    private static ServiceConnection conexaoAtual=null;

    private TemaAa(){}

    /** Envia o tema se o estado mudou desde a última tentativa. */
    static void aplicar(Context ctx,boolean noite){
        executar(ctx,noite,false);
    }

    /** Reenvia o tema mesmo que o estado seja o mesmo (link recém-conectado). */
    static void forcar(Context ctx,boolean noite){
        executar(ctx,noite,true);
    }

    private static synchronized void executar(Context ctx,boolean noite,boolean forcar){
        if(ctx==null)return;
        final Context app=ctx.getApplicationContext()!=null?ctx.getApplicationContext():ctx;
        boolean mudou=ultimoEstado==null||ultimoEstado.booleanValue()!=noite;
        if(!mudou&&!forcar)return;
        ultimoEstado=Boolean.valueOf(noite);
        int valor=noite?1:0;
        try{
            if(Settings.System.canWrite(app)){
                Settings.System.putInt(app.getContentResolver(),CHAVE,valor);
                Log.i(TAG,"Settings.System "+CHAVE+"="+valor);
            }else{
                Log.w(TAG,"sem permissão WRITE_SETTINGS para "+CHAVE);
            }
        }catch(Throwable t){
            Log.w(TAG,"falha ao gravar "+CHAVE,t);
        }
        enviarBinder(app,noite);
    }

    private static void enviarBinder(final Context ctx,final boolean noite){
        if(conexaoAtual!=null){
            Log.i(TAG,"bind já em andamento, ignorando");
            return;
        }
        final ServiceConnection conn=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){
                try{
                    Parcel dados=Parcel.obtain(),resposta=Parcel.obtain();
                    try{
                        dados.writeInterfaceToken(DESCRITOR);
                        dados.writeInt(noite?1:0);
                        boolean ok=binder.transact(TRANS_SET_DAY_NIGHT,dados,resposta,0);
                        if(!ok)Log.w(TAG,"transact "+TRANS_SET_DAY_NIGHT+" recusado");
                        resposta.readException();
                    }finally{resposta.recycle();dados.recycle();}
                    Log.i(TAG,"Carletter day/night="+(noite?1:0));
                }catch(Throwable t){
                    Log.w(TAG,"falha ao enviar tema ao Carletter",t);
                }finally{
                    finalizar(ctx,this);
                }
            }
            public void onServiceDisconnected(ComponentName name){
                Log.i(TAG,"Carletter desconectado");
                finalizar(ctx,this);
            }
        };
        try{
            Intent it=new Intent(ACAO);
            it.setPackage(PKG);
            it.setClassName(PKG,SERVICO);
            synchronized(TemaAa.class){conexaoAtual=conn;}
            boolean ok=ctx.bindService(it,conn,Context.BIND_AUTO_CREATE);
            if(!ok){
                Log.w(TAG,"bindService recusado para "+PKG);
                finalizar(ctx,conn);
                return;
            }
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                boolean ainda;
                synchronized(TemaAa.class){ainda=conexaoAtual==conn;}
                if(ainda){
                    Log.w(TAG,"timeout ao conectar no "+PKG);
                    finalizar(ctx,conn);
                }
            },TIMEOUT_BIND_MS);
        }catch(Throwable t){
            Log.w(TAG,"falha no bind ao Carletter",t);
            finalizar(ctx,conn);
        }
    }

    private static void finalizar(Context ctx,ServiceConnection conn){
        boolean era;
        synchronized(TemaAa.class){
            era=conexaoAtual==conn;
            if(era)conexaoAtual=null;
        }
        if(!era)return;
        try{ctx.unbindService(conn);}catch(Throwable ignored){}
    }
}
