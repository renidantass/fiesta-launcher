package br.com.painel.auto;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Boot do sistema: sobe o watchdog e relança a HOME (sessão restaurada no onCreate). */
public final class ArranqueReceiver extends BroadcastReceiver {
    static final String TAG="FiestaBoot";

    public void onReceive(Context ctx,Intent intent){
        if(intent==null)return;
        String a=intent.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!"android.intent.action.QUICKBOOT_POWERON".equals(a))return;
        try{ctx.startService(new Intent(ctx,Vigia.class));}catch(Throwable t){Log.w(TAG,"iniciar Vigia",t);}
        try{
            Intent home=new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setComponent(new ComponentName(ctx,Painel.class));
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            ctx.startActivity(home);
        }catch(Throwable t){Log.w(TAG,"abrir HOME no boot",t);}
    }
}
