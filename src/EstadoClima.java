package br.com.painel.auto;

/** A central nem sempre publica ACStatus ao usar o comando 1108. */
final class EstadoClima {
    static final long PEDIDO_MS=2500;
    private static Boolean pedidoEnergia;
    private static long pedidoAte;

    private int velocidade=-1;
    private boolean automatico;
    private boolean ligado=true;

    static void pedirEnergia(boolean ligar){
        pedidoEnergia=ligar;
        pedidoAte=System.currentTimeMillis()+PEDIDO_MS;
    }
    static void limparPedidoEnergia(){
        pedidoEnergia=null;
        pedidoAte=0;
    }
    static Boolean pedidoEnergia(){
        if(pedidoEnergia==null||System.currentTimeMillis()>pedidoAte)return null;
        return pedidoEnergia;
    }

    boolean geral(boolean valor){
        ligado=valor;
        return ligado;
    }
    boolean ventilacao(int nivel){
        velocidade=nivel;
        // HVACFanSpeed=0 nao prova que o ar desligou (em AUTO costuma vir 0), exceto como
        // eco de um pedido pendente de desligar (CMD_POWER 1108 e toggle sem ACStatus=off).
        if(nivel>0)ligado=true;
        else if(Boolean.FALSE.equals(pedidoEnergia()))ligado=false;
        return ligado;
    }
    boolean automatico(boolean valor){
        if(valor)ligado=true;
        else if(Boolean.FALSE.equals(pedidoEnergia()))ligado=false;
        automatico=valor;
        return ligado;
    }
}
