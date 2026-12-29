package br.com.painel.auto;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Sessão restaurável + safe boot (Pacote 3).
 *
 * Persiste o estado vivo (página, rádio, músicas local/Bluetooth, volume e
 * modo de tema) nas mesmas prefs "Painel" — portanto entra no Backup.java.
 * Toda leitura/escrita é try/catch: sessão corrompida nunca derruba o boot.
 *
 * Safe boot: contador persistente de subidas sem 30 s de estabilidade.
 * Incrementa a cada onCreate (commit síncrono); zera após ~30 s vivo.
 * Com {@link #LIMITE_CRASHES} ou mais, a subida ignora a sessão salva,
 * adia o init pesado (mapa/foto) e registra boot.safeMode nas prefs
 * (exportado pelo Backup para leitura posterior).
 */
final class SessaoRestauravel {
    static final String TAG="FiestaSessao";
    static final int LIMITE_CRASHES=3;
    static final long ESTAVEL_MS=30000L;
    static final String[] PAGINAS={"Início","Rádio","Bluetooth","Telefone","Contatos","Recentes","Música","Climatização","Veículo","Aplicativos","Ajustes"};

    private static Handler fila;
    private static Handler fila(){
        if(fila==null)fila=new Handler(Looper.getMainLooper());
        return fila;
    }
    private static Runnable zerarPendente;
    private static boolean contadoProcesso;

    private SessaoRestauravel(){}

    static boolean paginaValida(String nome){
        if(nome==null)return false;
        for(String p:PAGINAS)if(p.equals(nome))return true;
        return false;
    }

    /** Decisão pura do safe boot (testável sem Android). */
    static boolean deveIgnorarSessao(int crashCount){return crashCount>=LIMITE_CRASHES;}

    private static SharedPreferences sp(Context ctx){
        return ctx.getSharedPreferences(Backup.PREFS,Context.MODE_PRIVATE);
    }

    /**
     * Chamado no início do onCreate (após auto-import). Incrementa o contador
     * de crashes, decide o safe boot desta subida e agenda o reset após
     * ~30 s estável. Retorna true se esta subida deve ignorar a sessão.
     */
    static boolean iniciarArranque(Painel p){
        boolean seguro=false;
        try{
            SharedPreferences s=sp(p);
            if(contadoProcesso){
                // Recriação da activity no mesmo processo (rotação): não
                // conta de novo nem abandona o safe boot já decidido.
                seguro=s.getBoolean("boot.safeMode",false);
            }else{
                contadoProcesso=true;
                int cont=s.getInt("boot.crashCount",0);
                seguro=deveIgnorarSessao(cont);
                // commit: crash antes dos 30 s precisa manter o incremento.
                s.edit().putInt("boot.crashCount",cont+1)
                    .putBoolean("boot.safeMode",seguro)
                    .putLong("boot.ultimaSubida",System.currentTimeMillis()).commit();
                if(seguro)Log.w(TAG,"safe boot: "+cont+" subidas sem estabilidade; sessão ignorada");
            }
        }catch(Throwable t){seguro=false;}
        try{
            if(zerarPendente!=null)fila().removeCallbacks(zerarPendente);
            final Context app=p.getApplicationContext();
            zerarPendente=()->{
                try{
                    sp(app).edit().putInt("boot.crashCount",0)
                        .putBoolean("boot.safeMode",false)
                        .remove("boot.ultimaSubida").apply();
                    Log.i(TAG,"boot estável por 30 s: contador zerado");
                }catch(Throwable ignored){}
            };
            fila().postDelayed(zerarPendente,ESTAVEL_MS);
        }catch(Throwable ignored){}
        return seguro;
    }

    static void cancelarArranque(){
        try{if(zerarPendente!=null)fila().removeCallbacks(zerarPendente);}catch(Throwable ignored){}
        zerarPendente=null;
    }

    /** Página salva pela sessão anterior, ou null (default Início). */
    static String lerPagina(Context ctx){
        try{
            String pg=sp(ctx).getString("sessao.pagina",null);
            return paginaValida(pg)?pg:null;
        }catch(Throwable t){return null;}
    }

    /** Decisão pura (testável): a chave salva tem prioridade; a página é o fallback. */
    static String ultimaMidiaDe(String salva,String pagina){
        if("radio".equals(salva)||"musica".equals(salva))return salva;
        if("Rádio".equals(pagina))return "radio";
        if("Música".equals(pagina)||"Bluetooth".equals(pagina))return "musica";
        return null;
    }

    /** Última sessão de mídia ("radio"/"musica") ou null; sobrevive à Home. */
    static String lerUltimaMidia(Context ctx){
        try{
            SharedPreferences s=sp(ctx);
            return ultimaMidiaDe(s.getString("sessao.ultimaMidia",null),s.getString("sessao.pagina",null));
        }catch(Throwable t){return null;}
    }

    /** Snapshot completo do estado vivo. Chamado em begin(), onPause e onDestroy. */
    static void salvarTudo(Painel p){
        if(p==null)return;
        try{
            SharedPreferences.Editor ed=sp(p).edit();
            ed.putBoolean(Backup.SENTINELA,true);
            if(paginaValida(p.page))ed.putString("sessao.pagina",p.page);
            // Última sessão de mídia: não é apagada ao voltar à Home, para o
            // atalho Continuar saber para onde voltar (rádio vs. música/BT/AA).
            if("Rádio".equals(p.page))ed.putString("sessao.ultimaMidia","radio");
            else if("Música".equals(p.page)||"Bluetooth".equals(p.page))ed.putString("sessao.ultimaMidia","musica");
            try{ed.putInt("sessao.themeMode",p.mode());}catch(Throwable ignored){}
            if(p.radio!=null)gravarRadio(ed,p.radio);
            if(p.musica!=null)gravarMusica(ed,p.musica);
            if(p.bt!=null)gravarBluetooth(ed,p.bt);
            try{
                if(p.audio!=null){
                    ed.putInt("sessao.volMusica",p.audio.getStreamVolume(AudioManager.STREAM_MUSIC));
                    ed.putInt("sessao.volMax",Math.max(1,p.audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
                }
            }catch(Throwable ignored){}
            ed.apply();
        }catch(Throwable t){Log.w(TAG,"salvar sessão",t);}
        Backup.agendarExportAutomatico(p);
    }

    private static void gravarRadio(SharedPreferences.Editor ed,RadioTela r){
        ed.putInt("sessao.radio.band",r.band);
        ed.putInt("sessao.radio.bandMode",r.bandMode);
        ed.putInt("sessao.radio.freq",r.freq);
        ed.putString("sessao.radio.ps",r.ps==null?"":r.ps);
    }

    /** Persiste rádio a cada sintonia nova e agenda o export automático. */
    static void salvarRadio(Context ctx,RadioTela r){
        if(r==null)return;
        try{
            SharedPreferences.Editor ed=sp(ctx).edit();
            ed.putBoolean(Backup.SENTINELA,true);
            gravarRadio(ed,r);
            ed.apply();
        }catch(Throwable t){Log.w(TAG,"salvar rádio",t);return;}
        Backup.agendarExportAutomatico(ctx);
    }

    private static void gravarMusica(SharedPreferences.Editor ed,MusicaTela m){
        ed.putString("sessao.musica.fonte",m.fonte==null?"":m.fonte);
        ed.putString("sessao.musica.titulo",m.titulo==null?"":m.titulo);
        ed.putString("sessao.musica.artista",m.artista==null?"":m.artista);
        ed.putString("sessao.musica.album",m.album==null?"":m.album);
        ed.putString("sessao.musica.modo",m.modo==null?"":m.modo);
        ed.putInt("sessao.musica.playState",m.playState);
        long pos=m.posMs;
        try{pos=m.posAtual();}catch(Throwable ignored){}
        ed.putLong("sessao.musica.posMs",Math.max(0,pos));
        ed.putLong("sessao.musica.durMs",Math.max(0,m.durMs));
    }

    /** Persiste a música local/projetada a cada mudança de faixa/estado/modo. */
    static void salvarMusica(Context ctx,MusicaTela m){
        if(m==null)return;
        try{
            SharedPreferences.Editor ed=sp(ctx).edit();
            ed.putBoolean(Backup.SENTINELA,true);
            gravarMusica(ed,m);
            ed.apply();
        }catch(Throwable t){Log.w(TAG,"salvar música",t);return;}
        Backup.agendarExportAutomatico(ctx);
    }

    private static void gravarBluetooth(SharedPreferences.Editor ed,BluetoothTela b){
        ed.putString("sessao.bt.titulo",b.titulo==null?"":b.titulo);
        ed.putString("sessao.bt.artista",b.artista==null?"":b.artista);
        ed.putString("sessao.bt.album",b.album==null?"":b.album);
        ed.putInt("sessao.bt.playState",b.playState);
        long pos=b.posMs;
        try{pos=b.posAtual();}catch(Throwable ignored){}
        ed.putLong("sessao.bt.posMs",Math.max(0,pos));
        ed.putLong("sessao.bt.durMs",Math.max(0,b.durMs));
    }

    /** Restaura o volume STREAM_MUSIC salvo (único stream modelado no app). */
    static void restaurarVolume(Painel p){
        try{
            if(p.audio==null)return;
            SharedPreferences s=sp(p);
            int vol=s.getInt("sessao.volMusica",-1);
            int max=s.getInt("sessao.volMax",0);
            if(vol<0||max<=0||vol>max)return;
            if(p.audio.getStreamVolume(AudioManager.STREAM_MUSIC)!=vol)
                p.audio.setStreamVolume(AudioManager.STREAM_MUSIC,vol,0);
        }catch(Throwable t){Log.w(TAG,"restaurar volume",t);}
    }
}
