package br.com.painel.auto;
public class AvisosFordTest {
    public static void main(String[] args){
        assert AvisosFord.topo(false)==87;
        assert AvisosFord.topo(true)==215;
        assert AvisosFord.topo(true)-AvisosFord.topo(false)==116+12;
        assert AvisosFord.porta(24)==2;
        assert AvisosFord.porta(16)==1;
        assert AvisosFord.porta(25)==8;
        assert AvisosFord.porta(26)==AvisoPorta.MALA;
        assert AvisosFord.porta(45)==0;
        assert AvisosFord.texto(24,"").equals(AvisoPorta.titulo(2));
        assert AvisosFord.texto(45,"").contains("Repare imediatamente");
        assert AvisosFord.texto(43,"Aviso de freio").equals("Aviso de freio");
        System.out.println("Cartões HiWorld Ford OK");
    }
}
