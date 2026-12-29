package br.com.painel.auto;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tela in-app de Bluetooth: player AVRCP/A2DP (MediaController do com.android.bluetooth)
 * com fallback para os broadcasts do com.imotor.btmusic, e lista de aparelhos pareados.
 */
final class BluetoothTela {
    static final String TAG="BluetoothFiesta";
    static final String PKG_BT="com.android.bluetooth";
    static final String PKG_BTMUSIC="com.imotor.btmusic";
    static final String A2DP="android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED";
    static final String AVRCP="android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED";
    static final String HFP_CLIENT="android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED";
    static final String EXTRA_DEVICE="android.bluetooth.device.extra.DEVICE";
    static final String EXTRA_STATE="android.bluetooth.profile.extra.STATE";
    static final int[] PERFIS_BT={11,12,16}; // A2DP_SINK, AVRCP_CONTROLLER, HEADSET_CLIENT

    final Painel p;
    final Handler ui=new Handler(Looper.getMainLooper());
    Tema t;
    BluetoothAdapter adapter;
    BroadcastReceiver receiver;
    boolean ativo,registrado;

    // media controller (com.android.bluetooth)
    MediaController controller;
    MediaController.Callback cb;
    boolean tentouHabilitar,preparouController;

    // estado
    final Set<String> conectados=new HashSet<>();
    final Map<Integer,Set<String>> conectadosPorPerfil=new HashMap<>();
    final Map<String,BluetoothDevice> dispositivosConectados=new LinkedHashMap<>();
    String titulo="",artista="",album="";
    Bitmap arte;
    int playState=-1; // -1 parado/desconectado, 0 pausa, 1 tocando
    long posMs=0,durMs=0,baseUptime=0;

    // pareamento in-app
    final Map<String,BluetoothDevice> disponiveis=new LinkedHashMap<>();
    final Map<String,String> bondEstado=new HashMap<>(); // endereco -> bond/falhou
    boolean descobrindo;

    // views
    TextView btnAbrir,lblEstadoPlayer,lblTitulo,lblArtista,lblAlbum,lblPos,lblDur,lblVazio,lblVazioSub,lblListaVazia,lblStatus,bParear,lblDica;
    ImageView cover,icVazio,bPrev,bPlay,bNext;
    View divEsq,divDir,divRodape;
    LinearLayout grupoVazio;
    BarraProgresso barra;
    ScrollView rolagem;
    LinearLayout lista;
    String sigLista="";

    BluetoothTela(Painel host){
        p=host;
        // Sessão restaurável: faixa/posição como semente até o próximo
        // broadcast A2DP/AVRCP trazer o estado real.
        try{
            android.content.SharedPreferences s=p.prefs();
            titulo=s.getString("sessao.bt.titulo","");if(titulo==null)titulo="";
            artista=s.getString("sessao.bt.artista","");if(artista==null)artista="";
            album=s.getString("sessao.bt.album","");if(album==null)album="";
            playState=s.getInt("sessao.bt.playState",-1);
            posMs=Math.max(0,s.getLong("sessao.bt.posMs",0));
            durMs=Math.max(0,s.getLong("sessao.bt.durMs",0));
            baseUptime=SystemClock.elapsedRealtime();
        }catch(Throwable ignored){}
    }

