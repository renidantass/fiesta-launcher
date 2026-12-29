package br.com.painel.auto;
public class FonteTest {
    public static void main(String[] args){
        assert Fonte.rank("com.imotor.btmusic","Música",true)==0;
        assert Fonte.rank("com.imotor.fmam","Music",true)==0;
        assert Fonte.rank("com.spotify.music","Spotify",true)==0;
        assert Fonte.rank("com.example","YouTube Music",true)==0;
        assert Fonte.rank("com.example","Música",false)==0;
        assert Fonte.rank("com.imotor.example","Música",false)==2;
        assert Fonte.rank("com.example","Music player",true)==1;
        System.out.println("7 testes de seleção OK");
    }
}
