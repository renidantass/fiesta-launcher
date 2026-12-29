package br.com.painel.auto;

import android.content.Context;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.Locale;

final class ClienteVeiculo {
    static final String TAG="ClienteVeiculo";
    static final String DESCRIPTOR="com.clw.vehicle.remote.VehicleServiceInterface";
    static final String LISTENER="com.clw.vehicle.remote.VehicleServiceListener";
    static volatile boolean conectado;
    static volatile String hodometro="—";
    static volatile long hodometroKm=-1L;
    static volatile int portas;
    static volatile String temp="",fan="",exterior="";
    static boolean motorista,auto,ligado=true;
    static volatile boolean ac,acMax,recirc,defFront,defRear;
    static volatile String mudanca;
    static int velocidade;
    static EstadoClima estadoClima=new EstadoClima();
    static WeakReference<Painel> painel;
    static Context app;
    static IBinder binder;
    static Binder listener;
    static AvisosFord avisos;
    static final Handler ui=new Handler(Looper.getMainLooper());

    private ClienteVeiculo(){}

    static synchronized void iniciar(Context ctx){
        app=ctx.getApplicationContext();
        if(ctx instanceof Painel)painel=new WeakReference<>((Painel)ctx);
        if(conectado)return;
        try{
            IBinder b=(IBinder)Class.forName("android.os.ServiceManager")
                .getMethod("getService",String.class).invoke(null,"im_vehicle_service");
            if(b==null){Log.d(TAG,"im_vehicle_service ausente");return;}
            Binder l=new Binder(){
                protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) throws RemoteException{
                    if(code==1){
                        data.enforceInterface(LISTENER);
                        if(data.readInt()!=0)ler(data);
                        return true;
                    }
                    return super.onTransact(code,data,reply,flags);
                }
            };
            avisos=new AvisosFord(app);
            transact(b,l,3,false);
            transact(b,l,5,true);
            binder=b;listener=l;conectado=true;
            Log.d(TAG,"conectado ao im_vehicle_service");
        }catch(Throwable t){
            conectado=false;
            Log.d(TAG,"falha ao conectar: "+t);
        }
    }

    static synchronized void parar(){
        if(binder!=null&&listener!=null)try{
            transact(binder,listener,4,false);
        }catch(Throwable ignored){}
        binder=null;listener=null;conectado=false;
        estadoClima=new EstadoClima();
        hodometro="—";
        hodometroKm=-1L;
        portas=0;temp="";fan="";exterior="";motorista=false;auto=false;velocidade=0;ligado=true;
        ac=false;acMax=false;recirc=false;defFront=false;defRear=false;mudanca=null;
        ui.removeCallbacksAndMessages(null);
        if(avisos!=null){avisos.limpar();avisos=null;}
        Chime.parar();
        app=null;
        Log.d(TAG,"desconectado");
    }

    static void transact(IBinder b,Binder l,int code,boolean known) throws RemoteException{
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(l);
            if(known)data.writeInt(1);
            if(!b.transact(code,data,reply,0))throw new RemoteException("transact "+code+" recusado");
            reply.readException();
        }finally{reply.recycle();data.recycle();}
    }

    static void ler(Parcel data){
        String classe=data.readString();
        data.readValue(null); // timestamp
        String nome=data.readString();
        data.readString(); // unidade
        Object extras=data.readValue(null);
        Object valor=data.readValue(null);
        Object evento=null;
        if(classe!=null&&classe.endsWith("EventedVehicleMessage"))evento=data.readValue(null);
        else if(classe!=null&&classe.endsWith("IndexedVehicleMessage"))data.readInt();
        if(nome==null)return;
        if("NonstandardProperty.44".equals(nome)||"VehicleUI.WARNING".equals(nome)){
            final Object aviso=evento!=null?evento:valor;
            ui.post(()->{
                if(avisos==null)return;
                if("VehicleUI.WARNING".equals(nome)){
                    if(Boolean.FALSE.equals(aviso))avisos.limpar();
                }else if(aviso instanceof String)avisos.receber((String)aviso);
            });
            return;
        }
        mudanca=null;
        if(mapear(nome,valor,evento,extras))notificar();
    }

    static String extra(Object extras,String chave){
        if(extras instanceof java.util.HashMap){
            Object v=((java.util.HashMap<?,?>)extras).get(chave);
            return v==null?null:String.valueOf(v);
        }
        return null;
    }

    static boolean mapear(String nome,Object valor,Object evento,Object extras){
        if(nome.startsWith("DoorOpenStatus.")){
            int bit;
            switch(nome.substring("DoorOpenStatus.".length())){
                case "DRIVER":bit=1;break;
                case "PASSENGER":bit=2;break;
                case "BEHIND_DRIVER":bit=4;break;
                case "BEHIND_PASSENGER":bit=8;break;
                case "TRUNK":bit=32;break;
                default:return false;
            }
            Object v=valor instanceof Boolean?valor:evento;
            if(!(v instanceof Boolean))return false;
            int antes=portas;
            if((Boolean)v)portas|=bit;else portas&=~bit;
            if(portas==antes)return false;
            final boolean abriu=(portas&~antes)!=0;
            final boolean abertas=portas!=0;
            ui.post(()->{if(app!=null)Chime.sincronizar(app,abertas,abriu);});
            Log.d(TAG,"portas="+portas+" ("+nome+"="+v+")");
            return true;
        }
        if(nome.startsWith("HVACFanTargetTemp.")){
            boolean driver=nome.endsWith(".DRIVER");
            if(!driver&&motorista)return false;
            String tipo=extra(extras,"type");
            if("low".equals(tipo)||"high".equals(tipo)){
                if(driver)motorista=true;
                String novo="low".equals(tipo)?"LO":"HI";
                if(novo.equals(temp))return false;
                temp=novo;
                mudanca="temp";
                Log.d(TAG,"temp="+temp+" (type="+tipo+")");
                return true;
            }
            if(tipo!=null&&!"valid".equals(tipo))return false;
            Object n=evento instanceof Number?evento:valor;
            if(!(n instanceof Number))return false;
            float graus=((Number)n).floatValue();
            if(graus<=0){
                ligado=estadoClima.geral(false);
                mudanca="power";
                Log.d(TAG,"desligado ("+nome+"="+n+")");
                return true;
            }
            if(graus<14||graus>34)return false;
            if(driver)motorista=true;
            String texto=(graus==Math.rint(graus)?Integer.toString((int)graus):String.format(Locale.ROOT,"%.1f",graus).replace('.',','))+" °C";
            if(texto.equals(temp))return false;
            temp=texto;
            mudanca="temp";
            Log.d(TAG,"temp="+temp+" ("+nome+"="+n+")");
            return true;
        }
        if(nome.startsWith("HVACFanMode.")){
            Object v=evento instanceof Boolean?evento:valor;
            if(!(v instanceof Boolean))return false;
            boolean on=(Boolean)v;
            switch(nome.substring("HVACFanMode.".length())){
                case "AUTO":
                    if(auto==on)return false;
                    auto=on;ligado=estadoClima.automatico(on);
                    String texto=auto?"AUTO":(velocidade>0?String.valueOf(velocidade):"");
                    if(texto.equals(fan))return false;
                    fan=texto;
                    mudanca="fan";
                    Log.d(TAG,"fan="+fan+" (auto="+auto+")");
                    return true;
                case "AC_MAX":case "FRONT_MAX":
                    if(acMax==on)return false;
                    acMax=on;
                    mudanca="acmax";
                    Log.d(TAG,nome+"="+on);
                    return true;
                case "FRONT_WINDOW_HEATING":
                    if(defFront==on)return false;
                    defFront=on;
                    mudanca="deff";
                    Log.d(TAG,nome+"="+on);
                    return true;
                default:return false;
            }
        }
        if(nome.equals("ACStatus")){
            if(!(valor instanceof String)){Log.d(TAG,"ACStatus="+valor);return false;}
            boolean on=!"off".equalsIgnoreCase(((String)valor).trim());
            Log.d(TAG,"ACStatus="+valor+" ligado="+on);
            if(ligado==on)return false;
            ligado=estadoClima.geral(on);
            mudanca="power";
            return true;
        }
        if(nome.equals("AirConditioning")){
            Object v=valor instanceof Boolean?valor:evento;
            if(!(v instanceof Boolean))return false;
            boolean on=(Boolean)v;
            if(ac==on)return false;
            ac=on;
            mudanca="ac";
            return true;
        }
        if(nome.equals("AirRecirculation")){
            if(!(valor instanceof String))return false;
            boolean on="int".equalsIgnoreCase(((String)valor).trim());
            if(recirc==on)return false;
            recirc=on;
            mudanca="recirc";
            Log.d(TAG,"Recircular="+on);
            return true;
        }
        if(nome.startsWith("Defrost.")){
            Object v=evento instanceof Boolean?evento:valor;
            if(!(v instanceof Boolean))return false;
            boolean on=(Boolean)v;
            switch(nome.substring("Defrost.".length())){
                case "WINDSHIEDLD":
                    if(defFront==on)return false;
                    defFront=on;mudanca="deff";
                    Log.d(TAG,nome+"="+on);
                    return true;
                case "REAR":
                    if(defRear==on)return false;
                    defRear=on;mudanca="defr";
                    Log.d(TAG,nome+"="+on);
                    return true;
                default:return false;
            }
        }
        if(nome.equals("Odometer")){
            long km=Hodometro.valorKm(valor);
            String texto=Hodometro.formatar(valor);
            boolean mudou=km!=hodometroKm||!texto.equals(hodometro);
            hodometroKm=km;
            if(!mudou)return false;
            hodometro=texto;
            return true;
        }
        if(nome.equals("ExteriorTemp")){
            if(!(valor instanceof Number))return false;
            double graus=((Number)valor).doubleValue();
            if(Double.isNaN(graus)||graus<=-40||graus>60)return false;
            String texto=Math.round(graus)+" °C";
            if(texto.equals(exterior))return false;
            exterior=texto;
            Log.d(TAG,"exterior="+exterior+" ("+nome+"="+valor+")");
            return true;
        }
        if(nome.equals("HVACFanSpeed")){
            if(!(valor instanceof Number))return false;
            velocidade=((Number)valor).intValue();
            boolean anterior=ligado;
            ligado=estadoClima.ventilacao(velocidade);
            if(auto)return false;
            String texto=String.valueOf(velocidade);
            if(texto.equals(fan)&&anterior==ligado)return false;
            fan=texto;
            mudanca="fan";
            Log.d(TAG,"fan="+fan);
            return true;
        }
        return false;
    }

    static void notificar(){
        final String campo=mudanca;
        final WeakReference<Painel> ref=painel;
        ui.post(()->{
            Painel p=ref==null?null:ref.get();
            if(Painel.emPrimeiroPlano(p)){
                p.refreshAir();
                p.showDoors();
                p.refreshVeiculo();
                if(campo!=null)p.showClima(campo);
            }else if(app!=null){
                AvisoFlutuante a=AvisoFlutuante.obter(app);
                a.atualizarPorta(true);
                if(campo!=null)a.mostrarClima(campo);
            }
        });
    }
}
