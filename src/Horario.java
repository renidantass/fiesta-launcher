package br.com.painel.auto;
import java.util.Calendar;
final class Horario {
    // Regra antiga por relógio: base dos modos fixos e reserva sem posição de GPS.
    static boolean noite(int mode,int hour){return mode==1||((mode==2||mode==3)&&(hour>=18||hour<6));}
    /**
     * Modo 2 com posição conhecida segue o pôr-do-sol local (GPS); sem posição,
     * cai na regra 18h–6h. O modo 3 é resolvido pelo Painel a partir do tema
     * do sistema — aqui ele só compartilha a reserva por relógio.
     */
    static boolean noite(int mode,int hour,double lat,double lon,boolean temPosicao,long agoraMs){
        if(mode==0)return false;
        if(mode==1)return true;
        if(temPosicao)return porSol(lat,lon,agoraMs);
        return noite(2,hour);
    }
    /** Noite = sol abaixo do horizonte em lat/lon no instante (fuso local do aparelho). */
    static boolean porSol(double latGraus,double lonGraus,long agoraMs){
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(agoraMs);
        int diaAno=c.get(Calendar.DAY_OF_YEAR);
        double hora= c.get(Calendar.HOUR_OF_DAY)+c.get(Calendar.MINUTE)/60.0+c.get(Calendar.SECOND)/3600.0;
        double g=2*Math.PI/365*(diaAno-1+(hora-12)/24); // fração do ano (NOAA)
        double decl=0.006918-0.399912*Math.cos(g)+0.070257*Math.sin(g)
            -0.006758*Math.cos(2*g)+0.000907*Math.sin(2*g)
            -0.002697*Math.cos(3*g)+0.00148*Math.sin(3*g);
        double eqTempoMin=229.18*(0.000075+0.001868*Math.cos(g)-0.032077*Math.sin(g)
            -0.014615*Math.cos(2*g)-0.040849*Math.sin(2*g));
        double lat=Math.toRadians(latGraus);
        double cosH=Math.cos(Math.toRadians(90.833))/(Math.cos(lat)*Math.cos(decl))
            -Math.tan(lat)*Math.tan(decl);
        if(cosH<-1)return false; // sol nunca se põe hoje
        if(cosH>1)return true;   // sol nunca nasce hoje
        double meioDiaMin=(Math.toDegrees(Math.acos(cosH))/15)*60;
        double fusoMin=(c.get(Calendar.ZONE_OFFSET)+c.get(Calendar.DST_OFFSET))/60000.0;
        double meioSolMin=720-eqTempoMin-lonGraus/15*60+fusoMin;
        double nascer=meioSolMin-meioDiaMin,nascerAoPor=2*meioDiaMin;
        double desdeNascer=(hora*60-nascer)%1440;
        if(desdeNascer<0)desdeNascer+=1440;
        return desdeNascer>=nascerAoPor;
    }
}
