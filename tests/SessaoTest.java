package br.com.painel.auto;
public class SessaoTest {
    static int total;
    static void ok(boolean cond,String nome){total++;assert cond:nome;}
    public static void main(String[] args){
        // Safe boot: só a partir de 3 subidas sem estabilidade.
        ok(!SessaoRestauravel.deveIgnorarSessao(0),"0 subidas usa sessão");
        ok(!SessaoRestauravel.deveIgnorarSessao(1),"1 subida usa sessão");
        ok(!SessaoRestauravel.deveIgnorarSessao(2),"2 subidas usa sessão");
        ok(SessaoRestauravel.deveIgnorarSessao(3),"3 subidas ignora sessão");
        ok(SessaoRestauravel.deveIgnorarSessao(7),"7 subidas ignora sessão");
        // Páginas restauráveis: só nomes de tela conhecidos.
        for(String p:new String[]{"Início","Rádio","Bluetooth","Telefone","Contatos","Recentes","Música","Climatização","Veículo","Aplicativos","Ajustes"})
            ok(SessaoRestauravel.paginaValida(p),"página válida: "+p);
        ok(!SessaoRestauravel.paginaValida(null),"null inválida");
        ok(!SessaoRestauravel.paginaValida(""),"vazia inválida");
        ok(!SessaoRestauravel.paginaValida("Radio"),"sem acento inválida");
        ok(!SessaoRestauravel.paginaValida("sessao.pagina"),"chave inválida");
        ok(!SessaoRestauravel.paginaValida("Início "),"espaço extra inválida");
        // Última mídia: a chave salva tem prioridade sobre a página.
        ok("radio".equals(SessaoRestauravel.ultimaMidiaDe("radio","Início")),"salva rádio vence página Início");
        ok("musica".equals(SessaoRestauravel.ultimaMidiaDe("musica","Rádio")),"salva música vence página Rádio");
        ok("radio".equals(SessaoRestauravel.ultimaMidiaDe(null,"Rádio")),"fallback página Rádio");
        ok("musica".equals(SessaoRestauravel.ultimaMidiaDe(null,"Música")),"fallback página Música");
        ok("musica".equals(SessaoRestauravel.ultimaMidiaDe(null,"Bluetooth")),"fallback página Bluetooth");
        ok(SessaoRestauravel.ultimaMidiaDe(null,"Início")==null,"Início sem chave é null");
        ok(SessaoRestauravel.ultimaMidiaDe("Spotify","Telefone")==null,"valores estranhos são null");
        System.out.println(total+" verificações de sessão OK");
    }
}
