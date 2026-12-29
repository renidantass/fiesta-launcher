package br.com.painel.auto;
public class AvisoPortaTest {
 public static void main(String[] args){
    assert AvisoPorta.titulo(9).equals("2 portas abertas");
    assert AvisoPorta.titulo(1).equals("Porta do motorista aberta");
    assert AvisoPorta.titulo(32).equals("Porta-malas aberto");
    assert AvisoPorta.titulo(0).equals("");
    System.out.println("Portas OK");
 }
}
