package br.com.painel.auto;

import java.util.Locale;

/**
 * Rastreia a viagem atual (distância, duração e velocidade média).
 * Lógica pura Java para ser testável fora do Android.
 */
final class Viagem {
    static final long PAUSA_RESET_MS=30*60*1000L;

    long inicioMs;
    long ultimoMovimentoMs;
    double distanciaGpsKm;
    long odoInicialKm=-1L;
    long odoAtualKm=-1L;

    private double ultLat;
    private double ultLon;
    private boolean temPosicao;

    void iniciar(long agoraMs){
        if(inicioMs<=0){
            inicioMs=agoraMs;
            ultimoMovimentoMs=agoraMs;
        }
    }

    void zerar(long agoraMs){
        inicioMs=agoraMs;
        ultimoMovimentoMs=agoraMs;
        distanciaGpsKm=0.0;
        odoInicialKm=odoAtualKm>0?odoAtualKm:-1L;
        temPosicao=false;
    }

    void registrarGps(double lat,double lon,float precisaoM,float speedMs,long agoraMs){
        if(Float.isNaN(precisaoM)||precisaoM>35f)return;
        if(Double.isNaN(lat)||Double.isNaN(lon)||Double.isInfinite(lat)||Double.isInfinite(lon))return;
        if(inicioMs<=0)iniciar(agoraMs);
        boolean andando=!Float.isNaN(speedMs)&&speedMs>=1.5f;
        if(!andando){
            if(!temPosicao){
                ultLat=lat;
                ultLon=lon;
                temPosicao=true;
            }
            return;
        }
        if(ultimoMovimentoMs>0&&agoraMs-ultimoMovimentoMs>PAUSA_RESET_MS){
            zerar(agoraMs);
        }
        ultimoMovimentoMs=agoraMs;
        if(!temPosicao){
            ultLat=lat;
            ultLon=lon;
            temPosicao=true;
            return;
        }
        double distM=haversineM(ultLat,ultLon,lat,lon);
        if(distM>=3.0){
            if(distM<=500.0)distanciaGpsKm+=distM/1000.0;
            ultLat=lat;
            ultLon=lon;
        }
    }

    void registrarHodometro(long km,long agoraMs){
        if(km<=0)return;
        if(inicioMs<=0)iniciar(agoraMs);
        if(odoAtualKm>0&&km>odoAtualKm){
            if(ultimoMovimentoMs>0&&agoraMs-ultimoMovimentoMs>PAUSA_RESET_MS){
                zerar(agoraMs);
            }
            ultimoMovimentoMs=agoraMs;
        }
        if(odoInicialKm<0)odoInicialKm=km;
        odoAtualKm=km;
    }

    double distanciaKm(){
        if(odoInicialKm>0&&odoAtualKm>odoInicialKm){
            return Math.max(distanciaGpsKm,(double)(odoAtualKm-odoInicialKm));
        }
        return distanciaGpsKm;
    }

    long duracaoMs(long agoraMs){
        if(inicioMs<=0)return 0L;
        return Math.max(0L,agoraMs-inicioMs);
    }

    int mediaKmh(long agoraMs){
        double dist=distanciaKm();
        long dur=duracaoMs(agoraMs);
        if(dist>=0.2&&dur>=60000L){
            return (int)Math.round(dist/(dur/3600000.0));
        }
        return -1;
    }

    String resumoPrincipal(long agoraMs){
        String dist=String.format(Locale.ROOT,"%.1f",distanciaKm()).replace('.',',')+" km";
        return dist+" · "+formatarDuracao(duracaoMs(agoraMs));
    }

    String resumoSecundario(long agoraMs){
        int media=mediaKmh(agoraMs);
        return media>0?"Média "+media+" km/h":"Viagem atual";
    }

    static String formatarDuracao(long duracaoMs){
        long totalMin=Math.max(0L,duracaoMs)/60000L;
        if(totalMin<60)return totalMin+" min";
        long h=totalMin/60;
        long m=totalMin%60;
        return m==0?(h+"h"):(h+"h "+String.format(Locale.ROOT,"%02d",m)+"min");
    }

    static double haversineM(double lat1,double lon1,double lat2,double lon2){
        double r=6371000.0;
        double dLat=Math.toRadians(lat2-lat1);
        double dLon=Math.toRadians(lon2-lon1);
        double a=Math.sin(dLat/2)*Math.sin(dLat/2)
            +Math.cos(Math.toRadians(lat1))*Math.cos(Math.toRadians(lat2))
            *Math.sin(dLon/2)*Math.sin(dLon/2);
        a=Math.min(1.0,Math.max(0.0,a));
        return 2.0*r*Math.atan2(Math.sqrt(a),Math.sqrt(1.0-a));
    }
}
