package br.com.painel.auto;

public class HodometroTest {
    public static void main(String[] args){
        verificar(111482.0f,"111.482 km");
        verificar(111483,"111.483 km");
        verificar(0,"0 km");
        for(Object v:new Object[]{null,"?",-1,Double.NaN,Double.POSITIVE_INFINITY})
            verificar(v,"—");
    }
    static void verificar(Object dado,String esperado){
        if(!esperado.equals(Hodometro.formatar(dado)))throw new AssertionError(dado);
    }
}