    // ---------- ciclo ----------
    void iniciar(){
        if(ativo){render();return;}
        ativo=true;
        preparouController=false;
        disponiveis.clear();bondEstado.clear();descobrindo=false;
        CanalAudio.entrar(p,TAG,"BTMUSIC",12,"ARM");
        try{
            BluetoothManager bm=(BluetoothManager)p.getSystemService(Context.BLUETOOTH_SERVICE);
            adapter=bm!=null?bm.getAdapter():null;
        }catch(Throwable e){Log.d(TAG,"adapter: "+e);}
        registrar();
        consultarPerfisConectados();
        pedirEstado();
        ui.postDelayed(this::tentarController,300);
        ui.post(tick);
        render();
        Log.d(TAG,"tela ativa adapter="+(adapter!=null));
    }
    void parar(){
        if(!ativo&&!registrado&&controller==null)return;
        ativo=false;
        ui.removeCallbacksAndMessages(null);
        try{if(adapter!=null&&adapter.isDiscovering())adapter.cancelDiscovery();}catch(Throwable ignored){}
        descobrindo=false;disponiveis.clear();bondEstado.clear();
        if(registrado){
            try{p.unregisterReceiver(receiver);}catch(Throwable e){Log.d(TAG,"unregister: "+e);}
            registrado=false;
        }
        soltarController();
        CanalAudio.sair(p,TAG);
        Log.d(TAG,"tela parada");
    }
    void registrar(){
        if(registrado)return;
        receiver=new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){
                if(i==null||i.getAction()==null)return;
                String a=i.getAction();
                if(BluetoothAdapter.ACTION_STATE_CHANGED.equals(a)){
                    int s=i.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1);
                    Log.d(TAG,"adapter state="+s);
                    if(s==BluetoothAdapter.STATE_OFF){
                        conectados.clear();conectadosPorPerfil.clear();dispositivosConectados.clear();
                        playState=-1;descobrindo=false;disponiveis.clear();bondEstado.clear();
                    }else if(s==BluetoothAdapter.STATE_ON){
                        consultarPerfisConectados();
                    }
                    render();
                }else if(BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(a)){
                    descobrindo=true;disponiveis.clear();bondEstado.clear();
                    Log.d(TAG,"discovery iniciada");
                    render();
                }else if(BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(a)){
                    descobrindo=false;
                    Log.d(TAG,"discovery finalizada");
                    render();
                }else if(BluetoothDevice.ACTION_FOUND.equals(a)){
                    BluetoothDevice d=null;
                    try{d=(BluetoothDevice)i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);}catch(Throwable ignored){}
                    if(d==null)return;
                    String n=null;
                    try{n=d.getName();}catch(Throwable ignored){}
                    if(n==null||n.trim().isEmpty())return;
                    String ad=addr(d);
                    if(ad.isEmpty())return;
                    int bs=BluetoothDevice.BOND_NONE;
                    try{bs=d.getBondState();}catch(Throwable ignored){}
                    if(bs==BluetoothDevice.BOND_BONDED)return;
                    if(!disponiveis.containsKey(ad)){
                        disponiveis.put(ad,d);
                        Log.d(TAG,"encontrado "+n.trim()+" "+ad);
                        render();
                    }
                }else if(BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(a)){
                    BluetoothDevice d=null;
                    try{d=(BluetoothDevice)i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);}catch(Throwable ignored){}
                    int bs=i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE,BluetoothDevice.ERROR);
                    int prev=i.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE,BluetoothDevice.ERROR);
                    String ad=d!=null?addr(d):"";
                    Log.d(TAG,"bond state="+bs+" prev="+prev+" device="+ad);
                    if(!ad.isEmpty()){
                        if(bs==BluetoothDevice.BOND_BONDING)bondEstado.put(ad,"bonding");
                        else if(bs==BluetoothDevice.BOND_BONDED){bondEstado.put(ad,"bonded");disponiveis.remove(ad);}
                        else if(bs==BluetoothDevice.BOND_NONE){
                            if(prev==BluetoothDevice.BOND_BONDING)bondEstado.put(ad,"failed");
                            else bondEstado.remove(ad);
                        }
                    }
                    render();
                }else if(A2DP.equals(a)||AVRCP.equals(a)||HFP_CLIENT.equals(a)){
                    int s=i.getIntExtra(EXTRA_STATE,-1);
                    BluetoothDevice d=null;
                    try{d=(BluetoothDevice)i.getParcelableExtra(EXTRA_DEVICE);}catch(Throwable ignored){}
                    String ad=d!=null?addr(d):"";
                    Log.d(TAG,(A2DP.equals(a)?"a2dp":AVRCP.equals(a)?"avrcp":"hfp")+" state="+s+" device="+ad);
                    if(s==BluetoothProfile.STATE_CONNECTED&&!ad.isEmpty()){
                        conectados.add(ad);
                        if(d!=null)dispositivosConectados.put(ad,d);
                    }else if(s==BluetoothProfile.STATE_DISCONNECTED&&!ad.isEmpty()){
                        conectados.remove(ad);
                        dispositivosConectados.remove(ad);
                    }
                    consultarPerfisConectados();
                    render();
                }else if("com.imotor.intent.MEDIA_INFO".equals(a)){
                    if(i.getIntExtra("Media_Type",0)!=3)return;
                    if(controller!=null){Log.d(TAG,"MEDIA_INFO ignorado (controller ativo)");return;}
                    String ti=s(i,"Media_Title"),ar=s(i,"Media_Artist"),al=s(i,"Media_Album");
                    if(!ti.equals(titulo)){arte=null;}
                    titulo=ti;artista=ar;album=al;
                    Log.d(TAG,"fallback MEDIA_INFO "+titulo+" / "+artista);
                    render();
                }else if("com.imotor.intent.MEDIA_PLAY_STATE".equals(a)){
                    if(i.getIntExtra("Media_Type",0)!=3)return;
                    if(controller!=null)return;
                    playState=i.getIntExtra("Play_State",-1);
                    baseUptime=SystemClock.elapsedRealtime();
                    Log.d(TAG,"fallback PLAY_STATE "+playState);
                    render();
                }else if("com.imotor.intent.MEDIA_PLAY_TIME_INFO".equals(a)){
                    if(i.getIntExtra("Media_Type",0)!=3)return;
                    if(controller!=null)return;
                    long cur=i.getIntExtra("Media_Current_Time",0),tot=i.getIntExtra("Media_Total_Time",0);
                    posMs=Math.max(0,cur)*1000L;
                    if(tot>0)durMs=tot*1000L;
                    baseUptime=SystemClock.elapsedRealtime();
                    renderProgress();
                }
            }
        };
        IntentFilter f=new IntentFilter();
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        f.addAction(BluetoothDevice.ACTION_FOUND);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        f.addAction(A2DP);
        f.addAction(AVRCP);
        f.addAction(HFP_CLIENT);
        f.addAction("com.imotor.intent.MEDIA_INFO");
        f.addAction("com.imotor.intent.MEDIA_PLAY_STATE");
        f.addAction("com.imotor.intent.MEDIA_PLAY_TIME_INFO");
        try{
            if(Build.VERSION.SDK_INT>=33)p.registerReceiver(receiver,f,Context.RECEIVER_EXPORTED);
            else p.registerReceiver(receiver,f);
            registrado=true;
            Log.d(TAG,"receiver registrado");
        }catch(Throwable e){Log.d(TAG,"registerReceiver: "+e);registrado=false;}
    }
    void consultarPerfisConectados(){
        if(!ativo||adapter==null||!ligado())return;
        for(final int prof:PERFIS_BT){
            try{
                adapter.getProfileProxy(p,new BluetoothProfile.ServiceListener(){
                    public void onServiceConnected(int profile,BluetoothProfile proxy){
                        List<BluetoothDevice> devs=null;
                        try{devs=proxy!=null?proxy.getConnectedDevices():null;}catch(Throwable ignored){}
                        try{adapter.closeProfileProxy(profile,proxy);}catch(Throwable ignored){}
                        final List<BluetoothDevice> encontrados=devs;
                        ui.post(()->{
                            if(!ativo)return;
                            Set<String> deste=new HashSet<>();
                            if(encontrados!=null){
                                for(BluetoothDevice d:encontrados){
                                    String ad=addr(d);
                                    if(!ad.isEmpty()){
                                        deste.add(ad);
                                        dispositivosConectados.put(ad,d);
                                    }
                                }
                            }
                            conectadosPorPerfil.put(profile,deste);
                            Set<String> uniao=new HashSet<>();
                            for(Set<String> st:conectadosPorPerfil.values())uniao.addAll(st);
                            conectados.clear();
                            conectados.addAll(uniao);
                            dispositivosConectados.keySet().retainAll(uniao);
                            if(controller!=null&&a2dpConectado())prepararController(controller);
                            render();
                        });
                    }
                    public void onServiceDisconnected(int profile){}
                },prof);
            }catch(Throwable e){Log.d(TAG,"getProfileProxy "+prof+": "+e);}
        }
    }
    void pedirEstado(){
        try{
            Intent u=new Intent("com.imotor.intent.MEDIA_UPDATE");
            u.setPackage(PKG_BTMUSIC);
            p.sendBroadcast(u);
        }catch(Throwable e){Log.d(TAG,"MEDIA_UPDATE: "+e);}
    }

    // ---------- MediaController do com.android.bluetooth ----------
    void prepararController(MediaController mc){
        if(mc==null||preparouController)return;
        try{
            MediaController.TransportControls tc=mc.getTransportControls();
            if(tc!=null){
                tc.prepare();
                preparouController=true;
                Log.d(TAG,"transport prepare() ok");
            }
        }catch(Throwable e){Log.d(TAG,"prepare: "+e);}
    }
    void tentarController(){
        if(!ativo||controller!=null)return;
        try{
            if(!SessaoMidia.habilitado(p)&&!tentouHabilitar){
                tentouHabilitar=true;
                boolean ok=SessaoMidia.habilitar(p);
                Log.d(TAG,"habilitar listener="+ok);
                ui.postDelayed(this::tentarController,ok?1200:3000);
                return;
            }
            MediaSessionManager msm=(MediaSessionManager)p.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> lista=msm.getActiveSessions(SessaoMidia.componente(p));
            Log.d(TAG,"getActiveSessions="+(lista!=null?lista.size():0));
            if(lista!=null)for(MediaController mc:lista){
                if(!PKG_BT.equals(mc.getPackageName()))continue;
                controller=mc;
                cb=new MediaController.Callback(){
                    public void onPlaybackStateChanged(PlaybackState s){atualizarEstado(s);}
                    public void onMetadataChanged(MediaMetadata m){atualizarMeta(m);}
                    public void onSessionDestroyed(){
                        Log.d(TAG,"sessão bluetooth destruída");
                        soltarController();
                        if(ativo)ui.postDelayed(BluetoothTela.this::tentarController,2000);
                    }
                };
                mc.registerCallback(cb,ui);
                Log.d(TAG,"controller bluetooth ok");
                if(a2dpConectado())prepararController(mc);
                atualizarMeta(mc.getMetadata());
                atualizarEstado(mc.getPlaybackState());
                break;
            }
            if(controller==null)ui.postDelayed(this::tentarController,3000);
        }catch(SecurityException e){
            Log.d(TAG,"getActiveSessions SecurityException: "+e);
            ui.postDelayed(this::tentarController,2000);
        }catch(Throwable e){
            Log.d(TAG,"tentarController: "+e);
            ui.postDelayed(this::tentarController,3000);
        }
    }
    void soltarController(){
        if(controller!=null&&cb!=null)try{controller.unregisterCallback(cb);}catch(Throwable ignored){}
        controller=null;cb=null;preparouController=false;
    }
    void atualizarMeta(MediaMetadata m){
        if(m==null){
            titulo="";artista="";album="";durMs=0;arte=null;
            render();
            return;
        }
        String ti=texto(m,MediaMetadata.METADATA_KEY_TITLE);
        if(ti.isEmpty())ti=texto(m,MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String ar=texto(m,MediaMetadata.METADATA_KEY_ARTIST);
        if(ar.isEmpty())ar=texto(m,MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if(ar.isEmpty())ar=texto(m,MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String al=texto(m,MediaMetadata.METADATA_KEY_ALBUM);
        if(al.isEmpty())al=texto(m,MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION);
        android.media.MediaDescription desc=null;
        try{desc=m.getDescription();}catch(Throwable ignored){}
        if(desc!=null){
            if(ti.isEmpty())ti=limpo(desc.getTitle());
            if(ar.isEmpty())ar=limpo(desc.getSubtitle());
            if(al.isEmpty())al=limpo(desc.getDescription());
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
        Log.d(TAG,"meta título="+titulo+" artista="+artista+" álbum="+album+" dur="+durMs+" arte="+(arte!=null));
        render();
    }
    boolean temMetadados(){
        return !titulo.isEmpty()||!artista.isEmpty()||!album.isEmpty();
    }
    void atualizarEstado(PlaybackState ps){
        if(ps==null){playState=(a2dpConectado()||temMetadados())?0:-1;posMs=0;render();return;}
        int st=ps.getState();
        if(st==PlaybackState.STATE_PLAYING
            ||st==PlaybackState.STATE_BUFFERING
            ||st==PlaybackState.STATE_CONNECTING)playState=1;
        else if(st==PlaybackState.STATE_PAUSED
            ||(st==PlaybackState.STATE_STOPPED&&(a2dpConectado()||temMetadados())))playState=0;
        else playState=-1;
        posMs=Math.max(0,ps.getPosition());
        baseUptime=SystemClock.elapsedRealtime();
        long lp=ps.getLastPositionUpdateTime();
        if(lp>0)posMs=Math.max(0,ps.getPosition()+(playState==1?SystemClock.elapsedRealtime()-lp:0));
        Log.d(TAG,"estado state="+st+" -> "+playState+" pos="+posMs);
        render();
    }
    static String texto(MediaMetadata m,String key){
        CharSequence c=m.getText(key);
        return c==null?"":c.toString().trim();
    }
    static String limpo(CharSequence c){return c==null?"":c.toString().trim();}

    // ---------- estado do adaptador ----------
    boolean ligado(){
        try{return adapter!=null&&adapter.isEnabled();}catch(Throwable e){return false;}
    }
    static int perfil(BluetoothAdapter a,int id){
        try{return a.getProfileConnectionState(id);}catch(Throwable e){return -1;}
    }
    boolean a2dpConectado(){
        if(adapter==null)return false;
        return perfil(adapter,11)==BluetoothProfile.STATE_CONNECTED
            ||perfil(adapter,12)==BluetoothProfile.STATE_CONNECTED
            ||(!conectados.isEmpty());
    }
    String nomeConectado(){
        for(BluetoothDevice d:dispositivosConectados.values()){
            String n=nome(d);
            if(!n.isEmpty())return n;
        }
        if(ligado()&&adapter!=null)try{
            Set<BluetoothDevice> s=adapter.getBondedDevices();
            if(s!=null)for(BluetoothDevice d:s){
                if(conectados.contains(addr(d))){
                    String n=nome(d);
                    if(!n.isEmpty())return n;
                }
            }
        }catch(Throwable ignored){}
        return "";
    }

    // ---------- acoes ----------
    void comando(int cmd){
        // 1 play · 2 pause · 3 toggle · 4 next · 5 prev
        if(controller!=null){
            try{
                MediaController.TransportControls tc=controller.getTransportControls();
                if(tc!=null){
                    if(cmd==1){prepararController(controller);tc.play();}
                    else if(cmd==2)tc.pause();
                    else if(cmd==3){if(playState==1)tc.pause();else{prepararController(controller);tc.play();}}
                    else if(cmd==4)tc.skipToNext();
                    else if(cmd==5)tc.skipToPrevious();
                    Log.d(TAG,"transport cmd="+cmd+" playState="+playState);
                    return;
                }
            }catch(Throwable e){Log.d(TAG,"transport: "+e);}
        }
        try{
            Intent i=new Intent("com.imotor.btmusic.ACTION_MEDIA_COMMAND");
            i.setPackage(PKG_BTMUSIC);
            i.putExtra("CMD_NAME",cmd);
            p.sendBroadcast(i);
            Log.d(TAG,"broadcast btmusic CMD_NAME="+cmd);
        }catch(Throwable e){Log.d(TAG,"broadcast: "+e);}
        ui.postDelayed(this::pedirEstado,350);
    }
    void playPause(){comando(playState==1?2:1);}
    void abrirApp(){p.runApp("Bluetooth","bt audio,bt áudio,bluetooth");}
    void parear(){
        if(!ligado()){render();return;}
        try{
            if(adapter.isDiscovering()){adapter.cancelDiscovery();return;}
            bondEstado.clear();disponiveis.clear();
            boolean ok=adapter.startDiscovery();
            Log.d(TAG,"startDiscovery="+ok);
        }catch(Throwable e){Log.d(TAG,"parear: "+e);}
        render();
    }
    void parearDispositivo(BluetoothDevice d){
        if(d==null)return;
        String ad=addr(d);
        if("bonding".equals(bondEstado.get(ad)))return;
        try{
            int bs=d.getBondState();
            if(bs==BluetoothDevice.BOND_BONDED){bondEstado.remove(ad);render();return;}
            boolean ok=d.createBond();
            Log.d(TAG,"createBond "+ad+" = "+ok);
            bondEstado.put(ad,ok?"bonding":"failed");
        }catch(Throwable e){
            Log.d(TAG,"createBond: "+e);
            bondEstado.put(ad,"failed");
        }
        render();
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
        p.palette();p.begin("Bluetooth");
        t=p.tema;
        p.root.setBackgroundColor(t.bg);
        p.barra();

        // card esquerdo: jogador
        p.place(new View(p),16,82,528,524,t.card);
        TextView cab=txt("Tocando agora",25,t.ink,true);
        cab.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(cab,36,94,280,48,0);
        btnAbrir=txt("Abrir app",20,t.ink,true);
        btnAbrir.setGravity(Gravity.CENTER);
        btnAbrir.setClickable(true);btnAbrir.setFocusable(true);
        btnAbrir.setOnClickListener(v->abrirApp());
        p.place(btnAbrir,380,94,144,48,0);
        divEsq=new View(p);
        divEsq.setBackgroundColor(t.divider);
        p.place(divEsq,36,154,488,1,0);

        cover=new ImageView(p);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        p.place(cover,36,178,180,180,0);

        lblEstadoPlayer=txt("",17,t.ice,true);
        lblEstadoPlayer.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblEstadoPlayer.setSingleLine(true);
        p.place(lblEstadoPlayer,236,200,288,24,0);
        lblTitulo=txt("",28,t.ink,true);
        lblTitulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblTitulo.setSingleLine(true);lblTitulo.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblTitulo,236,226,288,44,0);
        lblArtista=txt("",22,t.inkSoft,false);
        lblArtista.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblArtista.setSingleLine(true);lblArtista.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblArtista,236,272,288,32,0);
        lblAlbum=txt("",19,t.inkMuted,false);
        lblAlbum.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblAlbum.setSingleLine(true);lblAlbum.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblAlbum,236,306,288,28,0);

        barra=new BarraProgresso(p);
        p.place(barra,36,384,488,16,0);
        lblPos=txt("0:00",18,t.inkMuted,false);
        lblPos.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(lblPos,36,406,120,28,0);
        lblDur=txt("0:00",18,t.inkMuted,false);
        lblDur.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(lblDur,404,406,120,28,0);

        bPrev=botao("Faixa anterior","Anterior",114,466,88,()->comando(5));
        bPlay=botao("Reproduzir ou pausar","Play",226,456,108,()->playPause());
        bNext=botao("Próxima faixa","Proximo",358,466,88,()->comando(4));

        grupoVazio=new LinearLayout(p);
        grupoVazio.setOrientation(LinearLayout.VERTICAL);
        grupoVazio.setGravity(Gravity.CENTER);
        grupoVazio.setPadding(p.u(24),0,p.u(24),0);
        icVazio=new ImageView(p);
        icVazio.setImageDrawable(new Emblema("Bluetooth",t.cabLineSoft));
        grupoVazio.addView(icVazio,new LinearLayout.LayoutParams(p.u(56),p.u(56)));
        lblVazio=txt("",24,t.inkSoft,true);
        lblVazio.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vlp=new LinearLayout.LayoutParams(-1,-2);
        vlp.topMargin=p.u(20);
        grupoVazio.addView(lblVazio,vlp);
        lblVazioSub=txt("Conecte pelo celular ou toque em Parear ao lado.",19,t.inkMuted,false);
        lblVazioSub.setGravity(Gravity.CENTER);
        lblVazioSub.setLineSpacing(p.u(4),1f);
        LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);
        slp.topMargin=p.u(10);
        grupoVazio.addView(lblVazioSub,slp);
        p.place(grupoVazio,36,164,488,420,0);

        // card direito: aparelhos
        p.place(new View(p),556,82,708,524,t.card);
        TextView cabDir=txt("Aparelhos Bluetooth",25,t.ink,true);
        cabDir.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(cabDir,580,94,300,48,0);
        lblStatus=txt("",20,t.inkMuted,true);
        lblStatus.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        lblStatus.setSingleLine(true);lblStatus.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblStatus,890,94,350,48,0);
        divDir=new View(p);
        divDir.setBackgroundColor(t.divider);
        p.place(divDir,580,154,660,1,0);

        lista=new LinearLayout(p);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolagem=new ScrollView(p);
        rolagem.setVerticalScrollBarEnabled(false);
        rolagem.setFillViewport(true);
        rolagem.addView(lista,new ScrollView.LayoutParams(-1,-2));
        p.place(rolagem,580,164,660,354,0);
        lblListaVazia=txt("",22,t.inkMuted,false);
        lblListaVazia.setGravity(Gravity.CENTER);
        p.place(lblListaVazia,580,260,660,140,0);

        divRodape=new View(p);
        divRodape.setBackgroundColor(t.divider);
        p.place(divRodape,580,528,660,1,0);
        lblDica=txt("Toque em Parear para buscar aparelhos",19,t.inkMuted,false);
        lblDica.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        lblDica.setSingleLine(true);lblDica.setEllipsize(TextUtils.TruncateAt.END);
        p.place(lblDica,580,540,420,52,0);
        bParear=txt("Parear",21,t.onPrimary,true);
        bParear.setGravity(Gravity.CENTER);
        bParear.setClickable(true);bParear.setFocusable(true);
        bParear.setOnClickListener(v->parear());
        p.place(bParear,1016,540,224,52,0);

        p.dock();
        sigLista="";
        render();
    }

    final Runnable tick=new Runnable(){
        public void run(){
            if(!ativo)return;
            if("Bluetooth".equals(p.page))renderProgress();
            ui.postDelayed(this,1000);
        }
    };

    long posAtual(){return BarraProgresso.posAtual(posMs,durMs,playState,baseUptime);}
    TextView progVista;
    String progPosTxt,progDurTxt;
    float progFrac=-1f;
    boolean progPlay,progNight;
    void renderProgress(){
        if(lblPos==null||!"Bluetooth".equals(p.page))return;
        long pos=posAtual();
        String posTxt=BarraProgresso.tempo(pos),durTxt=BarraProgresso.tempo(durMs);
        float frac=durMs>0?Math.min(1f,(float)pos/(float)durMs):0f;
        boolean tocando=playState==1;
        if(lblPos!=progVista){progVista=lblPos;progPosTxt=null;progDurTxt=null;progFrac=-1f;}
        if(posTxt.equals(progPosTxt)&&durTxt.equals(progDurTxt)&&frac==progFrac&&tocando==progPlay&&t.night==progNight)return;
        progPosTxt=posTxt;progDurTxt=durTxt;progFrac=frac;progPlay=tocando;progNight=t.night;
        lblPos.setText(posTxt);
        lblDur.setText(durTxt);
        barra.set(frac,tocando,t);
    }

    void render(){
        if(lblTitulo==null||!"Bluetooth".equals(p.page))return;
        t=p.tema;
        boolean ligado=ligado();
        boolean conectado=a2dpConectado();

        // divisores internos
        if(divEsq!=null)divEsq.setBackgroundColor(t.divider);
        if(divDir!=null)divDir.setBackgroundColor(t.divider);
        if(divRodape!=null)divRodape.setBackgroundColor(t.divider);

        // botao abrir app
        t.aplicarBotao(btnAbrir,t.btn,t.border);
        btnAbrir.setTextColor(t.ink);

        // botao parear / parar busca
        if(descobrindo){
            t.aplicarBotao(bParear,t.btn,t.ice);
            bParear.setTextColor(t.ink);
        }else{
            t.aplicarBotao(bParear,t.primary,t.primary);
            bParear.setTextColor(t.onPrimary);
        }
        bParear.setText(descobrindo?"Parar busca":"Parear");
        bParear.setContentDescription(descobrindo?"Parar busca de aparelhos":"Buscar aparelhos Bluetooth");
        bParear.setVisibility(ligado?View.VISIBLE:View.GONE);
        lblDica.setTextColor(descobrindo?t.ice:t.inkMuted);
        lblDica.setText(!ligado?"Bluetooth desligado":(descobrindo?"Buscando aparelhos…":"Toque em Parear para buscar aparelhos"));

        // estado vazio do jogador
        String proj=Painel.projecaoAtual(p);
        boolean vazio=!ligado||(!conectado&&titulo.isEmpty()&&playState<0);
        String msg=conectado?"Nenhuma mídia em reprodução":proj!=null?proj+" conectado":!ligado?"Bluetooth desligado":"Nenhum aparelho conectado";
        grupoVazio.setVisibility(vazio?View.VISIBLE:View.GONE);
        icVazio.setImageDrawable(new Emblema("Bluetooth",t.cabLineSoft));
        lblVazio.setText(msg);
        lblVazio.setTextColor(t.inkSoft);
        lblVazioSub.setVisibility(!conectado&&ligado&&proj==null?View.VISIBLE:View.GONE);
        lblVazioSub.setTextColor(t.inkMuted);
        int vis=vazio?View.GONE:View.VISIBLE;
        cover.setVisibility(vis);lblEstadoPlayer.setVisibility(vis);lblTitulo.setVisibility(vis);lblArtista.setVisibility(vis);lblAlbum.setVisibility(vis);
        barra.setVisibility(vis);lblPos.setVisibility(vis);lblDur.setVisibility(vis);
        bPrev.setVisibility(vis);bPlay.setVisibility(vis);bNext.setVisibility(vis);

        if(!vazio){
            cover.setBackground(t.caixa(t.cardAlt,t.border,1));
            if(arte!=null){
                cover.setPadding(0,0,0,0);
                cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cover.setImageBitmap(arte);
            }else{
                int m=p.u(46);
                cover.setPadding(m,m,m,m);
                cover.setImageDrawable(new Emblema("Música",t.night?t.ice:t.primary));
            }
            boolean tocando=playState==1;
            boolean prontoSemFaixa=titulo.isEmpty()&&playState<0;
            String aparelho=nomeConectado();
            lblEstadoPlayer.setText(tocando?"Tocando":prontoSemFaixa?"Conectado":"Pausado");
            lblEstadoPlayer.setTextColor(tocando||prontoSemFaixa?t.ice:t.inkMuted);
            lblTitulo.setText(titulo.isEmpty()?"Pronto para tocar":titulo);
            lblTitulo.setTextColor(t.ink);
            lblArtista.setText(!artista.isEmpty()?artista:(titulo.isEmpty()&&!aparelho.isEmpty()?aparelho:(titulo.isEmpty()?"Toque em reproduzir":"Sem artista")));
            lblArtista.setTextColor(t.inkSoft);
            lblAlbum.setText(album);
            lblAlbum.setVisibility(album.isEmpty()?View.GONE:View.VISIBLE);
            lblAlbum.setTextColor(t.inkMuted);

            t.aplicarBotao(bPlay,t.primary,t.primary);
            bPlay.setImageDrawable(new Emblema(tocando?"Pause":"Play",t.onPrimary));
            bPlay.setContentDescription(tocando?"Pausar":"Reproduzir");
            t.aplicarBotao(bPrev,t.btn,t.border);
            bPrev.setImageDrawable(new Emblema("Anterior",t.ink));
            t.aplicarBotao(bNext,t.btn,t.border);
            bNext.setImageDrawable(new Emblema("Proximo",t.ink));
        }
        renderProgress();
        renderLista(ligado);
    }

    void renderLista(boolean ligado){
        String proj=Painel.projecaoAtual(p);
        boolean statusConectado=conectados.size()>0||proj!=null||(ligado&&a2dpConectado());
        lblStatus.setTextColor(statusConectado?t.ice:t.inkMuted);
        lblStatus.setText(conectados.size()>0?conectados.size()+(conectados.size()==1?" conectado":" conectados")
            :proj!=null?proj+" conectado"
            :!ligado?"Bluetooth desligado"
            :a2dpConectado()?"Conectado":"Desconectado");

        List<BluetoothDevice> bond=new ArrayList<>();
        Set<String> vistos=new HashSet<>();
        if(ligado&&adapter!=null)try{
            Set<BluetoothDevice> s=adapter.getBondedDevices();
            if(s!=null)for(BluetoothDevice d:s){
                bond.add(d);
                String ad=addr(d);
                if(!ad.isEmpty())vistos.add(ad);
            }
        }catch(Throwable e){Log.d(TAG,"bonded: "+e);}
        for(Map.Entry<String,BluetoothDevice> en:dispositivosConectados.entrySet()){
            if(!vistos.contains(en.getKey())){
                bond.add(0,en.getValue());
                vistos.add(en.getKey());
            }
        }

        StringBuilder sig=new StringBuilder();
        sig.append(ligado).append('|').append(t.night).append('|').append(proj).append('|').append(descobrindo).append('|');
        for(BluetoothDevice d:bond)sig.append(addr(d)).append(':').append(conectados.contains(addr(d))).append(';');
        sig.append('|');
        for(BluetoothDevice d:disponiveis.values())sig.append(addr(d)).append(':').append(nome(d)).append(':').append(bondEstado.get(addr(d))).append(';');
        if(sig.toString().equals(sigLista))return;
        sigLista=sig.toString();

        final int scrollY=rolagem!=null?rolagem.getScrollY():0;
        lista.removeAllViews();
        if(!ligado){
            lblListaVazia.setVisibility(View.VISIBLE);
            lblListaVazia.setText("Bluetooth desligado");
            lblListaVazia.setTextColor(t.inkMuted);
            lista.setVisibility(View.GONE);
            return;
        }
        lblListaVazia.setVisibility(View.GONE);
        lista.setVisibility(View.VISIBLE);

        adicionarSecao("Pareados",false);
        if(bond.isEmpty())adicionarVazio("Nenhum aparelho pareado");
        else for(BluetoothDevice d:bond)adicionarLinha(d);

        adicionarSecao(descobrindo?"Disponíveis · buscando…":"Disponíveis",descobrindo);
        if(disponiveis.isEmpty())adicionarVazio(descobrindo?"Procurando aparelhos…":"Nenhum aparelho encontrado");
        else for(BluetoothDevice d:disponiveis.values())adicionarDisponivel(d);

        if(rolagem!=null)rolagem.post(()->rolagem.scrollTo(0,scrollY));
    }

    void fundo(View v,int cor,int borda,boolean toque){
        GradientDrawable g=t.caixa(cor,borda,1);
        g.setCornerRadius(p.u(8));
        v.setBackground(g);
        if(!toque)return;
        StateListDrawable sl=new StateListDrawable();
        GradientDrawable pre=t.caixa(t.ripple,0,0);pre.setCornerRadius(p.u(8));
        GradientDrawable foc=t.caixa(Color.TRANSPARENT,t.ice,2);foc.setCornerRadius(p.u(8));
        sl.addState(new int[]{android.R.attr.state_pressed},pre);
        sl.addState(new int[]{android.R.attr.state_focused},foc);
        sl.addState(new int[0],new ColorDrawable(Color.TRANSPARENT));
        v.setForeground(sl);
    }
    void adicionarSecao(String s,boolean destaque){
        TextView cab=txt(s,18,destaque?t.ice:t.inkMuted,true);
        cab.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        cab.setSingleLine(true);
        cab.setPadding(p.u(8),0,0,0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,p.u(34));
        lp.topMargin=p.u(2);
        lista.addView(cab,lp);
    }
    void adicionarVazio(String s){
        TextView vazio=txt(s,19,t.inkMuted,false);
        vazio.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        vazio.setSingleLine(true);vazio.setEllipsize(TextUtils.TruncateAt.END);
        vazio.setPadding(p.u(14),0,p.u(14),0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,p.u(64));
        lp.bottomMargin=p.u(6);
        lista.addView(vazio,lp);
    }

    void adicionarLinha(BluetoothDevice d){
        boolean on=conectados.contains(addr(d));
        LinearLayout row=new LinearLayout(p);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(p.u(16),0,p.u(12),0);
        fundo(row,on?t.cardAlt:t.card,on?t.ice:t.border,false);

        ImageView ic=new ImageView(p);
        ic.setImageDrawable(new Emblema(on?"BluetoothConectado":"Bluetooth",on?t.ice:t.inkMuted));
        int m=p.u(2);
        ic.setPadding(m,m,m,m);
        row.addView(ic,p.u(40),p.u(40));

        LinearLayout col=new LinearLayout(p);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);

        TextView nome=txt(nome(d),22,on?t.ink:t.inkSoft,true);
        nome.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        nome.setSingleLine(true);nome.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nome,new LinearLayout.LayoutParams(-1,-2));

        TextView st=txt(on?"Conectado":"Pareado · não conectado",18,on?t.ice:t.inkMuted,false);
        st.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        st.setSingleLine(true);
        col.addView(st,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1f);
        clp.leftMargin=p.u(14);
        row.addView(col,clp);

        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,p.u(76));
        lp.bottomMargin=p.u(8);
        lista.addView(row,lp);
    }

    void adicionarDisponivel(BluetoothDevice d){
        String ad=addr(d);
        String estado=bondEstado.get(ad);
        boolean pareando="bonding".equals(estado);
        boolean falhou="failed".equals(estado);

        LinearLayout row=new LinearLayout(p);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription("Parear com "+nome(d));
        row.setPadding(p.u(16),0,p.u(14),0);
        fundo(row,t.cardAlt,t.border,true);
        row.setOnClickListener(v->parearDispositivo(d));

        ImageView ic=new ImageView(p);
        ic.setImageDrawable(new Emblema("Bluetooth",pareando?t.ice:falhou?t.danger:t.inkMuted));
        int m=p.u(2);
        ic.setPadding(m,m,m,m);
        row.addView(ic,p.u(40),p.u(40));

        LinearLayout col=new LinearLayout(p);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);

        TextView nome=txt(nome(d),22,t.ink,true);
        nome.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        nome.setSingleLine(true);nome.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nome,new LinearLayout.LayoutParams(-1,-2));

        TextView end=txt(ad,18,t.inkMuted,false);
        end.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        end.setSingleLine(true);
        col.addView(end,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1f);
        clp.leftMargin=p.u(14);
        row.addView(col,clp);

        TextView st=txt(pareando?"Pareando…":falhou?"Falhou":"Parear",19,falhou?t.danger:t.ice,true);
        st.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        st.setSingleLine(true);
        st.setPadding(p.u(10),0,0,0);
        row.addView(st,new LinearLayout.LayoutParams(-2,-2));

        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,p.u(76));
        lp.bottomMargin=p.u(8);
        lista.addView(row,lp);
    }
    static String addr(BluetoothDevice d){
        try{return d.getAddress()!=null?d.getAddress():"";}catch(Throwable e){return "";}
    }
    static String nome(BluetoothDevice d){
        try{String n=d.getName();return n!=null&&!n.trim().isEmpty()?n.trim():addr(d);}
        catch(Throwable e){return "";}
    }
    static String s(Intent i,String key){
        String v=i.getStringExtra(key);
        return v==null?"":v.trim();
    }

}
