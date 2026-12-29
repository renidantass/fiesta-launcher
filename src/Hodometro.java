package br.com.painel.auto;

import java.text.NumberFormat;
import java.util.Locale;

final class Hodometro {
    static String formatar(Object valor){
        if(!(valor instanceof Number))return "—";
        double km=((Number)valor).doubleValue();
        if(!(km>=0 && km<Integer.MAX_VALUE))return "—";
        return NumberFormat.getIntegerInstance(new Locale("pt","BR")).format((long)km)+" km";
    }

    static long valorKm(Object valor){
        if(!(valor instanceof Number))return -1L;
        double km=((Number)valor).doubleValue();
        if(!(km>=0 && km<Integer.MAX_VALUE))return -1L;
        return (long)km;
    }
}
