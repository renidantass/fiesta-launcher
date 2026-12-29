package br.com.painel.auto;

import android.content.Context;
import android.media.AudioManager;

final class VolumeVelocidade {
    static final String PREF_MODO="scvModo";
    static final int DESLIGADO=0,SUAVE=1,FORTE=2;
    static final long TIMEOUT_SINAL_MS=15000L;

    private static final int[] SUBIR_SUAVE={55,90};
    private static final int[] DESCER_SUAVE={45,80};
    private static final int[] SUBIR_FORTE={50,75,100};
    private static final int[] DESCER_FORTE={40,65,90};

    final Context ctx;
    final AudioManager audio;
    int alvoAtual;
    int offsetAplicado;
    long ultimoSinalMs=-1L;

    VolumeVelocidade(Context ctx){
        Context app=ctx.getApplicationContext();
        this.ctx=app!=null?app:ctx;
        this.audio=ctx.getSystemService(AudioManager.class);
    }

    int modo(){
        return ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE).getInt(PREF_MODO,DESLIGADO);
    }

    static String rotulo(int modo){
        if(modo==SUAVE)return "Suave";
        if(modo==FORTE)return "Forte";
        return "Desligado";
    }

    static int calcularAlvo(int modo,int kmh,int atual){
        if((modo!=SUAVE&&modo!=FORTE)||kmh<0)return 0;
        int[] subir=modo==SUAVE?SUBIR_SUAVE:SUBIR_FORTE;
        int[] descer=modo==SUAVE?DESCER_SUAVE:DESCER_FORTE;
        int nivel=Math.max(0,Math.min(atual,subir.length));
        while(nivel<subir.length&&kmh>=subir[nivel])nivel++;
        while(nivel>0&&kmh<descer[nivel-1])nivel--;
        return nivel;
    }

    static int resolverAlvo(int modo,int kmh,int atual,long ultimoSinalMs,long agoraMs){
        if(modo!=SUAVE&&modo!=FORTE)return 0;
        if(kmh>=0)return calcularAlvo(modo,kmh,atual);
        if(ultimoSinalMs<0||agoraMs-ultimoSinalMs>TIMEOUT_SINAL_MS)return 0;
        return Math.min(atual,modo==SUAVE?SUBIR_SUAVE.length:SUBIR_FORTE.length);
    }

    static int[] calcularNovoVolume(int volAtual,int maxVol,int offsetAplicado,int alvo){
        if(volAtual<=0||maxVol<=0)return new int[]{volAtual,0};
        int delta=alvo-offsetAplicado;
        int novoVol=Math.max(1,Math.min(maxVol,volAtual+delta));
        int deltaReal=novoVol-volAtual;
        int novoOffset=Math.max(0,offsetAplicado+deltaReal);
        return new int[]{novoVol,novoOffset};
    }

    void atualizar(int kmh,long agoraMs){
        int m=modo();
        if(m==DESLIGADO){
            ultimoSinalMs=-1L;
            restaurar();
            return;
        }
        if(kmh>=0)ultimoSinalMs=agoraMs;
        alvoAtual=resolverAlvo(m,kmh,alvoAtual,ultimoSinalMs,agoraMs);
        aplicar(alvoAtual);
    }

    void restaurar(){
        alvoAtual=0;
        if(offsetAplicado<=0)return;
        aplicar(0);
    }

    private void aplicar(int alvo){
        if(audio==null||audio.getMode()!=AudioManager.MODE_NORMAL||audio.isStreamMute(AudioManager.STREAM_MUSIC))return;
        int volAtual=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maxVol=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int[] res=calcularNovoVolume(volAtual,maxVol,offsetAplicado,alvo);
        int novoVol=res[0];
        offsetAplicado=res[1];
        if(novoVol!=volAtual){
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,novoVol,0);
        }
    }
}
