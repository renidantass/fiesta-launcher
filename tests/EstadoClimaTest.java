package br.com.painel.auto;

public class EstadoClimaTest {
    public static void main(String[] args){
        EstadoClima.limparPedidoEnergia();
        EstadoClima e=new EstadoClima();
        assert e.geral(true);
        assert e.ventilacao(4);
        assert e.ventilacao(0);
        assert e.automatico(true);
        assert e.automatico(false);
        EstadoClima.pedirEnergia(false);
        assert !e.automatico(false);
        assert !e.ventilacao(0);
        EstadoClima.limparPedidoEnergia();
        assert !e.geral(false);
        assert !e.automatico(false);
        assert !e.ventilacao(0);
        EstadoClima.pedirEnergia(true);
        assert e.automatico(true);
        assert e.ventilacao(0);
        EstadoClima.limparPedidoEnergia();
        assert e.geral(true);
        assert e.automatico(false);
        assert e.ventilacao(0);
        System.out.println("Estado da climatização OK");
    }
}
