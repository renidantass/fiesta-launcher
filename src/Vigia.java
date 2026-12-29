package br.com.painel.auto;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/**
 * Watchdog mínimo (Pacote 3): START_STICKY sem wakelock. Se o processo
 * morrer, o sistema reinicia o serviço com intent nula e ele relança a
 * HOME — o onCreate do Painel restaura a sessão salva. Iniciado também
 * a partir do Painel e do receiver de boot; nesse caso não faz nada.
 */
public final class Vigia extends Service {
    static final String TAG="FiestaVigia";

    public IBinder onBind(Intent intent){return null;}

    public int onStartCommand(Intent intent,int flags,int startId){
        try{
            if("auto_rk_t10".equals(android.os.Build.DEVICE))
                EntradaIMotor.registrar(getApplicationContext());
        }catch(RuntimeException|LinkageError erro){
            Log.w(TAG,"Entrada iMotor indisponível",erro);
        }
        if(intent==null){
            try{
                Intent home=new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.setComponent(new ComponentName(this,Painel.class));
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(home);
                Log.i(TAG,"restart sticky: HOME relançada");
            }catch(Throwable t){Log.w(TAG,"falha ao relançar HOME",t);}
        }
        return START_STICKY;
    }
}
