package br.com.painel.auto;

public class VolumeVelocidadeTest {
    static int total;

    static void ok(boolean cond,String nome){
        total++;
        assert cond:nome;
    }

    static void alvo(int modo,int kmh,int atual,int esperado,String nome){
        int obtido=VolumeVelocidade.calcularAlvo(modo,kmh,atual);
        ok(obtido==esperado,nome+" (esperado="+esperado+" obtido="+obtido+")");
    }

    static void vol(int volAtual,int maxVol,int offset,int alvo,int espVol,int espOffset,String nome){
        int[] r=VolumeVelocidade.calcularNovoVolume(volAtual,maxVol,offset,alvo);
        ok(r[0]==espVol&&r[1]==espOffset,
            nome+" (esperado={"+espVol+","+espOffset+"} obtido={"+r[0]+","+r[1]+"})");
    }

    public static void main(String[] args){
        // Rótulos
        ok("Desligado".equals(VolumeVelocidade.rotulo(VolumeVelocidade.DESLIGADO)),"rótulo desligado");
        ok("Suave".equals(VolumeVelocidade.rotulo(VolumeVelocidade.SUAVE)),"rótulo suave");
        ok("Forte".equals(VolumeVelocidade.rotulo(VolumeVelocidade.FORTE)),"rótulo forte");
        ok("Desligado".equals(VolumeVelocidade.rotulo(99)),"rótulo fallback");

        // Modo DESLIGADO: sempre 0
        for(int kmh:new int[]{-1,0,50,55,75,90,100,140})
            for(int a=0;a<=3;a++)
                alvo(VolumeVelocidade.DESLIGADO,kmh,a,0,"desligado kmh="+kmh+" atual="+a);

        // Modo SUAVE: sobe 1 em >=55 (cai p/0 em <45), sobe 2 em >=90 (cai p/1 em <80)
        alvo(VolumeVelocidade.SUAVE,0,0,0,"suave 0->0 em 0");
        alvo(VolumeVelocidade.SUAVE,54,0,0,"suave 0->0 em 54");
        alvo(VolumeVelocidade.SUAVE,55,0,1,"suave 0->1 em 55");
        alvo(VolumeVelocidade.SUAVE,89,0,1,"suave 0->1 em 89");
        alvo(VolumeVelocidade.SUAVE,90,0,2,"suave 0->2 salto em 90");

        alvo(VolumeVelocidade.SUAVE,89,1,1,"suave mantém 1 em 89");
        alvo(VolumeVelocidade.SUAVE,55,1,1,"suave mantém 1 em 55");
        alvo(VolumeVelocidade.SUAVE,45,1,1,"suave histerese mantém 1 em 45");
        alvo(VolumeVelocidade.SUAVE,44,1,0,"suave cai 1->0 em 44");
        alvo(VolumeVelocidade.SUAVE,90,1,2,"suave sobe 1->2 em 90");

        alvo(VolumeVelocidade.SUAVE,120,2,2,"suave mantém 2 em 120");
        alvo(VolumeVelocidade.SUAVE,80,2,2,"suave histerese mantém 2 em 80");
        alvo(VolumeVelocidade.SUAVE,79,2,1,"suave cai 2->1 em 79");
        alvo(VolumeVelocidade.SUAVE,45,2,1,"suave cai 2->1 em 45");
        alvo(VolumeVelocidade.SUAVE,44,2,0,"suave cai 2->0 em 44");
        alvo(VolumeVelocidade.SUAVE,85,3,2,"suave clamp atual=3 p/ 2");

        // Modo FORTE: sobe 1 em >=50 (<40), 2 em >=75 (<65), 3 em >=100 (<90)
        alvo(VolumeVelocidade.FORTE,49,0,0,"forte 0->0 em 49");
        alvo(VolumeVelocidade.FORTE,50,0,1,"forte 0->1 em 50");
        alvo(VolumeVelocidade.FORTE,75,0,2,"forte 0->2 salto em 75");
        alvo(VolumeVelocidade.FORTE,100,0,3,"forte 0->3 salto em 100");

        alvo(VolumeVelocidade.FORTE,74,1,1,"forte mantém 1 em 74");
        alvo(VolumeVelocidade.FORTE,40,1,1,"forte histerese mantém 1 em 40");
        alvo(VolumeVelocidade.FORTE,39,1,0,"forte cai 1->0 em 39");
        alvo(VolumeVelocidade.FORTE,75,1,2,"forte sobe 1->2 em 75");

        alvo(VolumeVelocidade.FORTE,99,2,2,"forte mantém 2 em 99");
        alvo(VolumeVelocidade.FORTE,65,2,2,"forte histerese mantém 2 em 65");
        alvo(VolumeVelocidade.FORTE,64,2,1,"forte cai 2->1 em 64");
        alvo(VolumeVelocidade.FORTE,39,2,0,"forte cai 2->0 em 39");
        alvo(VolumeVelocidade.FORTE,100,2,3,"forte sobe 2->3 em 100");

        alvo(VolumeVelocidade.FORTE,130,3,3,"forte mantém 3 em 130");
        alvo(VolumeVelocidade.FORTE,90,3,3,"forte histerese mantém 3 em 90");
        alvo(VolumeVelocidade.FORTE,89,3,2,"forte cai 3->2 em 89");
        alvo(VolumeVelocidade.FORTE,64,3,1,"forte cai 3->1 em 64");
        alvo(VolumeVelocidade.FORTE,39,3,0,"forte cai 3->0 em 39");

        // Perda de sinal (kmh < 0)
        alvo(VolumeVelocidade.SUAVE,-1,2,0,"calcularAlvo suave sinal perdido");
        alvo(VolumeVelocidade.FORTE,-5,3,0,"calcularAlvo forte sinal perdido");
        ok(VolumeVelocidade.resolverAlvo(VolumeVelocidade.FORTE,-1,2,10_000L,20_000L)==2,
            "sinal perdido 10s mantém alvo");
        ok(VolumeVelocidade.resolverAlvo(VolumeVelocidade.FORTE,-1,2,10_000L,25_000L)==2,
            "sinal perdido exatos 15s mantém alvo");
        ok(VolumeVelocidade.resolverAlvo(VolumeVelocidade.FORTE,-1,2,10_000L,25_001L)==0,
            "sinal perdido >15s zera alvo");
        ok(VolumeVelocidade.resolverAlvo(VolumeVelocidade.SUAVE,-1,1,-1L,5_000L)==0,
            "sem sinal prévio retorna 0");

        // Proteção de volume 0 / mudo e maxVol inválido
        vol(0,30,0,2,0,0,"vol 0 não sobe");
        vol(0,30,2,0,0,0,"vol 0 reseta offset");
        vol(10,0,1,2,10,0,"maxVol 0 não altera");
        vol(-1,30,1,2,-1,0,"vol negativo não altera");

        // Respeito ao maxVol e devolução exata do ganho real
        vol(29,30,0,3,30,1,"satura em maxVol e registra offset real=1");
        vol(30,30,1,0,29,0,"devolve apenas offset real=1 ao parar");
        vol(30,30,0,2,30,0,"já no máximo não registra offset");
        vol(30,30,0,0,30,0,"sem offset não reduz volume do usuário");

        // Viagem com ajuste manual do usuário no meio (sobe volume)
        int v=10,off=0;
        int[] s=VolumeVelocidade.calcularNovoVolume(v,30,off,2);
        ok(s[0]==12&&s[1]==2,"acelera p/ alvo 2: vol=12 off=2");
        v=18;off=s[1]; // usuário aumentou de 12 p/ 18 na estrada
        s=VolumeVelocidade.calcularNovoVolume(v,30,off,3);
        ok(s[0]==19&&s[1]==3,"acelera p/ alvo 3 após aumento manual: vol=19 off=3");
        s=VolumeVelocidade.calcularNovoVolume(s[0],30,s[1],0);
        ok(s[0]==16&&s[1]==0,"para e devolve exatos 3 de offset: vol=16 off=0");

        // Viagem com ajuste manual do usuário no meio (reduz volume)
        s=VolumeVelocidade.calcularNovoVolume(15,30,0,3);
        ok(s[0]==18&&s[1]==3,"acelera p/ alvo 3: vol=18 off=3");
        v=8;off=s[1]; // usuário baixou de 18 p/ 8
        s=VolumeVelocidade.calcularNovoVolume(v,30,off,1);
        ok(s[0]==6&&s[1]==1,"desacelera p/ alvo 1: vol=6 off=1");
        s=VolumeVelocidade.calcularNovoVolume(s[0],30,s[1],0);
        ok(s[0]==5&&s[1]==0,"para e devolve último 1: vol=5 off=0");

        // Proteção contra zerar volume ao devolver offset (clamp mínimo em 1)
        vol(2,30,2,0,1,1,"devolução respeita piso 1 sem zerar áudio");

        System.out.println(total+" verificações de SCV OK");
    }
}
