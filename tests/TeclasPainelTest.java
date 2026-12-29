package br.com.painel.auto;

public class TeclasPainelTest {
    public static void main(String[] args){
        for(int i=-1;i<=1024;i++){
            boolean esperado=i==176||i==5||i==308||i==329||(i>=19&&i<=23);
            if(TeclasPainel.aceita(i)!=esperado)throw new AssertionError(i);
        }
        assert TeclasPainel.componenteAux(true).equals("com.imotor.phoneconnect.Carplay");
        assert TeclasPainel.componenteAux(false).equals("com.imotor.phoneconnect.AndroidAuto");
        System.out.println("Filtro dos botões + DPAD OK");
    }
}
