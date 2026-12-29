package br.com.painel.auto;

import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.util.Log;

/**
 * Serviço mínimo exigido pelo Android para consultar MediaSessionManager.getActiveSessions().
 * Não lemos nem armazenamos o conteúdo das notificações.
 */
public final class SessaoMidia extends NotificationListenerService {
    static final String TAG="SessaoMidia";
    static volatile SessaoMidia instancia;

    static ComponentName componente(Context c){
        return new ComponentName(c,SessaoMidia.class);
    }
    static boolean habilitado(Context c){
        try{
            String cur=Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
            if(cur==null||cur.isEmpty())return false;
            String longo=componente(c).flattenToString();
            String curto=componente(c).flattenToShortString();
            for(String s:cur.split(":")){
                if(s.equalsIgnoreCase(longo)||s.equalsIgnoreCase(curto))return true;
            }
        }catch(Throwable e){Log.d(TAG,"habilitado: "+e);}
        return false;
    }
    static boolean habilitar(Context c){
        try{
            if(habilitado(c))return true;
            String cur=Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
            String novo=componente(c).flattenToString();
            if(cur!=null&&!cur.trim().isEmpty())novo=cur+":"+novo;
            boolean ok=Settings.Secure.putString(c.getContentResolver(),"enabled_notification_listeners",novo);
            Log.d(TAG,"habilitar putString="+ok+" -> "+novo);
            if(ok)try{requestRebind(componente(c));}catch(Throwable e){Log.d(TAG,"requestRebind: "+e);}
            return ok;
        }catch(Throwable e){
            Log.d(TAG,"habilitar: "+e);
            return false;
        }
    }
    public void onListenerConnected(){
        instancia=this;
        Log.d(TAG,"listener conectado");
    }
    public void onListenerDisconnected(){
        if(instancia==this)instancia=null;
        Log.d(TAG,"listener desconectado");
    }
}
