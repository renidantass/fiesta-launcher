package br.com.painel.auto;

public class ViagemManutencaoTest {
    static int total;

    static void ok(boolean cond,String nome){
        total++;
        assert cond:nome;
    }

    static void eq(Object real,Object esperado,String nome){
        total++;
        assert (esperado==null?real==null:esperado.equals(real)):nome+" (esperado="+esperado+", real="+real+")";
    }

    public static void main(String[] args){
        testarHodometro();
        testarViagemGps();
        testarViagemPausaEReset();
        testarViagemHodometroEMedia();
        testarManutencao();
        System.out.println(total+" verificações de viagem e manutenção OK");
    }

    static void testarHodometro(){
        eq(Hodometro.valorKm(111482.0f),111482L,"float valido");
        eq(Hodometro.valorKm(111483),111483L,"int valido");
        eq(Hodometro.valorKm(0),0L,"zero valido");
        eq(Hodometro.valorKm(94500.9),94500L,"double trunca para long");
        for(Object v:new Object[]{null,"?",-1,-0.1,Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,(long)Integer.MAX_VALUE}){
            eq(Hodometro.valorKm(v),-1L,"invalido: "+v);
        }
        eq(Hodometro.formatar(94000),"94.000 km","formatar mantido intacto");
    }

    static void testarViagemGps(){
        Viagem v=new Viagem();
        long t=1_000_000L;
        v.iniciar(t);
        eq(v.duracaoMs(t),0L,"duracao inicial 0");
        eq(v.mediaKmh(t),-1,"media inicial -1");
        eq(v.resumoPrincipal(t),"0,0 km · 0 min","resumo inicial");
        eq(v.resumoSecundario(t),"Viagem atual","secundario inicial");

        // Ponto inicial em SP (-23.55, -46.63)
        double lat=-23.55,lon=-46.63;
        v.registrarGps(lat,lon,8f,10f,t);
        ok(v.distanciaKm()==0.0,"primeiro ponto sem distancia");

        // 5 passos de 0.001 grau (~111.2 m cada -> ~0.556 km)
        for(int i=1;i<=5;i++){
            lat+=0.001;
            t+=10_000L;
            v.registrarGps(lat,lon,8f,10f,t);
        }
        double d1=v.distanciaKm();
        ok(d1>0.54&&d1<0.57,"acumulo 5 passos ~0.556 km (real="+d1+")");

        // Precisao ruim (> 35m) deve ser ignorada
        v.registrarGps(lat+0.001,lon,40f,10f,t+10_000L);
        ok(v.distanciaKm()==d1,"ignora precisao > 35m");

        // Velocidade baixa (< 1.5 m/s) deve ser ignorada
        v.registrarGps(lat+0.001,lon,5f,1.2f,t+20_000L);
        ok(v.distanciaKm()==d1,"ignora speed < 1.5 m/s");

        // Ruido minusculo (< 3m, ~1.1m) nao acumula
        v.registrarGps(lat+0.00001,lon,5f,5f,t+25_000L);
        ok(v.distanciaKm()==d1,"ignora micro ruido < 3m");

        // Salto absurdo (> 500m, ~1112m) nao acumula, mas reposiciona
        lat+=0.01;
        t+=30_000L;
        v.registrarGps(lat,lon,8f,15f,t);
        ok(v.distanciaKm()==d1,"descarta salto GPS > 500m");

        // Proximo passo normal (~111m) a partir da nova posicao volta a acumular
        lat+=0.001;
        t+=10_000L;
        v.registrarGps(lat,lon,8f,15f,t);
        ok(v.distanciaKm()>d1+0.10&&v.distanciaKm()<d1+0.12,"retoma acumulo apos salto");
    }

