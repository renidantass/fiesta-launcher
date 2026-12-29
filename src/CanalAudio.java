package br.com.painel.auto;

import android.content.Context;
import android.util.Log;

/**
 * Troca de canal/modo do MCU para as fontes de áudio Android (Música, Bluetooth).
 * Mesma reflexão usada pelo RadioTela (o app compila sem os jars do framework).
 * O seletor TM2313 fica em ARM, que é o caminho de áudio Android.
 */
final class CanalAudio {
    private CanalAudio(){}

    static Object canalEnum(String nome,String tag){
        try{
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            for(Object o:ch.getEnumConstants())if(((Enum<?>)o).name().equals(nome))return o;
        }catch(Throwable err){Log.d(tag,"enum Channel: "+err);}
        return null;
    }
    static void seletorTm2313(Context ctx,String tag,String modo){
        try{Log.d(tag,"checkSelfPermission MODIFY_AUDIO_SETTINGS="+ctx.checkSelfPermission("android.permission.MODIFY_AUDIO_SETTINGS"));}catch(Throwable ignored){}
        try{
            Object r=Class.forName("android.media.AudioSystem").getMethod("setParameters",String.class)
                .invoke(null,"TM2313_INPUT_SELECTOR="+modo);
            Log.d(tag,"setParameters(TM2313_INPUT_SELECTOR="+modo+")="+r);
        }catch(Throwable err){
            Log.d(tag,"setParameters TM2313: "+err);
            try{
                Class<?> as=Class.forName("com.imotor.common.audio.tm2313.AudioSettings");
                Class<?> en=Class.forName("com.imotor.common.audio.tm2313.AudioSettings$SourceSelectorMode");
                Object v=null;
                for(Object o:en.getEnumConstants())if(((Enum<?>)o).name().equals(modo))v=o;
                if(v!=null){
                    as.getMethod("setSourceSelector",en).invoke(null,v);
                    Log.d(tag,"AudioSettings.setSourceSelector("+modo+")");
                }
            }catch(Throwable err2){Log.d(tag,"AudioSettings tm2313: "+err2);}
        }
    }
    static void entrar(Context ctx,String tag,String canal,int workMode,String seletor){
        try{
            Class<?> am=Class.forName("com.imotor.framework.media.IMAudioManager");
            Object mgr=am.getMethod("getInstance",Context.class).invoke(null,ctx);
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            Object alvo=canalEnum(canal,tag);
            if(alvo!=null){
                am.getMethod("updateAudioChannel",String.class,ch).invoke(mgr,ctx.getPackageName(),alvo);
                Log.d(tag,"updateAudioChannel("+canal+")");
                am.getMethod("switchAudioChannel",ch,boolean.class).invoke(mgr,alvo,true);
                Log.d(tag,"switchAudioChannel("+canal+",true)");
            }
        }catch(Throwable err){Log.d(tag,"switchAudioChannel: "+err);}
        seletorTm2313(ctx,tag,seletor);
        try{
            Class<?> mcu=Class.forName("android.mcu.McuManager");
            Object mm=mcu.getMethod("getInstance").invoke(null);
            Object dev=mcu.getMethod("getDeviceInstance").invoke(mm);
            Class.forName("android.mcu.Device").getMethod("setMediaWorkMode",int.class).invoke(dev,workMode);
            Log.d(tag,"setMediaWorkMode("+workMode+")");
        }catch(Throwable err){Log.d(tag,"setMediaWorkMode: "+err);}
        try{
            Class<?> vm=Class.forName("com.imotor.framework.vehicle.VehicleManager");
            Object v=vm.getMethod("getInstance",Context.class).invoke(null,ctx);
            vm.getMethod("setSource",int.class).invoke(v,workMode);
            Log.d(tag,"setSource("+workMode+")");
        }catch(Throwable err){Log.d(tag,"setSource: "+err);}
    }
    static void sair(Context ctx,String tag){
        try{
            Class<?> am=Class.forName("com.imotor.framework.media.IMAudioManager");
            Object mgr=am.getMethod("getInstance",Context.class).invoke(null,ctx);
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            Object arm=canalEnum("ARM",tag);
            if(arm!=null){
                am.getMethod("switchAudioChannel",ch,boolean.class).invoke(mgr,arm,false);
                Log.d(tag,"switchAudioChannel(ARM,false)");
            }
        }catch(Throwable err){Log.d(tag,"switchAudioChannel: "+err);}
        seletorTm2313(ctx,tag,"ARM");
        try{
            Class<?> mcu=Class.forName("android.mcu.McuManager");
            Object mm=mcu.getMethod("getInstance").invoke(null);
            Object dev=mcu.getMethod("getDeviceInstance").invoke(mm);
            Class.forName("android.mcu.Device").getMethod("setMediaWorkMode",int.class).invoke(dev,0);
            Log.d(tag,"setMediaWorkMode(0)");
        }catch(Throwable err){Log.d(tag,"setMediaWorkMode: "+err);}
        try{
            Class<?> vm=Class.forName("com.imotor.framework.vehicle.VehicleManager");
            Object v=vm.getMethod("getInstance",Context.class).invoke(null,ctx);
            vm.getMethod("setSource",int.class).invoke(v,0);
            Log.d(tag,"setSource(0)");
        }catch(Throwable err){Log.d(tag,"setSource: "+err);}
    }
}
