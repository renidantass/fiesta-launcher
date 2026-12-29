package br.com.painel.auto;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public final class TeclasPainel extends AccessibilityService {
    static final String TAG="FiestaTeclas";
    static final String EXTRA="br.com.painel.auto.TECLA";
    static final int RADIO=308, AUX=329;
    private OsdVolume volume;

    public void onAccessibilityEvent(AccessibilityEvent evento){}
    public void onInterrupt(){}

    protected void onServiceConnected(){
        super.onServiceConnected();
        if(!"auto_rk_t10".equals(Build.DEVICE))return;
        if(volume==null)volume=new OsdVolume(this);
        try{
            EntradaIMotor.registrar(getApplicationContext());
            Log.i(TAG,"Registro iMotor solicitado");
        }catch(RuntimeException|LinkageError erro){
            Log.w(TAG,"Entrada iMotor indisponível",erro);
        }
    }
    public boolean onUnbind(Intent intent){
        liberar();
        return super.onUnbind(intent);
    }
    public void onDestroy(){liberar();super.onDestroy();}
    private void liberar(){
        if(volume!=null){volume.fechar();volume=null;}
    }

    static boolean dpad(int tecla){
        return tecla>=KeyEvent.KEYCODE_DPAD_UP&&tecla<=KeyEvent.KEYCODE_DPAD_CENTER;
    }
    static boolean aceita(int tecla){
        return tecla==KeyEvent.KEYCODE_SETTINGS||tecla==KeyEvent.KEYCODE_CALL||tecla==RADIO||tecla==AUX||dpad(tecla);
    }
    static boolean disponivel(Context ctx,int tecla){
        if(ctx==null)return false;
        if(dpad(tecla))return Painel.emPrimeiroPlano();
        // Os botoes do painel valem tambem com Android Auto/CarPlay na frente;
        // o modo de audio pode nao ser NORMAL durante a projecao.
        return aceita(tecla);
    }
    static String componenteAux(boolean carPlay){
        return "com.imotor.phoneconnect."+(carPlay?"Carplay":"AndroidAuto");
    }
    static synchronized boolean abrir(Context ctx,int tecla){
        if(ctx==null||!disponivel(ctx,tecla))return false;
        if(dpad(tecla))return Painel.teclaDPAD(tecla);
        boolean carPlay=tecla==AUX&&ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE)
            .getBoolean("auxProximoCarPlay",true);
        Intent destino=tecla==AUX?
            Intent.makeMainActivity(new ComponentName("com.imotor.phoneconnect",componenteAux(carPlay))):
            new Intent(ctx,Painel.class).putExtra(EXTRA,tecla);
        try{
            ctx.startActivity(destino.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if(tecla==AUX){
                ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE).edit().putBoolean("auxProximoCarPlay",!carPlay).apply();
                Log.i(TAG,carPlay?"AUX CarPlay":"AUX Android Auto");
            }else Log.i(TAG,"Botão "+tecla+" encaminhado");
            return true;
        }catch(RuntimeException erro){
            Log.w(TAG,"Destino indisponível para "+tecla,erro);
            return false;
        }
    }
}