    static void testarViagemPausaEReset(){
        Viagem v=new Viagem();
        long t=2_000_000L;
        double lat=-23.55,lon=-46.63;
        v.iniciar(t);
        v.registrarGps(lat,lon,6f,10f,t);
        lat+=0.002;
        t+=20_000L;
        v.registrarGps(lat,lon,6f,10f,t);
        double antes=v.distanciaKm();
        ok(antes>0.2,"acumulou antes da pausa");

        // Pausa de 29 min parado -> nao reinicia
        t+=29*60*1000L;
        v.registrarGps(lat,lon,6f,0f,t);
        lat+=0.001;
        t+=10_000L;
        v.registrarGps(lat,lon,6f,10f,t);
        ok(v.distanciaKm()>antes+0.10,"pausa 29 min nao reseta viagem");

        // Pausa de 31 min parado (> 30 min) -> reinicia ao voltar a andar
        long tParado=t;
        v.registrarGps(lat,lon,6f,0f,tParado+15*60*1000L);
        long tRetorno=tParado+31*60*1000L;
        lat+=0.001;
        v.registrarGps(lat,lon,6f,8f,tRetorno);
        eq(v.inicioMs,tRetorno,"inicio resetado apos pausa > 30 min");
        ok(v.distanciaKm()==0.0,"distancia zerada no retorno apos pausa > 30 min");

        // Movimento subsequente acumula na nova viagem
        lat+=0.001;
        v.registrarGps(lat,lon,6f,8f,tRetorno+10_000L);
        ok(v.distanciaKm()>0.10&&v.distanciaKm()<0.12,"nova viagem acumula normalmente");
    }

    static void testarViagemHodometroEMedia(){
        Viagem v=new Viagem();
        long t0=5_000_000L;
        v.iniciar(t0);
        v.registrarHodometro(94000L,t0);
        // Com hodometro ainda no mesmo km, usa distanciaGpsKm (precisao decimal)
        v.distanciaGpsKm=0.4;
        ok(Math.abs(v.distanciaKm()-0.4)<1e-6,"odo igual usa GPS decimal");

        // Com hodometro avancado acima do GPS, usa diferenca do hodometro
        v.registrarHodometro(94002L,t0+5*60*1000L);
        ok(Math.abs(v.distanciaKm()-2.0)<1e-6,"odo maior vence GPS menor");

        // Se GPS for maior que odo delta (ex 2.4 vs 2), usa Math.max
        v.distanciaGpsKm=12.4;
        v.registrarHodometro(94012L,t0+24*60*1000L);
        long t24=t0+24*60*1000L;
        eq(v.mediaKmh(t24),31,"media 12.4 km em 24 min = 31 km/h");
        eq(v.resumoPrincipal(t24),"12,4 km · 24 min","formato PT-BR principal");
        eq(v.resumoSecundario(t24),"Média 31 km/h","formato PT-BR secundario");

        // Duracao >= 60 min
        eq(Viagem.formatarDuracao(65*60*1000L),"1h 05min","formato 1h 05min");
        eq(Viagem.formatarDuracao(120*60*1000L),"2h","formato 2h");

        // Menos de 1 min ou menos de 0.2 km -> sem media
        Viagem curta=new Viagem();
        curta.iniciar(t0);
        curta.distanciaGpsKm=0.15;
        eq(curta.mediaKmh(t0+120_000L),-1,"< 0.2 km sem media");
        curta.distanciaGpsKm=0.5;
        eq(curta.mediaKmh(t0+30_000L),-1,"< 60s sem media");
        eq(curta.resumoSecundario(t0+30_000L),"Viagem atual","secundario sem media");

        // Zerar viagem preserva referencia do hodometro atual e zera distancia
        v.zerar(t24+1000L);
        ok(v.distanciaKm()==0.0,"zerar limpa distancia");
        eq(v.odoInicialKm,94012L,"zerar fixa odoInicial no odoAtual");
        eq(v.duracaoMs(t24+1000L),0L,"zerar reinicia relogio");
    }

