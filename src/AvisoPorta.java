package br.com.painel.auto;

final class AvisoPorta {
    static final int GENERICA=16, MALA=32;
    static String titulo(int id){
        if(Integer.bitCount(id)>1)return (id&MALA)!=0?"Portas e porta-malas abertos":Integer.bitCount(id)+" portas abertas";
        switch(id){
            case 1:return "Porta do motorista aberta";
            case 2:return "Porta do passageiro aberta";
            case 4:return "Porta traseira esquerda aberta";
            case 8:return "Porta traseira direita aberta";
            case MALA:return "Porta-malas aberto";
            case GENERICA:return "Porta aberta";
            default:return "";
        }
    }
}
