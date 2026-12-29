package br.com.painel.auto;

public class AvisoClimaTest {
    public static void main(String[] args){
        assert AvisoClima.escala("LO")==0;
        assert AvisoClima.escala("14 °C")==0;
        assert AvisoClima.escala("21,5 °C")==5.5f/12;
        assert AvisoClima.escala("22 °C")==0.5f;
        assert AvisoClima.escala("34 °C")==1;
        assert AvisoClima.escala("HI")==1;
        assert AvisoClima.escala("")<0;
        assert AvisoClima.escala("—")<0;
        System.out.println("Escala OK");
    }
}
