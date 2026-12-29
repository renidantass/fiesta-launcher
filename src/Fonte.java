package br.com.painel.auto;
import java.util.Locale;
final class Fonte {
    static int rank(String pkg,String label,boolean system){
        if(pkg.equals("com.imotor.btmusic")||pkg.equals("com.imotor.fmam"))return 0;
        String name=label.trim().toLowerCase(Locale.ROOT);
        if(!name.matches("m[uú]sica(s)?( local| usb)?|music( player)?|local music|reprodutor de m[uú]sica"))return 0;
        if(pkg.startsWith("com.imotor.")||pkg.startsWith("com.clw."))return 2;
        return system?1:0;
    }
}
