package br.com.painel.auto;
import java.util.*;
public class HorarioTest {
    static int total;
    static void ok(boolean cond,String nome){total++;assert cond:nome;}
    static long ms(TimeZone tz,int ano,int mes,int dia,int hora,int min){
        Calendar c=Calendar.getInstance(tz);
        c.set(ano,mes,dia,hora,min,0);c.set(Calendar.MILLISECOND,0);
        return c.getTimeInMillis();
    }
    public static void main(String[] args){
        for(int hour=0;hour<24;hour++){
            ok(!Horario.noite(0,hour),"dia fixo "+hour);
            ok(Horario.noite(1,hour),"noite fixa "+hour);
            ok(Horario.noite(2,hour)==("111111000000000000111111".charAt(hour)=='1'),"auto relogio "+hour);
        }
        // Solar pelo GPS: São Paulo (-23.55, -46.63), fuso -03:00 sem horário de verão.
        TimeZone sp=TimeZone.getTimeZone("America/Sao_Paulo");
        TimeZone anterior=TimeZone.getDefault();
        TimeZone.setDefault(sp);
        try{
            double lat=-23.55,lon=-46.63;
            // Inverno (21/jun): pôr-do-sol ~17h26. 16h30 é dia, 18h30 é noite.
            ok(!Horario.noite(2,16,lat,lon,true,ms(sp,2026,Calendar.JUNE,21,16,30)),"inverno 16h30 dia");
            ok(Horario.noite(2,18,lat,lon,true,ms(sp,2026,Calendar.JUNE,21,18,30)),"inverno 18h30 noite");
            // Verão (21/dez): pôr-do-sol ~18h52. 18h ainda é dia, 20h é noite.
            ok(!Horario.noite(2,18,lat,lon,true,ms(sp,2026,Calendar.DECEMBER,21,18,0)),"verao 18h00 dia");
            ok(Horario.noite(2,20,lat,lon,true,ms(sp,2026,Calendar.DECEMBER,21,20,0)),"verao 20h00 noite");
            ok(Horario.noite(2,3,lat,lon,true,ms(sp,2026,Calendar.DECEMBER,21,3,0)),"madrugada noite");
            // Sem posição: volta à regra 18h–6h.
            ok(!Horario.noite(2,17,lat,lon,false,ms(sp,2026,Calendar.JUNE,21,17,0)),"sem GPS 17h dia");
            ok(Horario.noite(2,19,lat,lon,false,ms(sp,2026,Calendar.JUNE,21,19,0)),"sem GPS 19h noite");
            // Extremos: sol da meia-noite e noite polar não quebram o cálculo.
            ok(!Horario.noite(2,0,80,0,true,ms(sp,2026,Calendar.JUNE,21,0,0)),"polo norte verao sempre dia");
            ok(Horario.noite(2,12,80,0,true,ms(sp,2026,Calendar.DECEMBER,21,12,0)),"polo norte inverno sempre noite");
            ok(Horario.noite(2,12,-80,0,true,ms(sp,2026,Calendar.JUNE,21,12,0)),"polo sul inverno sempre noite");
        }finally{TimeZone.setDefault(anterior);}
        System.out.println(total+" verificações de tema OK");
    }
}