    static void testarManutencao(){
        // nivelAlerta
        eq(Manutencao.nivelAlerta(-1L,94000L),-1,"nao definida");
        eq(Manutencao.nivelAlerta(0L,94000L),-1,"zero nao definida");
        eq(Manutencao.nivelAlerta(94000L,-1L),-1,"sem hodometro");
        eq(Manutencao.nivelAlerta(94501L,94000L),0,"em dia 501 km");
        eq(Manutencao.nivelAlerta(98200L,94000L),0,"em dia 4200 km");
        eq(Manutencao.nivelAlerta(94500L,94000L),1,"proxima 500 km");
        eq(Manutencao.nivelAlerta(94320L,94000L),1,"proxima 320 km");
        eq(Manutencao.nivelAlerta(94001L,94000L),1,"proxima 1 km");
        eq(Manutencao.nivelAlerta(94000L,94000L),2,"vencida 0 km");
        eq(Manutencao.nivelAlerta(93880L,94000L),2,"vencida -120 km");

        // textoStatus
        eq(Manutencao.textoStatus(-1L,94000L),"Não definida","status nao definida");
        eq(Manutencao.textoStatus(94000L,-1L),"Próxima em 94.000 km","status sem hodometro");
        eq(Manutencao.textoStatus(93880L,94000L),"Vencida há 120 km","status vencida ha 120");
        eq(Manutencao.textoStatus(94000L,94000L),"Vencida","status vencida exata");
        eq(Manutencao.textoStatus(94320L,94000L),"Faltam 320 km","status faltam 320");
        eq(Manutencao.textoStatus(98200L,94000L),"Faltam 4.200 km","status faltam 4200");

        // resumir: nada configurado
        Manutencao.Resumo r0=Manutencao.resumir(new long[]{-1L,-1L,-1L},94000L);
        eq(r0.nivel,-1,"sem config nivel -1");
        eq(r0.curto,"Configurar","sem config curto");
        eq(r0.aviso,null,"sem config sem aviso");

        // resumir: configurado mas sem hodometro
        Manutencao.Resumo rSemOdo=Manutencao.resumir(new long[]{94000L,98000L,-1L},-1L);
        eq(rSemOdo.nivel,-1,"sem odo nivel -1");
        eq(rSemOdo.curto,"Óleo · 94.000 km","sem odo curto mostra menor prox");
        eq(rSemOdo.aviso,null,"sem odo sem aviso");

        // resumir: todos em dia (> 500 km)
        Manutencao.Resumo rDia=Manutencao.resumir(new long[]{98200L,99000L,102000L},94000L);
        eq(rDia.nivel,0,"em dia nivel 0");
        eq(rDia.curto,"Em dia","em dia curto");
        eq(rDia.aviso,null,"em dia sem aviso");

        // resumir: proximo (<= 500 km)
        Manutencao.Resumo rProx=Manutencao.resumir(new long[]{94320L,99000L,-1L},94000L);
        eq(rProx.nivel,1,"proxima nivel 1");
        eq(rProx.indice,0,"proxima indice oleo");
        eq(rProx.curto,"Óleo · 320 km","proxima curto");
        eq(rProx.aviso,"Troca de óleo em 320 km","proxima aviso");

        // resumir: vencida tem prioridade sobre proxima
        Manutencao.Resumo rVenc=Manutencao.resumir(new long[]{93880L,94300L,98000L},94000L);
        eq(rVenc.nivel,2,"vencida nivel 2");
        eq(rVenc.indice,0,"vencida indice oleo");
        eq(rVenc.curto,"Óleo · vencida","vencida curto");
        eq(rVenc.aviso,"Troca de óleo vencida há 120 km","vencida aviso");

        // resumir: entre duas vencidas, vence a mais vencida
        Manutencao.Resumo rMaisVenc=Manutencao.resumir(new long[]{93950L,93700L,-1L},94000L);
        eq(rMaisVenc.nivel,2,"mais vencida nivel 2");
        eq(rMaisVenc.indice,1,"mais vencida indice filtros");
        eq(rMaisVenc.curto,"Filtros · vencida","mais vencida curto");
        eq(rMaisVenc.aviso,"Filtros vencida há 300 km","mais vencida aviso");

        // helpers de acao dos botoes
        eq(Manutencao.marcarFeita(-1L,94000L),104000L,"feita com hodometro");
        eq(Manutencao.marcarFeita(94000L,-1L),104000L,"feita sem hodometro soma 10k");
        eq(Manutencao.marcarFeita(-1L,-1L),10000L,"feita vazia sem hodometro sugere 10k");
        eq(Manutencao.ajustarKm(94000L,90000L,1000L),95000L,"+1k sobre existente");
        eq(Manutencao.ajustarKm(94000L,90000L,-1000L),93000L,"-1k sobre existente");
        eq(Manutencao.ajustarKm(-1L,90000L,1000L),91000L,"+1k vazia usa hodometro");
        eq(Manutencao.ajustarKm(-1L,90000L,-1000L),-1L,"-1k vazia mantem indefinida");
    }
}
