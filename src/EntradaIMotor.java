package br.com.painel.auto;

import android.content.Context;
import android.os.Binder;
import android.os.SystemClock;
import android.util.Log;
import com.imotor.framework.policy.IMInputManager;
import com.imotor.framework.policy.InputCallback;
import java.util.HashMap;
import java.util.Map;

/** Carregada apenas nas centrais compatíveis. */
final class EntradaIMotor extends InputCallback {
    private static EntradaIMotor instancia;
    private static boolean registrado;
    private static final long DEDUPE_MS=400L;

    private final Context app;
    private final Map<Integer,Long> ultimasAcoes=new HashMap<>();
    private boolean downVisto;
    private int downTecla=-1;

    private EntradaIMotor(Context app){this.app=app;}

    static synchronized void registrar(Context contexto){
        if(instancia==null){
            Context base=contexto.getApplicationContext();
            instancia=new EntradaIMotor(base!=null?base:contexto);
        }
        if(registrado)return;
        IMInputManager.getInstance().registerInputCallback(instancia);
        registrado=true;
        Log.i(TeclasPainel.TAG,"Callback iMotor registrado");
    }

    @Override public boolean onInterestKey(int tecla){
        return TeclasPainel.aceita(tecla)||OsdVolume.interesse(tecla);
    }

    private boolean acionar(int tecla){
        long agora=SystemClock.elapsedRealtime();
        synchronized(this){
            Long anterior=ultimasAcoes.get(tecla);
            if(anterior!=null&&agora-anterior<DEDUPE_MS){
                Log.i(TeclasPainel.TAG,"Tecla "+tecla+" ignorada (dedupe "+(agora-anterior)+"ms)");
                return true;
            }
            ultimasAcoes.put(tecla,agora);
        }
        long identidade=Binder.clearCallingIdentity();
        try{
            boolean aberto=TeclasPainel.abrir(app,tecla);
            Log.i(TeclasPainel.TAG,"Tecla "+tecla+" ação "+(aberto?"aberta":"ignorada"));
            return aberto;
        }finally{Binder.restoreCallingIdentity(identidade);}
    }

    @Override public boolean onKeyPressed(int tecla){
        if(OsdVolume.tecla(tecla))return OsdVolume.receber(tecla,true);
        if(!TeclasPainel.aceita(tecla))return false;
        boolean disp=TeclasPainel.disponivel(app,tecla);
        synchronized(this){downVisto=disp;downTecla=disp?tecla:-1;}
        Log.i(TeclasPainel.TAG,"Tecla "+tecla+" DOWN disp="+disp);
        if(!disp)return false;
        acionar(tecla);
        return true;
    }

    @Override public boolean onKeyReleased(int tecla){
        if(OsdVolume.tecla(tecla))return OsdVolume.receber(tecla,false);
        if(!TeclasPainel.aceita(tecla))return false;
        boolean tratarUp;
        synchronized(this){
            boolean teveDown=downVisto&&downTecla==tecla;
            downVisto=false;
            downTecla=-1;
            tratarUp=!teveDown;
        }
        Log.i(TeclasPainel.TAG,"Tecla "+tecla+" UP"+(tratarUp?" (sem DOWN)":""));
        if(!tratarUp)return true;
        if(!TeclasPainel.disponivel(app,tecla))return false;
        return acionar(tecla);
    }
}
