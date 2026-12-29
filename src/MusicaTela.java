package br.com.painel.auto;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * Tela in-app de Música: suporta projeção (CarLetter AA/CarPlay), Bluetooth
 * (MediaController do com.android.bluetooth + fallback Media_Type=3) e player
 * local (com.imotor.music, Media_Type=2).
 */
final class MusicaTela {
    static final String TAG="MusicaFiesta";
    static final String PKG_MUSICA="com.imotor.music";
    static final String SERVICO="com.imotor.music.MediaPlaybackService";

    final Painel p;
    final Handler ui=new Handler(Looper.getMainLooper());
    Tema t;
    BroadcastReceiver receiver;
    boolean ativo,registrado;
    String canalAtivo=""; // "", "MUSIC", "BTMUSIC"

    // MediaController Bluetooth (com.android.bluetooth)
    MediaController btController;
    MediaController.Callback btCb;
    boolean btTentouHabilitar,btPreparou;
    boolean btA2dpConectado;
    String btDeviceNome="";

    // estado
    String titulo="",artista="",album="";
    Bitmap arte;
    int playState=-1; // -1 parado, 0 pausa, 1 tocando
    long posMs=0,durMs=0,baseUptime=0;
    String modo="";
    String fonte=""; // "" nada, "local" (com.imotor.music), "bt" (Bluetooth), "aa" (CarLetter AA/CarPlay)

    // views
    TextView btnAbrir,btnAbrirVazio,lblTitulo,lblArtista,lblAlbum,lblPos,lblDur,lblVazio,lblVazioSub,selo,lblEstado;
    ImageView cover,bPrev,bPlay,bNext;
    View fundoArte,divCab,divModo;
    LinearLayout grupoVazio;
    final Paint artePaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    final LinearLayout[] modoBtns=new LinearLayout[3];
    final ImageView[] modoIcons=new ImageView[3];
    final TextView[] modoLabels=new TextView[3];
    BarraProgresso barra;

    static final String[] MODOS={"CMD_RANDOM","CMD_REPEAT_ALL","CMD_REPEAT_SINGLE"};
    static final String[] ROTULOS={"Aleatório","Repetir","Repetir uma"};
    static final String[] GLIFOS={"Aleatorio","Repetir","RepetirUm"};

    MusicaTela(Painel host){
        p=host;
        // Sessão restaurável: fonte/faixa/posição como semente até o
        // próximo broadcast MEDIA_*/carletter trazer o estado real.
        try{
            android.content.SharedPreferences s=p.prefs();
            fonte=s.getString("sessao.musica.fonte","");if(fonte==null)fonte="";
            titulo=s.getString("sessao.musica.titulo","");if(titulo==null)titulo="";
            artista=s.getString("sessao.musica.artista","");if(artista==null)artista="";
            album=s.getString("sessao.musica.album","");if(album==null)album="";
            modo=s.getString("sessao.musica.modo","");if(modo==null)modo="";
            playState=s.getInt("sessao.musica.playState",-1);
            posMs=Math.max(0,s.getLong("sessao.musica.posMs",0));
            durMs=Math.max(0,s.getLong("sessao.musica.durMs",0));
            baseUptime=SystemClock.elapsedRealtime();
        }catch(Throwable ignored){}
    }
    void persistirSessao(){SessaoRestauravel.salvarMusica(p,this);}

