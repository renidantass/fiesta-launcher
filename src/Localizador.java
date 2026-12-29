package br.com.painel.auto;

import android.location.*;
import android.os.*;
import java.util.*;

final class Localizador {
    final Mapa map;
    final LocationManager gps;
    final Map<String,LocationListener> listeners=new LinkedHashMap<>();
    final Map<String,String> states=new LinkedHashMap<>();
    final Handler handler=new Handler(Looper.getMainLooper());
    long began, nextPoll, nextSingle;
    boolean running;
    CancellationSignal cancel;
    Runnable release;
    String satellites="sem dados";
    long intervaloMs=2000;
    float distanciaM=2f;
    int visible=-1;
    static final String[] ATIVOS={"gps","fused"};
    static final String[] PASSIVOS={"network","passive"};
    Localizador(Mapa m){map=m;gps=m.gps;}
    void start(){
        if(running||!map.allowed())return;
        running=true;began=SystemClock.elapsedRealtime();nextPoll=began+5000;nextSingle=began+10000;
        states.clear();satellites="sem dados";visible=-1;
        if(gps==null){states.put("GPS","serviço ausente");return;}
        register("gps");
        if(!listeners.containsKey("gps"))register("fused");
        for(String provider:PASSIVOS)probe(provider);
        if(Build.VERSION.SDK_INT>=24&&map.precise()){
            try{release=Satellites.attach(this);}catch(RuntimeException|LinkageError e){satellites=e.getClass().getSimpleName();}
        }
    }
    void probe(String provider){
        try{
            if(!gps.getAllProviders().contains(provider)){states.put(provider,"ausente");return;}
            states.put(provider,gps.isProviderEnabled(provider)?"ativo":"desligado");
        }catch(RuntimeException e){states.put(provider,e.getClass().getSimpleName());}
    }
    void register(String provider){
        try{
            if(!gps.getAllProviders().contains(provider)){states.put(provider,"ausente");return;}
            if(!gps.isProviderEnabled(provider)){states.put(provider,"desligado");return;}
            LocationListener listener=new LocationListener(){
                public void onLocationChanged(Location l){
                    if(listeners.get(provider)!=this)return;
                    map.onLocationChanged(l);
                }
                public void onProviderDisabled(String p){states.put(provider,"desligado");}
                public void onProviderEnabled(String p){states.put(provider,"ativo");}
                public void onStatusChanged(String p,int s,Bundle b){}
            };
            gps.requestLocationUpdates(provider,intervaloMs,distanciaM,listener,Looper.getMainLooper());
            listeners.put(provider,listener);states.put(provider,"ativo");
            cached(provider);
        }catch(RuntimeException e){states.put(provider,e.getClass().getSimpleName());}
    }
    void cached(String p){
        try{
            Location l=gps.getLastKnownLocation(p);
            if(l!=null&&map.age(l)<86400000&&(map.fix==null||map.age(l)<map.age(map.fix)))map.onLocationChanged(l);
        }catch(RuntimeException e){states.put(p,"ativo · cache "+e.getClass().getSimpleName());}
    }
    void tick(){
        if(!running||gps==null)return;
        long now=SystemClock.elapsedRealtime();
        if(now<nextPoll)return;
        nextPoll=now+5000;
        if(!map.allowed()){stop();map.fix=null;map.speedFix=null;map.center();return;}
        boolean andando=map.speedFix!=null&&map.age(map.speedFix)<6000&&map.speedFix.hasSpeed()&&map.speedFix.getSpeed()>1f;
        long desejado=map.host.contaGiros!=null?1000L:andando?2000L:10000L;
        if(desejado!=intervaloMs){
            intervaloMs=desejado;
            distanciaM=map.host.contaGiros!=null?0f:2f;
            for(LocationListener l:listeners.values())try{gps.removeUpdates(l);}catch(RuntimeException ignored){}
            listeners.clear();
            register("gps");
            if(!listeners.containsKey("gps"))register("fused");
        }
        for(String p:ATIVOS){
            if("fused".equals(p)&&listeners.containsKey("gps"))continue;
            if(!listeners.containsKey(p))register(p);
            else if(map.fix==null||map.age(map.fix)>4000)cached(p);
        }
        for(String p:PASSIVOS)probe(p);
        if(Build.VERSION.SDK_INT>=30&&now>=nextSingle&&cancel==null&&(map.fix==null||map.age(map.fix)>15000)){
            nextSingle=now+45000;
            for(String provider:ATIVOS){
                if(!listeners.containsKey(provider)||"desligado".equals(states.get(provider)))continue;
                CancellationSignal token=cancel=new CancellationSignal();
                try{
                    gps.getCurrentLocation(provider,token,map.host.getMainExecutor(),loc->{
                        if(token!=cancel)return;
                        cancel=null;
                        if(loc!=null)map.onLocationChanged(loc);
                    });
                    handler.postDelayed(()->{
                        if(cancel==token){cancel=null;token.cancel();}
                    },20000);
                    break;
                }catch(RuntimeException e){cancel=null;}
            }
        }
    }
    void stop(){
        running=false;handler.removeCallbacksAndMessages(null);
        if(cancel!=null){cancel.cancel();cancel=null;}
        for(LocationListener l:listeners.values())try{gps.removeUpdates(l);}catch(RuntimeException ignored){}
        listeners.clear();
        if(release!=null)try{release.run();}catch(RuntimeException ignored){}
        release=null;
    }
    String report(){
        String permissao=map.precise()?"Precisa":map.allowed()?"Aproximada":"Desativada";
        String ultima=map.fix==null?"Aguardando sinal":"Há "+map.age(map.fix)/1000+" s";
        return "Localização   ·   "+permissao+"\n\nSatélites   ·   "+satellites+
            "\n\nÚltima posição   ·   "+ultima;
    }
    static final class Satellites {
        static Runnable attach(Localizador s){
            GnssStatus.Callback cb=new GnssStatus.Callback(){
                public void onSatelliteStatusChanged(GnssStatus status){
                    int used=0;
                    for(int i=0;i<status.getSatelliteCount();i++)if(status.usedInFix(i))used++;
                    s.visible=status.getSatelliteCount();
                    s.satellites=s.visible+" visíveis, "+used+" usados";
                }
                public void onStopped(){s.visible=-1;s.satellites="receptor parado";}
            };
            if(!s.gps.registerGnssStatusCallback(cb,s.handler)){s.satellites="não informado";return null;}
            return ()->s.gps.unregisterGnssStatusCallback(cb);
        }
    }
}