    // ---------- ciclo ----------
    void limparMidia(){
        titulo="";artista="";album="";arte=null;
        playState=-1;posMs=0;durMs=0;baseUptime=0;
    }
    void entrarCanal(String canal,int workMode){
        if(Painel.projecaoAtual(p)!=null)return;
        if(canal.equals(canalAtivo))return;
        CanalAudio.entrar(p,TAG,canal,workMode,"ARM");
        canalAtivo=canal;
    }
    void iniciar(){
        if(ativo){reavaliarFonte();render();return;}
        ativo=true;
        btPreparou=false;
        registrar();
        reavaliarFonte();
        ui.post(tick);
        render();
        Log.d(TAG,"tela ativa fonte="+fonte);
    }
    void reavaliarFonte(){
        if(!ativo)return;
        String proj=Painel.projecaoAtual(p);
        if(proj!=null){
            if(!"aa".equals(fonte)){limparMidia();fonte="aa";}
            soltarBtController();
            canalAtivo="";
            return;
        }
        if("aa".equals(fonte)){limparMidia();fonte="";}
        if(btConectado()){
            ativarBt();
            return;
        }
        // Consulta assíncrona de perfil A2DP_SINK (11) e MediaSession BT;
        // enquanto não confirmar BT, segue fluxo local.
        consultarBtPerfil();
        ui.postDelayed(this::tentarBtController,250);
        if("bt".equals(fonte)){limparMidia();fonte="";}
        entrarCanal("MUSIC",2);
        pedirAtualizacao();
    }
    void ativarBt(){
        if(!ativo||Painel.projecaoAtual(p)!=null)return;
        if(!"bt".equals(fonte)){
            limparMidia();
            fonte="bt";
        }
        entrarCanal("BTMUSIC",12);
        consultarBtPerfil();
        if(btController!=null)prepararBtController(btController);
        else tentarBtController();
        pedirAtualizacaoBt();
        persistirSessao();
        render();
    }
    void parar(){
        if(!ativo)return;
        ativo=false;
        ui.removeCallbacksAndMessages(null);
        soltarBtController();
        // O receiver fica registrado enquanto a activity vive: os broadcasts do
        // Android Auto/CarPlay são capturados mesmo com outra tela aberta, e a
        // Música abre já preenchida. encerrar() desregistra no onDestroy.
        if(!canalAtivo.isEmpty()){
            if(Painel.projecaoAtual(p)==null)CanalAudio.sair(p,TAG);
            canalAtivo="";
        }
        Log.d(TAG,"tela parada");
    }
    void encerrar(){
        ativo=false;
        ui.removeCallbacksAndMessages(null);
        soltarBtController();
        if(registrado){
            try{p.unregisterReceiver(receiver);}catch(Throwable e){Log.d(TAG,"unregister: "+e);}
            registrado=false;
        }
    }
    void registrar(){
        if(registrado)return;
        receiver=new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){
                if(i==null||i.getAction()==null)return;
                String a=i.getAction();
                if(a.startsWith("action.carletter.")){carletter(i,a);return;}
                if(BluetoothTela.A2DP.equals(a)||BluetoothTela.AVRCP.equals(a)){
                    int s=i.getIntExtra(BluetoothTela.EXTRA_STATE,-1);
                    BluetoothDevice d=null;
                    try{d=(BluetoothDevice)i.getParcelableExtra(BluetoothTela.EXTRA_DEVICE);}catch(Throwable ignored){}
                    if(s==BluetoothProfile.STATE_CONNECTED){
                        btA2dpConectado=true;
                        if(d!=null){String n=BluetoothTela.nome(d);if(!n.isEmpty())btDeviceNome=n;}
                        if(ativo&&Painel.projecaoAtual(p)==null)ativarBt();
                    }else if(s==BluetoothProfile.STATE_DISCONNECTED){
                        btA2dpConectado=false;
                        btDeviceNome="";
                        if("bt".equals(fonte)){
                            soltarBtController();
                            limparMidia();
                            fonte="";
                            if(ativo)reavaliarFonte();
                            render();
                        }
                    }
                    return;
                }
                if(BluetoothAdapter.ACTION_STATE_CHANGED.equals(a)){
                    int s=i.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1);
                    if(s==BluetoothAdapter.STATE_OFF){
                        btA2dpConectado=false;
                        btDeviceNome="";
                        if("bt".equals(fonte)){
                            soltarBtController();
                            limparMidia();
                            fonte="";
                            if(ativo)reavaliarFonte();
                            render();
                        }
                    }
                    return;
                }
                int mediaType=i.getIntExtra("Media_Type",0);
                if(mediaType==3){
                    if(aa())return;
                    if(btController!=null)return;
                    if(!"bt".equals(fonte)){limparMidia();fonte="bt";}
                    if("com.imotor.intent.MEDIA_INFO".equals(a)){
                        String ti=s(i,"Media_Title"),ar=s(i,"Media_Artist"),al=s(i,"Media_Album");
                        if(!ti.equals(titulo))arte=null;
                        titulo=ti;artista=ar;album=al;
                        Log.d(TAG,"bt fallback MEDIA_INFO "+titulo+" / "+artista);
                        persistirSessao();
                        render();
                    }else if("com.imotor.intent.MEDIA_PLAY_STATE".equals(a)){
                        playState=i.getIntExtra("Play_State",-1);
                        baseUptime=SystemClock.elapsedRealtime();
                        Log.d(TAG,"bt fallback PLAY_STATE="+playState);
                        persistirSessao();
                        render();
                    }else if("com.imotor.intent.MEDIA_PLAY_TIME_INFO".equals(a)){
                        long cur=i.getIntExtra("Media_Current_Time",0),tot=i.getIntExtra("Media_Total_Time",0);
                        posMs=Math.max(0,cur)*1000L;
                        if(tot>0)durMs=tot*1000L;
                        baseUptime=SystemClock.elapsedRealtime();
                        renderProgress();
                    }
                    return;
                }
                if(mediaType!=2)return;
                if(aa()||bt())return; // projeção e BT têm prioridade sobre player local
                if(!"local".equals(fonte)){limparMidia();fonte="local";}
                if("com.imotor.intent.MEDIA_INFO".equals(a)){
                    String ti=s(i,"Media_Title"),ar=s(i,"Media_Artist"),al=s(i,"Media_Album");
                    if(!ti.equals(titulo))arte=null;
                    titulo=ti;artista=ar;album=al;
                    Log.d(TAG,"MEDIA_INFO título="+titulo+" artista="+artista+" álbum="+album);
                    persistirSessao();
                    render();
                }else if("com.imotor.intent.MEDIA_PLAY_STATE".equals(a)){
                    playState=i.getIntExtra("Play_State",-1);
                    baseUptime=SystemClock.elapsedRealtime();
                    Log.d(TAG,"PLAY_STATE="+playState);
                    persistirSessao();
                    render();
                }else if("com.imotor.intent.MEDIA_PLAY_TIME_INFO".equals(a)){
                    long cur=i.getIntExtra("Media_Current_Time",0),tot=i.getIntExtra("Media_Total_Time",0);
                    posMs=Math.max(0,cur)*1000L;
                    if(tot>0)durMs=tot*1000L;
                    baseUptime=SystemClock.elapsedRealtime();
                    renderProgress();
                }else if("com.imotor.intent.MEDIA_PLAY_IMAGE_INFO".equals(a)){
                    try{
                        Bundle ex=i.getExtras();
                        Object img=ex!=null?ex.get("Media_Image"):null;
                        if(img instanceof Bundle){
                            Object art=((Bundle)img).get("artwork");
                            if(art instanceof Bitmap){
                                arte=(Bitmap)art;
                                Log.d(TAG,"artwork "+arte.getWidth()+"x"+arte.getHeight());
                                render();
                            }
                        }
                    }catch(Throwable e){Log.d(TAG,"artwork: "+e);}
                }
            }
        };
        IntentFilter f=new IntentFilter();
        f.addAction("com.imotor.intent.MEDIA_INFO");
        f.addAction("com.imotor.intent.MEDIA_PLAY_STATE");
        f.addAction("com.imotor.intent.MEDIA_PLAY_TIME_INFO");
        f.addAction("com.imotor.intent.MEDIA_PLAY_IMAGE_INFO");
        f.addAction("action.carletter.media.id3");
        f.addAction("action.carletter.media.play.status");
        f.addAction("action.carletter.media.album.picture");
        f.addAction(BluetoothTela.A2DP);
        f.addAction(BluetoothTela.AVRCP);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        try{
            if(Build.VERSION.SDK_INT>=33)p.registerReceiver(receiver,f,Context.RECEIVER_EXPORTED);
            else p.registerReceiver(receiver,f);
            registrado=true;
            Log.d(TAG,"receiver registrado");
        }catch(Throwable e){Log.d(TAG,"registerReceiver: "+e);registrado=false;}
    }
    void pedirAtualizacao(){
        try{
            Intent u=new Intent("com.imotor.intent.MEDIA_UPDATE");
            u.setPackage(PKG_MUSICA);
            p.sendBroadcast(u);
            Log.d(TAG,"MEDIA_UPDATE enviado");
        }catch(Throwable e){Log.d(TAG,"MEDIA_UPDATE: "+e);}
    }
    void pedirAtualizacaoBt(){
        try{
            Intent u=new Intent("com.imotor.intent.MEDIA_UPDATE");
            u.setPackage(BluetoothTela.PKG_BTMUSIC);
            p.sendBroadcast(u);
        }catch(Throwable e){Log.d(TAG,"MEDIA_UPDATE bt: "+e);}
    }

    // ---------- Bluetooth (com.android.bluetooth) ----------
    boolean btConectado(){
        if(btController!=null||btA2dpConectado)return true;
        try{
            BluetoothManager bm=(BluetoothManager)p.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad=bm!=null?bm.getAdapter():null;
            if(ad==null||!ad.isEnabled())return false;
            return BluetoothTela.perfil(ad,11)==BluetoothProfile.STATE_CONNECTED;
        }catch(Throwable ignored){return false;}
    }
    void consultarBtPerfil(){
        if(!ativo||Painel.projecaoAtual(p)!=null)return;
        try{
            BluetoothManager bm=(BluetoothManager)p.getSystemService(Context.BLUETOOTH_SERVICE);
            final BluetoothAdapter ad=bm!=null?bm.getAdapter():null;
            if(ad==null||!ad.isEnabled()){btA2dpConectado=false;btDeviceNome="";return;}
            ad.getProfileProxy(p,new BluetoothProfile.ServiceListener(){
                public void onServiceConnected(int profile,BluetoothProfile proxy){
                    List<BluetoothDevice> devs=null;
                    try{devs=proxy!=null?proxy.getConnectedDevices():null;}catch(Throwable ignored){}
                    try{ad.closeProfileProxy(profile,proxy);}catch(Throwable ignored){}
                    final boolean conectado=devs!=null&&!devs.isEmpty();
                    final String devNome=conectado?BluetoothTela.nome(devs.get(0)):"";
                    ui.post(()->{
                        btA2dpConectado=conectado;
                        btDeviceNome=devNome;
                        if(!ativo||Painel.projecaoAtual(p)!=null)return;
                        if(conectado&&!"bt".equals(fonte)){
                            ativarBt();
                        }else if(conectado&&btController!=null){
                            prepararBtController(btController);
                            render();
                        }else if(!conectado&&"bt".equals(fonte)&&btController==null){
                            limparMidia();fonte="";
                            entrarCanal("MUSIC",2);
                            pedirAtualizacao();
                            render();
                        }else{
                            render();
                        }
                    });
                }
                public void onServiceDisconnected(int profile){}
            },11);
        }catch(Throwable e){Log.d(TAG,"consultarBtPerfil: "+e);}
    }
    void prepararBtController(MediaController mc){
        if(mc==null||btPreparou)return;
        try{
            MediaController.TransportControls tc=mc.getTransportControls();
            if(tc!=null){
                tc.prepare();
                btPreparou=true;
                Log.d(TAG,"bt transport prepare() ok");
            }
        }catch(Throwable e){Log.d(TAG,"bt prepare: "+e);}
    }
    void tentarBtController(){
        if(!ativo||btController!=null||Painel.projecaoAtual(p)!=null)return;
        try{
            if(!SessaoMidia.habilitado(p)&&!btTentouHabilitar){
                btTentouHabilitar=true;
                boolean ok=SessaoMidia.habilitar(p);
                Log.d(TAG,"bt habilitar listener="+ok);
                ui.postDelayed(this::tentarBtController,ok?1200:3000);
                return;
            }
            MediaSessionManager msm=(MediaSessionManager)p.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> lista=msm.getActiveSessions(SessaoMidia.componente(p));
            if(lista!=null)for(MediaController mc:lista){
                if(!BluetoothTela.PKG_BT.equals(mc.getPackageName()))continue;
                btController=mc;
                btCb=new MediaController.Callback(){
                    public void onPlaybackStateChanged(PlaybackState s){atualizarBtEstado(s);}
                    public void onMetadataChanged(MediaMetadata m){atualizarBtMeta(m);}
                    public void onSessionDestroyed(){
                        Log.d(TAG,"sessão bt destruída na Música");
                        soltarBtController();
                        if(ativo&&Painel.projecaoAtual(p)==null)ui.postDelayed(MusicaTela.this::tentarBtController,2000);
                    }
                };
                mc.registerCallback(btCb,ui);
                Log.d(TAG,"bt controller ok na Música");
                if(!"bt".equals(fonte)){
                    limparMidia();
                    fonte="bt";
                    entrarCanal("BTMUSIC",12);
                }
                prepararBtController(mc);
                atualizarBtMeta(mc.getMetadata());
                atualizarBtEstado(mc.getPlaybackState());
                break;
            }
            if(btController==null&&bt())ui.postDelayed(this::tentarBtController,3000);
        }catch(SecurityException e){
            Log.d(TAG,"bt getActiveSessions SecurityException: "+e);
            if(bt())ui.postDelayed(this::tentarBtController,2000);
        }catch(Throwable e){
            Log.d(TAG,"tentarBtController: "+e);
            if(bt())ui.postDelayed(this::tentarBtController,3000);
        }
    }
    void soltarBtController(){
        if(btController!=null&&btCb!=null)try{btController.unregisterCallback(btCb);}catch(Throwable ignored){}
        btController=null;btCb=null;btPreparou=false;
    }
    boolean temMetadados(){
        return !titulo.isEmpty()||!artista.isEmpty()||!album.isEmpty();
    }
    void atualizarBtMeta(MediaMetadata m){
        if(!bt())return;
        if(m==null){
            titulo="";artista="";album="";durMs=0;arte=null;
            persistirSessao();
            render();
            return;
        }
        String ti=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_TITLE);
        if(ti.isEmpty())ti=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String ar=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_ARTIST);
        if(ar.isEmpty())ar=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if(ar.isEmpty())ar=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String al=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_ALBUM);
        if(al.isEmpty())al=BluetoothTela.texto(m,MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION);
        android.media.MediaDescription desc=null;
        try{desc=m.getDescription();}catch(Throwable ignored){}
        if(desc!=null){
            if(ti.isEmpty())ti=BluetoothTela.limpo(desc.getTitle());
            if(ar.isEmpty())ar=BluetoothTela.limpo(desc.getSubtitle());
            if(al.isEmpty())al=BluetoothTela.limpo(desc.getDescription());
        }
        if(!ti.equals(titulo))arte=null;
        if(!ti.isEmpty())titulo=ti;
        if(!ar.isEmpty())artista=ar;
        if(!al.isEmpty())album=al;
        long d=m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if(d>0)durMs=d;
        Bitmap b=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if(b==null)b=m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if(b==null)b=m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if(b==null&&desc!=null)b=desc.getIconBitmap();
        if(b!=null)arte=b;
        persistirSessao();
        render();
    }
    void atualizarBtEstado(PlaybackState ps){
        if(!bt())return;
        if(ps==null){playState=(btConectado()||temMetadados())?0:-1;posMs=0;persistirSessao();render();return;}
        int st=ps.getState();
        if(st==PlaybackState.STATE_PLAYING
            ||st==PlaybackState.STATE_BUFFERING
            ||st==PlaybackState.STATE_CONNECTING)playState=1;
        else if(st==PlaybackState.STATE_PAUSED
            ||(st==PlaybackState.STATE_STOPPED&&(btConectado()||temMetadados())))playState=0;
        else playState=-1;
        posMs=Math.max(0,ps.getPosition());
        baseUptime=SystemClock.elapsedRealtime();
        long lp=ps.getLastPositionUpdateTime();
        if(lp>0)posMs=Math.max(0,ps.getPosition()+(playState==1?SystemClock.elapsedRealtime()-lp:0));
        persistirSessao();
        render();
    }

    // ---------- CarLetter (Android Auto / CarPlay) ----------
    void carletter(Intent i,String a){
        if(!"aa".equals(fonte)){limparMidia();fonte="aa";}
        Log.d(TAG,"carletter "+a);
        if(a.endsWith(".id3")){
            String raw=s(i,"id3info");
            Log.d(TAG,"carletter id3 len="+(raw==null?0:raw.length()));
            String ti="",ar="",al="";
            boolean json=false;
            long durId3=0;
            if(raw.startsWith("{")){
                try{
                    JSONObject o=new JSONObject(raw);
                    ti=primeiro(o,"title","song","songName","track","name");
                    ar=primeiro(o,"artist","artistName");
                    al=primeiro(o,"album","albumName");
                    json=true;
                    durId3=duracaoId3(o);
                }catch(Throwable e){Log.d(TAG,"id3 json inválido: "+e);}
            }
            if(!json||ti.isEmpty())ti=raw;
            if(!ti.equals(titulo)){arte=null;posMs=0;durMs=0;}
            titulo=ti;artista=ar;album=al;
            if(durId3>0)durMs=durId3;
            Log.d(TAG,"aa id3 título="+titulo+" artista="+artista+" álbum="+album);
        }else if(a.endsWith(".play.status")){
            int st=i.getIntExtra("playStatus",-1);
            int pt=i.getIntExtra("playTime",0);
            Log.d(TAG,"aa playStatus="+st+" playTime="+pt);
            playState=st==1?1:(st==0?0:-1);
            posMs=Math.max(0,pt)*1000L;
            baseUptime=SystemClock.elapsedRealtime();
            int total=i.getIntExtra("totalTime",i.getIntExtra("duration",i.getIntExtra("totalDuration",0)));
            if(total>0)durMs=total>200000?total:total*1000L;
        }else if(a.endsWith(".album.picture")){
            String raw=s(i,"album");
            Log.d(TAG,"aa album picture len="+raw.length());
            Bitmap b=decodificarAlbum(raw);
            if(b!=null){arte=b;Log.d(TAG,"aa album "+b.getWidth()+"x"+b.getHeight());}
            else Log.d(TAG,"aa album ignorado");
        }
        persistirSessao();
        render();
    }
    static long duracaoId3(JSONObject o){
        String v=primeiro(o,"duration","totalTime","totalDuration","length","durMs");
        if(v.isEmpty())return 0;
        try{
            int sep=v.indexOf(':');
            if(sep>0){
                long mm=Long.parseLong(v.substring(0,sep).trim());
                long ss=Math.round(Double.parseDouble(v.substring(sep+1).trim()));
                return (mm*60+ss)*1000L;
            }
            double n=Double.parseDouble(v.trim());
            if(n<=0)return 0;
            return n>200000?(long)n:(long)(n*1000);
        }catch(Throwable e){return 0;}
    }
    static String primeiro(JSONObject o,String... chaves){
        for(String k:chaves){
            String v=o.optString(k,"");
            if(v!=null&&!v.isEmpty()&&!"null".equals(v))return v;
        }
        return "";
    }
    Bitmap decodificarAlbum(String raw){
        if(raw==null)return null;
        String v=raw.trim();
        if(v.isEmpty())return null;
        try{
            if(v.startsWith("data:")){
                int c=v.indexOf(',');
                if(c<0)return null;
                return bitmapBytes(Base64.decode(v.substring(c+1),Base64.DEFAULT));
            }
            if(v.startsWith("file://"))return bitmapArquivo(Uri.parse(v).getPath());
            if(v.startsWith("content://")){
                try(java.io.InputStream in=p.getContentResolver().openInputStream(Uri.parse(v))){
                    if(in==null)return null;
                    return bitmapBytes(lerTudo(in));
                }
            }
            String baixo=v.toLowerCase(Locale.ROOT);
            if(v.startsWith("/")||baixo.endsWith(".jpg")||baixo.endsWith(".jpeg")
                ||baixo.endsWith(".png")||baixo.endsWith(".webp")||baixo.endsWith(".bmp"))
                return bitmapArquivo(v);
            return bitmapBytes(Base64.decode(v,Base64.DEFAULT));
        }catch(Throwable e){
            Log.d(TAG,"album decode: "+e);
            return null;
        }
    }
    static byte[] lerTudo(java.io.InputStream in) throws java.io.IOException{
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        for(int n;(n=in.read(buf))>0;)out.write(buf,0,n);
        return out.toByteArray();
    }
    static Bitmap bitmapBytes(byte[] dados){
        if(dados==null||dados.length<16)return null;
        try{
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(dados,0,dados.length,bounds);
            if(bounds.outWidth<=0||bounds.outHeight<=0)return null;
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inSampleSize=amostra(bounds.outWidth,bounds.outHeight);
            return BitmapFactory.decodeByteArray(dados,0,dados.length,opt);
        }catch(Throwable e){Log.d(TAG,"bitmap bytes: "+e);return null;}
    }
    static Bitmap bitmapArquivo(String caminho){
        if(caminho==null||caminho.isEmpty())return null;
        try{
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(caminho,bounds);
            if(bounds.outWidth<=0||bounds.outHeight<=0)return null;
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inSampleSize=amostra(bounds.outWidth,bounds.outHeight);
            return BitmapFactory.decodeFile(caminho,opt);
        }catch(Throwable e){Log.d(TAG,"bitmap arquivo: "+e);return null;}
    }
    static int amostra(int w,int h){
        int s=1;
        while(w/s>1024||h/s>1024)s*=2;
        return s;
    }

    // ---------- comandos ----------
    boolean aa(){return Painel.projecaoAtual(p)!=null;}
    boolean bt(){return !aa()&&"bt".equals(fonte);}
    void teclaMidia(int code){
        try{
            AudioManager am=p.audio!=null?p.audio:p.getSystemService(AudioManager.class);
            if(am==null)return;
            for(int acao=0;acao<=1;acao++)am.dispatchMediaKeyEvent(new KeyEvent(acao,code));
            Log.d(TAG,"tecla mídia "+code);
        }catch(Throwable e){Log.d(TAG,"tecla mídia: "+e);}
    }
    void comandoBt(int cmd){
        // 1 play · 2 pause · 4 next · 5 prev
        if(btController!=null){
            try{
                MediaController.TransportControls tc=btController.getTransportControls();
                if(tc!=null){
                    if(cmd==1){prepararBtController(btController);tc.play();}
                    else if(cmd==2)tc.pause();
                    else if(cmd==4)tc.skipToNext();
                    else if(cmd==5)tc.skipToPrevious();
                    Log.d(TAG,"bt transport cmd="+cmd+" playState="+playState);
                    return;
                }
            }catch(Throwable e){Log.d(TAG,"bt transport: "+e);}
        }
        try{
            Intent i=new Intent("com.imotor.btmusic.ACTION_MEDIA_COMMAND");
            i.setPackage(BluetoothTela.PKG_BTMUSIC);
            i.putExtra("CMD_NAME",cmd);
            p.sendBroadcast(i);
            Log.d(TAG,"bt broadcast CMD_NAME="+cmd);
        }catch(Throwable e){Log.d(TAG,"bt broadcast: "+e);}
        ui.postDelayed(this::pedirAtualizacaoBt,350);
    }
    void anterior(){
        if(aa()){teclaMidia(KeyEvent.KEYCODE_MEDIA_PREVIOUS);return;}
        if(bt()){comandoBt(5);return;}
        enviarCmd("CMD_PREV");
    }
    void proxima(){
        if(aa()){teclaMidia(KeyEvent.KEYCODE_MEDIA_NEXT);return;}
        if(bt()){comandoBt(4);return;}
        enviarCmd("CMD_NEXT");
    }
    void enviarCmd(String cmd){
        try{
            Intent i=new Intent("com.imotor.music.ACTION_PLAY_CMD");
            i.setComponent(new ComponentName(PKG_MUSICA,SERVICO));
            i.putExtra("CMD_NAME",cmd);
            p.startService(i);
            Log.d(TAG,"ACTION_PLAY_CMD "+cmd);
        }catch(Throwable e){Log.d(TAG,"cmd "+cmd+": "+e);}
        ui.postDelayed(this::pedirAtualizacao,400);
    }
    void playPause(){
        if(aa()){teclaMidia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);return;}
        if(bt()){comandoBt(playState==1?2:1);return;}
        // Nunca mandar CMD_PAUSE quando não está tocando (o player se mata).
        if(playState==1)enviarCmd("CMD_PAUSE");
        else enviarCmd("CMD_PLAY");
    }
    void modo(int idx){
        if(idx<0||idx>=MODOS.length)return;
        String cmd=MODOS[idx];
        try{
            Intent i=new Intent("com.imotor.music.ACTION_PLAY_MODE");
            i.setComponent(new ComponentName(PKG_MUSICA,SERVICO));
            i.putExtra("CMD_NAME",cmd);
            p.startService(i);
            Log.d(TAG,"ACTION_PLAY_MODE "+cmd);
        }catch(Throwable e){Log.d(TAG,"modo "+cmd+": "+e);}
        modo=cmd;
        persistirSessao();
        render();
    }
    void abrirApp(){
        String proj=Painel.projecaoAtual(p);
        if(proj!=null){
            if("CarPlay".equals(proj))p.runApp("CarPlay","appleplay,carplay,zlink,tlink,autokit");
            else p.runApp("Android Auto","android auto,zlink,tlink,headunit");
            return;
        }
        if(bt()){
            p.bluetooth();
            return;
        }
        p.nativeMedia("Música");
    }

    // ---------- helpers ----------
    TextView txt(String s,int size,int color,boolean bold){
        TextView v=p.label(s,size,color);
        v.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.create("sans-serif",0));
        return v;
    }
    ImageView botao(String nome,String glifo,int x,int y,int lado,Runnable acao){
        ImageView v=new ImageView(p);
        v.setContentDescription(nome);
        v.setImageDrawable(new Emblema(glifo,t.ink));
        int m=p.u(Math.max(0,(lado-44)/2));
        v.setPadding(m,m,m,m);
        v.setFocusable(true);
        v.setOnClickListener(w->acao.run());
        p.place(v,x,y,lado,lado,0);
        t.aplicarBotao(v,t.btn,t.border);
        return v;
    }

    // ---------- tela ----------
    void mostrar(){
        p.palette();p.begin("Música");
        t=p.tema;
        p.root.setBackgroundColor(t.bg);
        p.barra();

        p.place(new View(p),16,82,1248,524,t.card);
        fundoArte=new View(p){
            protected void onDraw(Canvas c){
                Bitmap b=arte;
                if(b==null)return;
                int w=getWidth(),h=getHeight();
                if(w<=0||h<=0)return;
                float escala=Math.max(w/(float)b.getWidth(),h/(float)b.getHeight());
                float sw=w/escala,sh=h/escala;
                float sx=(b.getWidth()-sw)/2f,sy=(b.getHeight()-sh)/2f;
                c.drawBitmap(b,new Rect((int)sx,(int)sy,(int)(sx+sw),(int)(sy+sh)),new RectF(0,0,w,h),artePaint);
                Tema tt=p.tema;
                c.drawColor(Tema.comAlfa(tt.bg,tt.night?185:220));
            }
        };
        fundoArte.setVisibility(View.GONE);
        p.place(fundoArte,16,82,1248,524,0);
        TextView cab=txt("Tocando agora",25,t.ink,true);
        cab.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(cab,40,94,280,48,0);
        selo=txt("",18,t.ink,true);
        selo.setGravity(Gravity.CENTER);
        selo.setSingleLine(true);
        p.place(selo,332,98,190,40,0);
        selo.setVisibility(View.GONE);
        lblEstado=txt("",20,t.ice,true);
        lblEstado.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        lblEstado.setSingleLine(true);lblEstado.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblEstado,680,94,404,48,0);
        btnAbrir=txt("Abrir app",20,t.ink,true);
        btnAbrir.setGravity(Gravity.CENTER);
        btnAbrir.setClickable(true);btnAbrir.setFocusable(true);
        btnAbrir.setOnClickListener(v->abrirApp());
        p.place(btnAbrir,1100,94,140,48,0);
        divCab=new View(p);
        divCab.setBackgroundColor(t.divider);
        p.place(divCab,40,154,1200,1,0);

        cover=new ImageView(p);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        p.place(cover,40,184,360,360,0);

        lblTitulo=txt("",40,t.ink,true);
        lblTitulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblTitulo.setSingleLine(true);lblTitulo.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblTitulo,436,184,804,56,0);
        lblArtista=txt("",25,t.inkSoft,false);
        lblArtista.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblArtista.setSingleLine(true);lblArtista.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblArtista,436,244,804,38,0);
        lblAlbum=txt("",20,t.inkMuted,false);
        lblAlbum.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblAlbum.setSingleLine(true);lblAlbum.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblAlbum,436,284,804,32,0);

        barra=new BarraProgresso(p);
        p.place(barra,436,354,804,16,0);
        lblPos=txt("0:00",20,t.inkMuted,false);
        lblPos.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(lblPos,436,378,160,30,0);
        lblDur=txt("0:00",20,t.inkMuted,false);
        lblDur.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(lblDur,1080,378,160,30,0);

        bPrev=botao("Faixa anterior","Anterior",436,446,92,()->anterior());
        bPlay=botao("Reproduzir ou pausar","Play",548,436,112,()->playPause());
        bNext=botao("Próxima faixa","Proximo",680,446,92,()->proxima());

        divModo=new View(p);
        divModo.setBackgroundColor(t.divider);
        p.place(divModo,832,450,1,84,0);

        // modos de reproducao
        int[] modoX={892,1008,1124};
        for(int i=0;i<3;i++){
            final int idx=i;
            LinearLayout b=new LinearLayout(p);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(p.u(2),p.u(8),p.u(2),p.u(8));
            b.setClickable(true);b.setFocusable(true);
            b.setOnClickListener(v->modo(idx));
            ImageView ic=new ImageView(p);
            b.addView(ic,p.u(34),p.u(34));
            TextView lb=txt(ROTULOS[i],15,t.ink,true);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
            lp.topMargin=p.u(6);
            b.addView(lb,lp);
            p.place(b,modoX[i],446,104,92,0);
            modoBtns[i]=b;modoIcons[i]=ic;modoLabels[i]=lb;
        }

        grupoVazio=new LinearLayout(p);
        grupoVazio.setOrientation(LinearLayout.VERTICAL);
        grupoVazio.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblVazio=txt("Nada tocando",32,t.ink,true);
        lblVazio.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        grupoVazio.addView(lblVazio,new LinearLayout.LayoutParams(-1,-2));
        lblVazioSub=txt("Abra o app de música ou conecte o celular pelo Android Auto ou CarPlay.",21,t.inkMuted,false);
        lblVazioSub.setGravity(Gravity.START);
        lblVazioSub.setLineSpacing(p.u(6),1f);
        LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);
        slp.topMargin=p.u(12);
        grupoVazio.addView(lblVazioSub,slp);
        btnAbrirVazio=txt("Abrir app de música",21,t.onPrimary,true);
        btnAbrirVazio.setGravity(Gravity.CENTER);
        btnAbrirVazio.setClickable(true);btnAbrirVazio.setFocusable(true);
        btnAbrirVazio.setOnClickListener(v->abrirApp());
        LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(p.u(280),p.u(56));
        blp.topMargin=p.u(28);
        grupoVazio.addView(btnAbrirVazio,blp);
        p.place(grupoVazio,448,184,752,360,0);

        p.dock();
        render();
    }

    void moverX(View v,int x){
        if(v==null)return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)v.getLayoutParams();
        int novo=(p.root.getWidth()-p.u(1280))/2+p.u(x);
        if(lp!=null&&lp.leftMargin!=novo){
            lp.leftMargin=novo;
            v.setLayoutParams(lp);
        }
    }

    final Runnable tick=new Runnable(){
        public void run(){
            if(!ativo)return;
            if("Música".equals(p.page))renderProgress();
            ui.postDelayed(this,1000);
        }
    };

    long posAtual(){return BarraProgresso.posAtual(posMs,durMs,playState,baseUptime);}
    TextView progVista;
    String progPosTxt,progDurTxt;
    float progFrac=-1f;
    int progState=Integer.MIN_VALUE;
    boolean progNight;
    void renderProgress(){
        if(lblPos==null||!"Música".equals(p.page))return;
        long pos=posAtual();
        String posTxt=BarraProgresso.tempo(pos),durTxt=BarraProgresso.tempo(durMs);
        float frac=durMs>0?Math.min(1f,(float)pos/(float)durMs):0f;
        boolean tocando=playState==1;
        if(lblPos!=progVista){progVista=lblPos;progPosTxt=null;progDurTxt=null;progFrac=-1f;progState=Integer.MIN_VALUE;}
        if(posTxt.equals(progPosTxt)&&durTxt.equals(progDurTxt)&&frac==progFrac&&playState==progState&&t.night==progNight)return;
        progPosTxt=posTxt;progDurTxt=durTxt;progFrac=frac;progState=playState;progNight=t.night;
        lblPos.setText(posTxt);
        lblDur.setText(durTxt);
        if(lblEstado!=null){
            boolean temRestante=durMs>0&&pos<durMs;
            String estadoTxt;
            if(playState==1)estadoTxt=temRestante?"Faltam "+BarraProgresso.tempo(durMs-pos):"";
            else if(playState==0)estadoTxt=temRestante?"Pausado · faltam "+BarraProgresso.tempo(durMs-pos):"Pausado";
            else estadoTxt="";
            if(!estadoTxt.contentEquals(lblEstado.getText()))lblEstado.setText(estadoTxt);
            lblEstado.setTextColor(tocando?t.ice:t.inkSoft);
        }
        barra.set(frac,tocando,t);
    }

    String seloTexto(){
        String nome=Painel.projecaoAtual(p);
        if(nome!=null&&!nome.isEmpty())return nome;
        if(bt())return "Bluetooth";
        return "Android Auto";
    }
    /** Chamado pelo Painel quando o tipo de projeção muda (conectou/desconectou). */
    void projecaoMudou(){
        String proj=Painel.projecaoAtual(p);
        if(proj!=null){
            if(!"aa".equals(fonte)){limparMidia();fonte="aa";}
            soltarBtController();
            canalAtivo="";
        }else if("aa".equals(fonte)){
            limparMidia();
            fonte="";
            if(ativo)reavaliarFonte();
        }
        atualizarSelo();
        persistirSessao();
        render();
    }
    void atualizarSelo(){
        if(selo==null)return;
        boolean mostrar=aa()||bt();
        if(!mostrar){selo.setVisibility(View.GONE);return;}
        String txt=seloTexto();
        selo.setText(txt);
        selo.setBackground(t.caixa(t.iceSoft,t.ice,1));
        selo.setTextColor(t.night?t.ice:t.primary);
        selo.setContentDescription("Fonte "+txt);
        selo.setVisibility(View.VISIBLE);
    }
    void render(){
        if(lblTitulo==null||!"Música".equals(p.page))return;
        t=p.tema;

        if(divCab!=null)divCab.setBackgroundColor(t.divider);
        if(divModo!=null)divModo.setBackgroundColor(t.divider);

        boolean modoAa=aa();
        boolean modoBt=bt();
        btnAbrir.setText(modoAa?"Abrir":modoBt?"Bluetooth":"Abrir app");
        t.aplicarBotao(btnAbrir,t.btn,t.border);
        btnAbrir.setTextColor(t.ink);

        atualizarSelo();
        boolean vazio=modoAa?false:(modoBt?(!btConectado()&&titulo.isEmpty()&&playState<0):(playState<0&&titulo.isEmpty()));
        if(fundoArte!=null){
            fundoArte.setVisibility(arte!=null?View.VISIBLE:View.GONE);
            if(arte!=null)fundoArte.invalidate();
        }
        btnAbrir.setVisibility(vazio?View.GONE:View.VISIBLE);
        grupoVazio.setVisibility(vazio?View.VISIBLE:View.GONE);
        lblVazio.setTextColor(t.ink);
        lblVazioSub.setTextColor(t.inkMuted);
        t.aplicarBotao(btnAbrirVazio,t.primary,t.primary);
        btnAbrirVazio.setTextColor(t.onPrimary);

        int vis=vazio?View.GONE:View.VISIBLE;
        cover.setVisibility(View.VISIBLE);lblTitulo.setVisibility(vis);lblArtista.setVisibility(vis);lblAlbum.setVisibility(vis);lblEstado.setVisibility(vis);
        barra.setVisibility(vis);lblPos.setVisibility(vis);lblDur.setVisibility(vis);
        bPrev.setVisibility(vis);bPlay.setVisibility(vis);bNext.setVisibility(vis);
        if(vazio){
            cover.setBackground(t.caixa(t.cardAlt,t.border,1));
            int m=p.u(110);
            cover.setPadding(m,m,m,m);
            cover.setImageDrawable(new Emblema("Música",t.inkMuted));
        }

        if(!vazio){
            cover.setBackground(t.caixa(t.cardAlt,t.border,1));
            if(arte!=null){
                cover.setPadding(0,0,0,0);
                cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cover.setImageBitmap(arte);
            }else{
                int m=p.u(110);
                cover.setPadding(m,m,m,m);
                cover.setImageDrawable(new Emblema(modoBt?"Bluetooth":"Música",t.night?t.ice:t.primary));
            }
            if(modoAa&&titulo.isEmpty()){
                lblTitulo.setText(seloTexto()+" conectado");
                lblArtista.setText("Use os controles abaixo ou abra o app");
                lblAlbum.setText("");
                lblAlbum.setVisibility(View.GONE);
            }else if(modoBt&&titulo.isEmpty()){
                lblTitulo.setText("Pronto para tocar");
                lblArtista.setText(!btDeviceNome.isEmpty()?btDeviceNome:"Bluetooth conectado");
                lblAlbum.setText("");
                lblAlbum.setVisibility(View.GONE);
            }else{
                lblTitulo.setText(titulo.isEmpty()?"Faixa desconhecida":titulo);
                lblArtista.setText(artista.isEmpty()?"Sem artista":artista);
                lblAlbum.setText(album);
                lblAlbum.setVisibility(album.isEmpty()?View.GONE:View.VISIBLE);
            }
            lblTitulo.setTextColor(t.ink);
            lblArtista.setTextColor(t.inkSoft);
            lblAlbum.setTextColor(t.inkMuted);

            boolean tocando=playState==1;
            lblEstado.setTextColor(tocando?t.ice:t.inkSoft);
            t.aplicarBotao(bPlay,t.primary,t.primary);
            bPlay.setImageDrawable(new Emblema(tocando?"Pause":"Play",t.onPrimary));
            bPlay.setContentDescription(tocando?"Pausar":"Reproduzir");
            t.aplicarBotao(bPrev,t.btn,t.border);
            bPrev.setImageDrawable(new Emblema("Anterior",t.ink));
            t.aplicarBotao(bNext,t.btn,t.border);
            bNext.setImageDrawable(new Emblema("Proximo",t.ink));

            boolean centralizar=modoAa||modoBt;
            moverX(bPrev,centralizar?670:436);
            moverX(bPlay,centralizar?782:548);
            moverX(bNext,centralizar?914:680);
        }

        boolean mostrarModos=!vazio&&!modoAa&&!modoBt;
        divModo.setVisibility(mostrarModos?View.VISIBLE:View.GONE);
        for(int i=0;i<3;i++)modoBtns[i].setVisibility(mostrarModos?View.VISIBLE:View.GONE);
        for(int i=0;i<3;i++){
            boolean sel=MODOS[i].equals(modo);
            t.aplicarBotao(modoBtns[i],sel?t.primary:t.card,sel?t.primary:t.border);
            modoIcons[i].setImageDrawable(new Emblema(GLIFOS[i],sel?t.onPrimary:(t.night?t.ice:t.primary)));
            modoLabels[i].setTextColor(sel?t.onPrimary:t.ink);
        }
        renderProgress();
    }
    static String s(Intent i,String key){
        String v=i.getStringExtra(key);
        return v==null?"":v.trim();
    }

}
