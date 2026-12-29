package br.com.painel.auto;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

final class RadioTela {
    static final String TAG="RadioFiesta";
    static final int FM=1,AM=2;
    static final String PREF="radio.p";
    static final String PREF_LISTA_FM="radio.lista.fm",PREF_LISTA_AM="radio.lista.am";
    final Painel p;
    final Handler ui=new Handler(Looper.getMainLooper());
    Object manager;
    Object listener;
    boolean tentou,registrado,ativo;
    int band=-1,bandMode=-1,freq=0;
    String ps="",rt="";
    boolean stereo,seeking;
    int workMode=0;
    int[] fmLista,amLista;
    AudioManager audio;
    AudioFocusRequest focus;
    AudioManager.OnAudioFocusChangeListener focoAntigo;
    Object focoIm;
    final AudioManager.OnAudioFocusChangeListener ouvinte=f->{
        if(f==AudioManager.AUDIOFOCUS_GAIN)ui.post(this::entrarRadio);
    };

    Tema t;

    // views
    final TextView[] abas=new TextView[3];
    TextView rdsChip,freqView,psView,rtView,bScan,bSom,bLista;

    final FrameLayout[] slotCards=new FrameLayout[6];
    final TextView[] slotTagTxt=new TextView[6];
    final TextView[] slotFreqTxt=new TextView[6];
    final TextView[] slotNameTxt=new TextView[6];
    final int[] slotBand=new int[6],slotFreq=new int[6];
    final String[] slotPs=new String[6];
    Dial dial;

    ValueAnimator animDial;
    ValueAnimator animLoop;
    float freqAnimada=0f;

    RadioTela(Painel host){
        p=host;
        for(int i=0;i<6;i++){slotBand[i]=-1;slotPs[i]="";}
        for(int i=0;i<6;i++)carregar(i);
        fmLista=carregarLista(FM);
        amLista=carregarLista(AM);
        // Sessão restaurável: última banda/freq como semente até o
        // RadioManager responder com o estado real do hardware.
        try{
            android.content.SharedPreferences s=p.prefs();
            band=s.getInt("sessao.radio.band",-1);
            bandMode=s.getInt("sessao.radio.bandMode",-1);
            freq=s.getInt("sessao.radio.freq",0);
            ps=s.getString("sessao.radio.ps","");if(ps==null)ps="";
        }catch(Throwable ignored){}
    }

    // ---- reflexao ----
    static final Map<String,Method> METODOS=new HashMap<>();
    static Object call(Object target,String name,Object... args){
        if(target==null)return null;
        String chave=target.getClass().getName()+"#"+name+"/"+args.length;
        Method cacheado;
        synchronized(METODOS){cacheado=METODOS.get(chave);}
        if(cacheado!=null){
            try{return cacheado.invoke(target,args);}
            catch(IllegalArgumentException e){/* cai pra varredura e recacheia */}
            catch(Throwable err){Log.d(TAG,"call "+name+": "+err);return null;}
        }
        try{
            for(Method m:target.getClass().getMethods()){
                if(!m.getName().equals(name)||m.getParameterCount()!=args.length)continue;
                try{
                    Object r=m.invoke(target,args);
                    synchronized(METODOS){METODOS.put(chave,m);}
                    return r;
                }catch(IllegalArgumentException e){continue;}
            }
        }catch(Throwable err){Log.d(TAG,"call "+name+": "+err);}
        return null;
    }
    static int num(Object target,String name){
        Object v=call(target,name);
        return v instanceof Number?((Number)v).intValue():0;
    }
    static boolean flag(Object target,String name){
        Object v=call(target,name);
        return v instanceof Boolean&&(Boolean)v;
    }
    void conectar(){
        if(tentou)return;
        tentou=true;
        try{
            Class<?> rm=Class.forName("com.imotor.framework.radio.RadioManager");
            manager=rm.getMethod("getInstance",Context.class).invoke(null,p.getApplicationContext());
            Class<?> iface=Class.forName("com.imotor.framework.radio.RadioStatusListener");
            listener=Proxy.newProxyInstance(RadioTela.class.getClassLoader(),new Class<?>[]{iface},new InvocationHandler(){
                public Object invoke(Object proxy,Method method,Object[] args){
                    final String n=method.getName();
                    if(n.equals("equals"))return proxy==(args!=null&&args.length>0?args[0]:null);
                    if(n.equals("hashCode"))return System.identityHashCode(proxy);
                    if(n.equals("toString"))return "RadioStatusListener@"+Integer.toHexString(System.identityHashCode(proxy));
                    final Object a=args!=null&&args.length>0?args[0]:null;
                    if(n.equals("onStationChanged")&&a!=null)ui.post(()->estacao(a));
                    else if(n.equals("onRadioStatusChanged")&&a!=null)ui.post(()->status(a));
                    else if(n.equals("onSeekStatusChanged")&&a!=null)ui.post(()->seek(a));
                    else if(n.equals("onFMAvailableStationList")&&a instanceof int[])ui.post(()->lista(FM, (int[])a));
                    else if(n.equals("onAMAvailableStationList")&&a instanceof int[])ui.post(()->lista(AM, (int[])a));
                    return null;
                }
            });
            Log.d(TAG,"RadioManager ok");
        }catch(Throwable err){
            manager=null;
            Log.d(TAG,"RadioManager indisponível: "+err);
        }
    }
    void estacao(Object s){
        int novoBand=num(s,"getBand"),novoMode=num(s,"getBandMode"),novoFreq=num(s,"getFreq");
        if(novoFreq!=freq||novoBand!=band){ps="";rt="";}
        band=novoBand;bandMode=novoMode;freq=novoFreq;
        String nome=(String)call(s,"getPs");
        if(nome!=null&&!nome.trim().isEmpty())ps=nome.trim();
        Log.d(TAG,"estação band="+band+" mode="+bandMode+" freq="+freq+" ps="+ps);
        SessaoRestauravel.salvarRadio(p,this);
        render();
    }
    void status(Object s){
        stereo=flag(s,"getStereo");
        String nome=(String)call(s,"getPsName");
        if(nome!=null&&!nome.trim().isEmpty())ps=nome.trim();
        String texto=(String)call(s,"getRt");
        if(texto!=null&&!texto.trim().isEmpty())rt=texto.trim();
        SessaoRestauravel.salvarRadio(p,this);
        render();
    }
    void seek(Object s){
        boolean antes=seeking||workMode!=0;
        seeking=flag(s,"getSeeking");
        workMode=num(s,"getWorkMode");
        boolean agora=seeking||workMode!=0;
        if(!agora)ui.removeCallbacks(limite);
        if(antes!=agora)Log.d(TAG,"seek seeking="+seeking+" workMode="+workMode);
        sincronizarLoop();
        render();
    }
    static boolean ehPadraoFabrica(int modo,int[] validas){
        int[] padrao=modo==FM?new int[]{8750,9000,9800,10600,10800}:new int[]{522,603,999,1404,1620};
        return java.util.Arrays.equals(validas,padrao);
    }
    void lista(int modo,int[] freqs){
        int[] validas=limparLista(modo,freqs);
        Log.d(TAG,"lista "+modo+" "+java.util.Arrays.toString(freqs));
        if(validas.length>0&&!(workMode==0&&!seeking&&ehPadraoFabrica(modo,validas))){
            if(modo==FM)fmLista=validas;else amLista=validas;
            salvarLista(modo,validas);
        }
        if(ativo&&modo==bandMode&&workMode!=0)revisar();
        Log.d(TAG,"varredura "+validas.length+" estações");
        render();
    }

    // ---- ciclo de vida ----
    void iniciar(){
        conectar();
        ativo=true;
        if(manager!=null&&!registrado){
            Object modo=call(manager,"setRadioMode",1);
            Log.d(TAG,"setRadioMode(1)="+modo);
            call(manager,"registerListener",listener);
            registrado=true;
            Object s=call(manager,"getCurrentStation");
            if(s!=null)estacao(s);
            else{
                int b=num(manager,"getBand"),m=num(manager,"getBandMode");
                if(b>=0){band=b;bandMode=m;freq=num(manager,"getPlayingFreq");}
            }
            Object rs=call(manager,"getRadioStatus");
            if(rs!=null)status(rs);
            Object ss=call(manager,"getSeekStatus");
            if(ss!=null)seek(ss);
        }
        canal();
        focar();
        if(workMode!=0||seeking)cancelarBusca();
        Log.d(TAG,"rádio ativo (manager="+(manager!=null)+")");
        render();
        sincronizarLoop();
        ui.postDelayed(this::entrarRadio,600);
    }
    void parar(){
        pararAnimacoes();
        if(!ativo&&!registrado)return;
        ativo=false;
        ui.removeCallbacksAndMessages(null);
        if(seeking||workMode!=0)cancelarBusca();
        sairRadio();

        soltarFoco();
        if(registrado&&manager!=null){
            call(manager,"unregisterListener",listener);
            call(manager,"setRadioMode",0);
            registrado=false;
        }
        Log.d(TAG,"rádio parado");
    }
    static Object canalEnum(String nome){
        try{
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            for(Object o:ch.getEnumConstants())if(((Enum<?>)o).name().equals(nome))return o;
        }catch(Throwable err){Log.d(TAG,"enum Channel: "+err);}
        return null;
    }
    void entrarRadio(){
        if(!ativo)return;
        try{
            Class<?> am=Class.forName("com.imotor.framework.media.IMAudioManager");
            Object mgr=am.getMethod("getInstance",Context.class).invoke(null,p);
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            Object radio=canalEnum("RADIO");
            if(radio!=null){
                am.getMethod("switchAudioChannel",ch,boolean.class).invoke(mgr,radio,true);
                Log.d(TAG,"switchAudioChannel(RADIO,true)");
            }
        }catch(Throwable err){Log.d(TAG,"switchAudioChannel: "+err);}
        // O tuner é um chip I2C cujo áudio entra no SoC Android: o caminho de
        // saída é o ARM (mesmo de Música/Bluetooth), não a entrada "RADIO" do
        // seletor TM2313 — com RADIO a sintonia funcionava mas ficava muda, e
        // só na saída (seletor voltando pra ARM antes do setRadioMode(0)) o
        // som aparecia por um instante.
        seletorTm2313("ARM");
        if(manager!=null){
            Object antes=call(manager,"getState",4);
            Object resultado=call(manager,"setState",4,0);
            Log.d(TAG,"pausa antes="+antes+" retorno="+resultado+" atual="+call(manager,"getState",4));
        }
        try{
            Class<?> mcu=Class.forName("android.mcu.McuManager");
            Object mm=mcu.getMethod("getInstance").invoke(null);
            Object dev=mcu.getMethod("getDeviceInstance").invoke(mm);
            Class.forName("android.mcu.Device").getMethod("setMediaWorkMode",int.class).invoke(dev,4);
            Log.d(TAG,"setMediaWorkMode(4)");
        }catch(Throwable err){Log.d(TAG,"setMediaWorkMode: "+err);}
        try{
            Class<?> vm=Class.forName("com.imotor.framework.vehicle.VehicleManager");
            Object v=vm.getMethod("getInstance",Context.class).invoke(null,p);
            vm.getMethod("setSource",int.class).invoke(v,4);
            Log.d(TAG,"setSource(4)");
        }catch(Throwable err){Log.d(TAG,"setSource: "+err);}
    }
    void seletorTm2313(String modo){
        try{Log.d(TAG,"checkSelfPermission MODIFY_AUDIO_SETTINGS="+p.checkSelfPermission("android.permission.MODIFY_AUDIO_SETTINGS"));}catch(Throwable ignored){}
        try{
            Object r=Class.forName("android.media.AudioSystem").getMethod("setParameters",String.class)
                .invoke(null,"TM2313_INPUT_SELECTOR="+modo);
            Log.d(TAG,"setParameters(TM2313_INPUT_SELECTOR="+modo+")="+r);
        }catch(Throwable err){
            Log.d(TAG,"setParameters TM2313: "+err);
            try{
                Class<?> as=Class.forName("com.imotor.common.audio.tm2313.AudioSettings");
                Class<?> en=Class.forName("com.imotor.common.audio.tm2313.AudioSettings$SourceSelectorMode");
                Object v=null;
                for(Object o:en.getEnumConstants())if(((Enum<?>)o).name().equals(modo))v=o;
                if(v!=null){
                    as.getMethod("setSourceSelector",en).invoke(null,v);
                    Log.d(TAG,"AudioSettings.setSourceSelector("+modo+")");
                }
            }catch(Throwable err2){Log.d(TAG,"AudioSettings tm2313: "+err2);}
        }
    }
    void sairRadio(){
        try{
            Class<?> am=Class.forName("com.imotor.framework.media.IMAudioManager");
            Object mgr=am.getMethod("getInstance",Context.class).invoke(null,p);
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            Object arm=canalEnum("ARM");
            if(arm!=null){
                am.getMethod("switchAudioChannel",ch,boolean.class).invoke(mgr,arm,false);
                Log.d(TAG,"switchAudioChannel(ARM,false)");
            }
        }catch(Throwable err){Log.d(TAG,"switchAudioChannel: "+err);}
        seletorTm2313("ARM");
        try{
            Class<?> mcu=Class.forName("android.mcu.McuManager");
            Object mm=mcu.getMethod("getInstance").invoke(null);
            Object dev=mcu.getMethod("getDeviceInstance").invoke(mm);
            Class.forName("android.mcu.Device").getMethod("setMediaWorkMode",int.class).invoke(dev,0);
            Log.d(TAG,"setMediaWorkMode(0)");
        }catch(Throwable err){Log.d(TAG,"setMediaWorkMode: "+err);}
        try{
            Class<?> vm=Class.forName("com.imotor.framework.vehicle.VehicleManager");
            Object v=vm.getMethod("getInstance",Context.class).invoke(null,p);
            vm.getMethod("setSource",int.class).invoke(v,0);
            Log.d(TAG,"setSource(0)");
        }catch(Throwable err){Log.d(TAG,"setSource: "+err);}
    }
    void focar(){
        if(focoIm!=null)return;
        try{
            Object m=Class.forName("com.imotor.framework.media.IMAudioManager")
                .getMethod("getInstance",Context.class).invoke(null,p);
            Object result=call(m,"requestAudioFocus",ouvinte,canalEnum("RADIO"),AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);
            Log.d(TAG,"foco RADIO="+result+" mute="+call(m,"isMuted")+" volume="+call(m,"getMasterVolume"));
            if(Integer.valueOf(AudioManager.AUDIOFOCUS_REQUEST_GRANTED).equals(result)){focoIm=m;return;}
        }catch(Exception e){Log.d(TAG,"foco iMotor",e);}
        try{
            audio=p.getSystemService(AudioManager.class);
            if(audio==null)return;
            if(Build.VERSION.SDK_INT>=26){
                if(focus==null)focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).build();
                audio.requestAudioFocus(focus);
            }else{
                if(focoAntigo==null)focoAntigo=f->{};
                audio.requestAudioFocus(focoAntigo,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);
            }
        }catch(RuntimeException e){Log.d(TAG,"foco: "+e);}
    }
    void soltarFoco(){
        if(focoIm!=null){call(focoIm,"abandonAudioFocus",ouvinte);focoIm=null;return;}
        try{
            if(audio==null)return;
            if(Build.VERSION.SDK_INT>=26&&focus!=null)audio.abandonAudioFocusRequest(focus);
            else if(focoAntigo!=null)audio.abandonAudioFocus(focoAntigo);
        }catch(RuntimeException e){Log.d(TAG,"soltar foco: "+e);}
    }
    void canal(){
        try{
            Class<?> c=Class.forName("com.imotor.framework.media.IMAudioManager");
            Object m=c.getMethod("getInstance",Context.class).invoke(null,p);
            Class<?> ch=Class.forName("com.imotor.framework.media.IMAudioManager$Channel");
            Object radio=null;
            for(Object o:ch.getEnumConstants())if(((Enum<?>)o).name().equals("RADIO"))radio=o;
            if(radio!=null)c.getMethod("updateAudioChannel",String.class,ch).invoke(m,p.getPackageName(),radio);
            Log.d(TAG,"canal RADIO ok");
        }catch(Throwable err){Log.d(TAG,"canal: "+err);}
    }

    // ---- acoes ----
    final Runnable revisarEstado=()->{
        if(!ativo)return;
        Object ss=call(manager,"getSeekStatus");
        if(ss!=null)seek(ss);
        Object atual=call(manager,"getCurrentStation");
        if(atual!=null)estacao(atual);
    };
    void revisar(){
        ui.removeCallbacks(revisarEstado);
        ui.postDelayed(revisarEstado,500);
    }
    final Runnable limite=()->{
        if(ativo&&(seeking||workMode!=0))cancelarBusca();
    };
    void cancelarBusca(){
        ui.removeCallbacks(limite);
        call(manager,"stopWork");
        workMode=0;seeking=false;
        sincronizarLoop();
        if(ativo){render();revisar();}
    }
    void buscar(boolean proxima){
        if(manager==null)return;
        if(workMode!=0||seeking)cancelarBusca();
        seeking=true;
        ui.removeCallbacks(limite);
        ui.postDelayed(limite,12000);
        call(manager,proxima?"seekToNext":"seekToPrev");
        sincronizarLoop();
        render();
    }
    void fina(boolean proxima){
        if(manager==null)return;
        if(workMode!=0||seeking)cancelarBusca();
        call(manager,proxima?"fineTuneNext":"fineTunePrev");
        revisar();
    }
    void varrer(){
        if(manager==null)return;
        if(workMode!=0||seeking){cancelarBusca();return;}
        ui.removeCallbacks(limite);
        ui.postDelayed(limite,35000);
        call(manager,"scanAS");
    }
    static boolean freqValida(int modo,int valor){
        return modo==FM?valor>=6400&&valor<=10800:valor>=500&&valor<=1800;
    }
    static int[] limparLista(int modo,int[] freqs){
        if(freqs==null||freqs.length==0)return new int[0];
        int[] tmp=new int[freqs.length];
        int n=0;
        for(int v:freqs){
            if(!freqValida(modo,v))continue;
            boolean dup=false;
            for(int j=0;j<n;j++)if(tmp[j]==v){dup=true;break;}
            if(!dup)tmp[n++]=v;
        }
        return java.util.Arrays.copyOf(tmp,n);
    }
    void salvarLista(int modo,int[] freqs){
        if(freqs==null||freqs.length==0)return;
        StringBuilder sb=new StringBuilder();
        for(int i=0;i<freqs.length;i++){
            if(i>0)sb.append(',');
            sb.append(freqs[i]);
        }
        try{
            p.prefs().edit().putString(modo==FM?PREF_LISTA_FM:PREF_LISTA_AM,sb.toString()).apply();
        }catch(Throwable ignored){}
    }
    int[] carregarLista(int modo){
        try{
            String csv=p.prefs().getString(modo==FM?PREF_LISTA_FM:PREF_LISTA_AM,null);
            if(csv==null||csv.isEmpty())return null;
            String[] partes=csv.split(",");
            int[] bruto=new int[partes.length];
            int n=0;
            for(String s:partes){
                String tr=s.trim();
                if(tr.isEmpty())continue;
                try{bruto[n++]=Integer.parseInt(tr);}catch(NumberFormatException ignored){}
            }
            int[] limpo=limparLista(modo,java.util.Arrays.copyOf(bruto,n));
            if(limpo.length==0||ehPadraoFabrica(modo,limpo))return null;
            return limpo;
        }catch(Throwable ignored){return null;}
    }
    void carregarFreqListSeVazia(){
        if(manager==null)return;
        int modoAtual=bandMode==AM?AM:FM;
        int[] atual=modoAtual==FM?fmLista:amLista;
        if(atual!=null&&atual.length>0)return;
        Object fl=call(manager,"getFreqList");
        if(fl instanceof int[]){
            int[] validas=limparLista(modoAtual,(int[])fl);
            if(validas.length>0){
                if(modoAtual==FM)fmLista=validas;else amLista=validas;
                salvarLista(modoAtual,validas);
                Log.d(TAG,"getFreqList("+modoAtual+") "+validas.length+" estações");
            }
        }
    }
    int sugestao(int i){
        int modoAtual=bandMode==AM?AM:FM;
        int[] lista=modoAtual==FM?fmLista:amLista;
        if(lista==null||i>=lista.length)return 0;
        int valor=lista[i];
        return freqValida(modoAtual,valor)?valor:0;
    }
    void aba(int i){
        Log.d(TAG,"aba "+i+" band="+band);
        if(manager==null)return;
        if(workMode!=0)call(manager,"stopWork");
        int alvo=i==0?0:i==1?1:3;
        call(manager,"switchWaveband",alvo);
    }
    void tocarPreset(int i){
        Log.d(TAG,"preset "+i+" band="+slotBand[i]+" freq="+slotFreq[i]);
        if(manager==null)return;
        if(workMode!=0||seeking)cancelarBusca();
        if(slotBand[i]>=0)call(manager,"play",slotBand[i],slotFreq[i]);
        else if(sugestao(i)>0)call(manager,"play",band,sugestao(i));
        else salvarPreset(i);
        revisar();
    }
    int[] estacoesDaBanda(){
        int modoAtual=bandMode==AM?AM:FM;
        int[] lista=modoAtual==FM?fmLista:amLista;
        if(lista==null||lista.length==0)return new int[0];
        int[] r=limparLista(modoAtual,lista);
        java.util.Arrays.sort(r);
        return r;
    }
    void tocarFreq(int f){
        if(manager==null)return;
        if(workMode!=0||seeking)cancelarBusca();
        int b=band>=0?band:(bandMode==AM?3:0);
        call(manager,"play",b,f);
        revisar();
    }
    void abrirLista(){
        final int[] est=estacoesDaBanda();
        final android.app.AlertDialog[] ref=new android.app.AlertDialog[1];
        LinearLayout box=new LinearLayout(p);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p.u(24),p.u(18),p.u(24),p.u(14));
        TextView titulo=txt(bandMode==FM?"Estações FM":"Estações AM",26,t.ink,true);
        box.addView(titulo,new LinearLayout.LayoutParams(-1,p.u(48)));
        TextView info=txt(est.length==0?"Nenhuma estação na lista ainda. Toque em Varrer banda e aguarde a busca terminar (pode levar alguns segundos).":
            est.length+(est.length==1?" estação na banda":" estações na banda")+" · toque para ouvir",19,t.inkSoft,false);
        box.addView(info,new LinearLayout.LayoutParams(-1,p.u(56)));
        ListView list=new ListView(p);
        list.setBackground(t.caixa(t.card,0,0));list.setClipToOutline(true);
        list.setDivider(new android.graphics.drawable.ColorDrawable(t.divider));list.setDividerHeight(1);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return est.length;}
            public Object getItem(int i){return est[i];}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                TextView v=recycled==null?p.label("",24,est[i]==freq?t.ice:t.ink):(TextView)recycled;
                v.setText(freqCompleta(bandMode,est[i])+(est[i]==freq?"  ● atual":""));
                v.setTextColor(est[i]==freq?t.ice:t.ink);
                v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                v.setPadding(p.u(24),0,p.u(24),0);
                v.setHeight(p.u(64));
                return v;
            }
        });
        box.addView(list,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout botoes=new LinearLayout(p);
        botoes.setOrientation(LinearLayout.HORIZONTAL);
        TextView bVarrer=txt("Varrer banda",21,t.onPrimary,true);
        bVarrer.setGravity(Gravity.CENTER);bVarrer.setClickable(true);bVarrer.setFocusable(true);
        t.aplicarBotao(bVarrer,t.primary,t.primary);
        botoes.addView(bVarrer,new LinearLayout.LayoutParams(0,p.u(64),1f));
        TextView bFechar=txt("Fechar",21,t.ink,true);
        bFechar.setGravity(Gravity.CENTER);bFechar.setClickable(true);bFechar.setFocusable(true);
        t.aplicarBotao(bFechar,t.btn,t.border);
        LinearLayout.LayoutParams lpF=new LinearLayout.LayoutParams(0,p.u(64),1f);lpF.leftMargin=p.u(12);
        botoes.addView(bFechar,lpF);
        box.addView(botoes,new LinearLayout.LayoutParams(-1,p.u(64)));
        ref[0]=new android.app.AlertDialog.Builder(p).setView(box).create();
        bVarrer.setOnClickListener(v->{ref[0].dismiss();varrer();});
        bFechar.setOnClickListener(v->ref[0].dismiss());
        list.setOnItemClickListener((parent,v,pos,id)->{ref[0].dismiss();tocarFreq(est[pos]);});
        ref[0].show();
        if(ref[0].getWindow()!=null)ref[0].getWindow().setLayout(p.u(760),p.u(600));
    }
    void salvarPreset(int i){
        if(freq<=0||band<0)return;
        slotBand[i]=band;slotFreq[i]=freq;slotPs[i]=ps==null?"":ps;
        p.prefs().edit().putString(PREF+i,band+":"+freq+":"+slotPs[i]).apply();
        Toast.makeText(p,"P"+(i+1)+" salvo · "+freqCompleta(bandMode,freq),Toast.LENGTH_SHORT).show();
        render();
    }
    void carregar(int i){
        try{
            String v=p.prefs().getString(PREF+i,null);
            if(v==null)return;
            String[] par=v.split(":",3);
            slotBand[i]=Integer.parseInt(par[0]);slotFreq[i]=Integer.parseInt(par[1]);
            if(par.length>2&&par[2]!=null)slotPs[i]=par[2];
        }catch(RuntimeException e){slotBand[i]=-1;slotPs[i]="";}
    }

    // ---- formatacao ----
    static String freqTexto(int modo,int f){
        if(modo==FM){
            return String.format(Locale.ROOT,f%10==0?"%.1f":"%.2f",f/100f);
        }
        return String.valueOf(f);
    }
    static String freqUnidade(int modo,int f){
        return modo==FM?"MHz":"kHz";
    }
    static String freqCompleta(int modo,int f){
        return freqTexto(modo,f)+" "+freqUnidade(modo,f);
    }

    // ---- animacoes ----
    void iniciarLoop(){
        if(!p.prefs().getBoolean("motion",true))return;
        if(animLoop!=null&&animLoop.isRunning())return;
        animLoop=ValueAnimator.ofFloat(0f,1f);
        animLoop.setDuration(1200L);
        animLoop.setRepeatCount(ValueAnimator.INFINITE);
        animLoop.setInterpolator(new LinearInterpolator());
        animLoop.addUpdateListener(a->{
            if(!"Rádio".equals(p.page)||dial==null){pararAnimacoes();return;}
            float v=(Float)a.getAnimatedValue();
            if(seeking||workMode!=0){
                dial.faseBusca=v;
                dial.buscando=true;
                dial.invalidate();
            }else{
                if(dial.buscando){dial.buscando=false;dial.invalidate();}
                pararLoop();
            }
        });
        animLoop.start();
    }
    void pararLoop(){
        if(animLoop!=null){animLoop.cancel();animLoop=null;}
    }
    void pararAnimacoes(){
        pararLoop();
        if(animDial!=null){animDial.cancel();animDial=null;}
    }
    void sincronizarLoop(){
        if(seeking||workMode!=0)iniciarLoop();
        else pararLoop();
    }
    void animarFreq(float alvo){
        if(dial!=null&&dial.arrastando){
            if(animDial!=null){animDial.cancel();animDial=null;}
            return;
        }
        if(!p.prefs().getBoolean("motion",true)||Math.abs(alvo-freqAnimada)<0.5f||freqAnimada<=0f){
            freqAnimada=alvo;
            if(dial!=null){dial.freq=freqAnimada;dial.invalidate();}
            return;
        }
        if(animDial!=null)animDial.cancel();
        animDial=ValueAnimator.ofFloat(freqAnimada,alvo);
        animDial.setDuration(280L);
        animDial.setInterpolator(new DecelerateInterpolator());
        animDial.addUpdateListener(a->{
            if(dial!=null&&dial.arrastando){a.cancel();return;}
            freqAnimada=(Float)a.getAnimatedValue();
            if(dial!=null){dial.freq=freqAnimada;dial.invalidate();}
        });
        animDial.start();
    }
    void atualizarTextoFreq(int f){
        if(freqView==null)return;
        int modoTexto=bandMode==AM?AM:FM;
        String num=f>0?freqTexto(modoTexto,f):"—";
        String un=f>0?" "+freqUnidade(modoTexto,f):"";
        SpannableStringBuilder sb=new SpannableStringBuilder(num+un);
        sb.setSpan(new AbsoluteSizeSpan(p.u(80),false),0,num.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(t.ink),0,num.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(un.length()>0){
            sb.setSpan(new AbsoluteSizeSpan(p.u(30),false),num.length(),num.length()+un.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(t.ice),num.length(),num.length()+un.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        freqView.setText(sb);
    }

    // ---- helpers ----
    TextView txt(String s,int size,int color,boolean bold){
        TextView v=p.label(s,size,color);
        v.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.create("sans-serif",0));
        return v;
    }
    void iconeEsq(TextView v,String key,int size,int color,int gap){
        android.graphics.drawable.Drawable ic=new Emblema(key,color);
        ic.setBounds(0,0,p.u(size),p.u(size));
        v.setCompoundDrawables(ic,null,null,null);
        v.setCompoundDrawablePadding(p.u(gap));
        v.setGravity(Gravity.CENTER);
    }

    // ---- tela ----
    void mostrar(){
        p.palette();p.begin("Rádio");
        t=p.tema;
        p.root.setBackgroundColor(t.bg);
        p.barra();

        p.place(new View(p),16,82,1248,364,t.card);
        String[] nomes={"FM 1","FM 2","AM"};
        for(int i=0;i<3;i++){
            final int idx=i;
            TextView tab=txt(nomes[i],21,t.inkSoft,true);
            tab.setSingleLine(true);
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setOnClickListener(v->{aba(idx);});
            p.place(tab,40+i*120,94,112,48,0);
            abas[i]=tab;
        }

        // --- Topo centro/direito: selo RDS + Lista + Próxima + Som ---
        rdsChip=txt("",20,t.ice,true);
        rdsChip.setGravity(Gravity.CENTER);
        rdsChip.setSingleLine(true);
        p.place(rdsChip,410,94,320,48,0);

        bLista=txt("Lista",20,t.ink,true);
        bLista.setGravity(Gravity.CENTER);
        bLista.setSingleLine(true);
        bLista.setClickable(true);
        bLista.setFocusable(true);
        bLista.setOnClickListener(v->abrirLista());
        p.place(bLista,780,94,146,48,0);

        bScan=txt("Próxima",20,t.onPrimary,true);
        bScan.setSingleLine(true);
        bScan.setClickable(true);
        bScan.setFocusable(true);
        bScan.setPadding(p.u(14),0,p.u(12),0);
        bScan.setOnClickListener(v->{if(seeking||workMode!=0)cancelarBusca();else buscar(true);});
        bScan.setOnLongClickListener(v->{varrer();return true;});
        bScan.setContentDescription("Próxima estação. Segure para varrer a banda.");
        p.place(bScan,936,94,160,48,0);

        bSom=txt("Som",20,t.ink,true);
        bSom.setSingleLine(true);
        bSom.setClickable(true);
        bSom.setFocusable(true);
        bSom.setPadding(p.u(16),0,p.u(14),0);
        bSom.setOnClickListener(v->{p.open(new Intent(Settings.ACTION_SOUND_SETTINGS));});
        p.place(bSom,1106,94,134,48,0);

        // --- Divisor sutil ---
        View div1=new View(p);
        div1.setBackgroundColor(t.divider);
        p.place(div1,40,152,1200,1,0);

        freqView=txt("—",80,t.ink,true);
        freqView.setIncludeFontPadding(false);
        freqView.setSingleLine(true);
        p.place(freqView,260,168,760,88,0);
        psView=txt("",25,t.ink,true);
        psView.setIncludeFontPadding(false);
        psView.setSingleLine();psView.setEllipsize(TextUtils.TruncateAt.END);
        p.place(psView,260,260,760,34,0);
        rtView=txt("",18,t.inkSoft,false);
        rtView.setIncludeFontPadding(false);
        rtView.setSingleLine();rtView.setEllipsize(TextUtils.TruncateAt.END);
        p.place(rtView,260,298,760,28,0);

        p.comando("Estação anterior","Anterior",t.ink,40,212,92,()->buscar(false));
        p.comando("Diminuir frequência","ChevronEsq",t.ink,144,212,92,()->fina(false));
        p.comando("Aumentar frequência","ChevronDir",t.ink,1044,212,92,()->fina(true));
        p.comando("Próxima estação","Proximo",t.ink,1148,212,92,()->buscar(true));
        dial=new Dial(p);
        dial.ouvinte=new Dial.Ouvinte(){
            public void aoArrastar(int alvo){
                if(animDial!=null){animDial.cancel();animDial=null;}
                freqAnimada=alvo;
                atualizarTextoFreq(alvo);
            }
            public void aoSoltar(int alvo){
                freqAnimada=alvo;
                atualizarTextoFreq(alvo);
                tocarFreq(alvo);
            }
            public void aoCancelar(){
                freqAnimada=freq;
                atualizarTextoFreq(freq);
                if(dial!=null){dial.freq=freq;dial.invalidate();}
            }
        };
        p.place(dial,40,346,1200,88,0);

        TextView titulo=txt("Estações salvas",21,t.ink,true);
        titulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(titulo,18,456,400,36,0);
        TextView dica=txt("Mantenha pressionado para salvar",18,t.inkMuted,false);
        dica.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(dica,760,456,502,36,0);

        for(int i=0;i<6;i++){
            final int slot=i;
            FrameLayout card=new FrameLayout(p);
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(v->{tocarPreset(slot);});
            card.setOnLongClickListener(v->{salvarPreset(slot);return true;});

            TextView tag=txt("P"+(i+1),13,t.inkMuted,true);
            tag.setGravity(Gravity.START|Gravity.TOP);
            tag.setPadding(p.u(10),p.u(8),0,0);
            card.addView(tag,new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.TOP));

            LinearLayout miolo=new LinearLayout(p);
            miolo.setOrientation(LinearLayout.VERTICAL);
            miolo.setGravity(Gravity.CENTER);
            miolo.setPadding(p.u(10),p.u(16),p.u(10),p.u(6));

            TextView fq=txt("—",28,t.ink,true);
            fq.setIncludeFontPadding(false);
            fq.setGravity(Gravity.CENTER);
            fq.setSingleLine();
            miolo.addView(fq,-2,-2);

            TextView nm=txt("Vazio",17,t.inkMuted,false);
            nm.setIncludeFontPadding(false);
            nm.setGravity(Gravity.CENTER);
            nm.setSingleLine();nm.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl=new LinearLayout.LayoutParams(-1,-2);
            nl.topMargin=p.u(4);
            miolo.addView(nm,nl);

            card.addView(miolo,new FrameLayout.LayoutParams(-1,-1));

            p.place(card,16+i*210,498,198,108,0);
            slotCards[i]=card;
            slotTagTxt[i]=tag;
            slotFreqTxt[i]=fq;
            slotNameTxt[i]=nm;
        }

        p.dock();
        render();
        sincronizarLoop();
    }

    void render(){
        if(freqView==null||!"Rádio".equals(p.page))return;
        t=p.tema;

        // abas (controle segmentado)
        int ativa=band<=0?0:(band<=2?1:2);
        for(int i=0;i<3;i++){
            boolean sel=i==ativa;
            if(sel){
                t.aplicarBotao(abas[i],t.primary,t.primary);
                abas[i].setTextColor(t.onPrimary);
            }else{
                t.aplicarBotao(abas[i],t.btn,t.border);
                abas[i].setTextColor(t.inkSoft);
            }
        }

        // selo RDS
        boolean fm=bandMode==FM;
        boolean buscando=seeking||workMode!=0;
        if(buscando){
            rdsChip.setText(workMode==3?"Varrendo…":"Buscando…");
            rdsChip.setTextColor(t.warm);
        }else{
            rdsChip.setText(fm?(stereo?"RDS · Estéreo":"RDS · Mono"):"AM · Mono");
            rdsChip.setTextColor(stereo&&fm?t.ice:t.inkSoft);
        }
        if(!buscando&&freq<=0)rdsChip.setText("");

        // botoes Buscar e Som
        t.aplicarBotao(bScan,buscando?t.danger:t.primary,buscando?t.danger:t.primary);
        bScan.setText(buscando?"Parar":"Próxima");
        bScan.setTextColor(t.onPrimary);
        iconeEsq(bScan,buscando?"Power":"Busca",24,t.onPrimary,8);

        t.aplicarBotao(bSom,t.btn,t.border);
        bSom.setTextColor(t.ink);
        iconeEsq(bSom,"Ajustes",24,t.ice,8);

        t.aplicarBotao(bLista,t.btn,t.border);
        bLista.setTextColor(t.ink);
        int[] estBanda=estacoesDaBanda();
        int nEst=estBanda.length;
        bLista.setText(nEst>0?"Lista · "+nEst:"Lista");

        // frequencia
        int freqMostrada=(dial!=null&&dial.arrastando)?Math.round(dial.freq):freq;
        atualizarTextoFreq(freqMostrada);

        String nomeEstacao=(ps!=null&&!ps.isEmpty())?ps:(freq>0?(fm?"Rádio FM":"Rádio AM"):"Sem sintonia");
        psView.setText(nomeEstacao);
        psView.setTextColor(ps!=null&&!ps.isEmpty()?t.ink:t.inkSoft);

        String linha;
        if(buscando)linha=workMode==3?"Varrendo estações disponíveis na banda…":"Procurando a próxima estação com sinal…";
        else if(rt!=null&&!rt.isEmpty())linha=rt;
        else linha=freq>0?"":"Toque em Próxima ou segure para varrer";
        rtView.setText(linha);
        rtView.setTextColor(buscando?t.warm:t.inkSoft);

        // regua / dial
        dial.t=t;
        dial.modo=bandMode;
        dial.freqAtual=freq;
        dial.buscando=buscando&&p.prefs().getBoolean("motion",true);
        dial.estacoes=estBanda;
        int modoDial=bandMode==AM?AM:FM;
        for(int i=0;i<6;i++){
            int modoSlot=slotBand[i]>=0?(slotBand[i]<=2?FM:AM):-1;
            dial.presets[i]=(modoSlot==modoDial&&slotFreq[i]>0)?slotFreq[i]:0;
        }
        if(dial.arrastando)dial.invalidate();
        else animarFreq(freq);

        // presets (frequencia + nome)
        for(int i=0;i<6;i++){
            boolean salvo=slotBand[i]>=0;
            boolean on=freq>0&&(salvo?slotBand[i]==band&&slotFreq[i]==freq:sugestao(i)==freq);
            t.aplicarBotao(slotCards[i],on?t.primary:t.card,on?t.primary:t.border);
            slotTagTxt[i].setTextColor(on?Tema.comAlfa(t.onPrimary,220):t.inkMuted);
            if(!salvo){
                int sug=sugestao(i);
                if(sug>0){
                    slotFreqTxt[i].setText(freqTexto(bandMode,sug));
                    slotFreqTxt[i].setTextColor(on?t.onPrimary:t.inkMuted);
                    slotNameTxt[i].setVisibility(View.GONE);
                    slotNameTxt[i].setTextColor(on?t.onPrimary:t.inkMuted);
                }else{
                    slotFreqTxt[i].setText("—");
                    slotFreqTxt[i].setTextColor(t.inkMuted);
                    slotNameTxt[i].setText("Vazio");
                    slotNameTxt[i].setVisibility(View.VISIBLE);
                    slotNameTxt[i].setTextColor(t.inkMuted);
                }
            }else{
                slotNameTxt[i].setVisibility(View.VISIBLE);
                int modo=slotBand[i]<=2?FM:AM;
                slotFreqTxt[i].setText(freqTexto(modo,slotFreq[i]));
                slotFreqTxt[i].setTextColor(on?t.onPrimary:t.ink);
                String nome=slotPs[i]==null||slotPs[i].isEmpty()?(modo==FM?"FM":"AM"):slotPs[i];
                slotNameTxt[i].setText(nome);
                slotNameTxt[i].setTextColor(on?Tema.comAlfa(t.onPrimary,230):t.inkSoft);
            }
        }
    }

    static final class Dial extends View {
        interface Ouvinte {
            void aoArrastar(int freqAlvo);
            void aoSoltar(int freqAlvo);
            void aoCancelar();
        }
        float freq,faseBusca;
        int modo=-1,freqAtual,snapFreq;
        boolean buscando,arrastando;
        final int[] presets=new int[6];
        int[] estacoes=new int[0];
        Ouvinte ouvinte;
        Tema t=new Tema(true);
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path seta=new Path();
        Dial(Context c){super(c);}

        int freqPorX(float touchX){
            boolean fm=modo!=AM;
            int min=fm?8750:530,max=fm?10800:1600;
            float lx=touchX*1200f/getWidth();
            float frac=Math.max(0f,Math.min(1f,(lx-36f)/1128f));
            float bruto=min+frac*(max-min);
            int f=min+Math.round((bruto-min)/10f)*10;
            if(f<min)f=min;
            if(f>max)f=max;
            int snap=0;
            float melhorDist=15.01f;
            if(estacoes!=null){
                for(int e:estacoes){
                    if(e<min||e>max)continue;
                    float d=Math.abs(e-bruto);
                    if(d<=15f&&d<melhorDist){melhorDist=d;snap=e;}
                }
            }
            snapFreq=snap;
            return snap!=0?snap:f;
        }

        public boolean performClick(){
            return super.performClick();
        }

        public boolean onTouchEvent(MotionEvent ev){
            if(getWidth()<=0)return false;
            int acao=ev.getActionMasked();
            if(acao==MotionEvent.ACTION_DOWN){
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                arrastando=true;
                int alvo=freqPorX(ev.getX());
                freq=alvo;
                invalidate();
                if(ouvinte!=null)ouvinte.aoArrastar(alvo);
                return true;
            }
            if(acao==MotionEvent.ACTION_MOVE){
                if(!arrastando)return false;
                int alvo=freqPorX(ev.getX());
                if(alvo!=Math.round(freq)){
                    freq=alvo;
                    invalidate();
                    if(ouvinte!=null)ouvinte.aoArrastar(alvo);
                }
                return true;
            }
            if(acao==MotionEvent.ACTION_UP){
                if(!arrastando)return false;
                int alvo=freqPorX(ev.getX());
                arrastando=false;
                snapFreq=0;
                freq=alvo;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                if(ouvinte!=null)ouvinte.aoSoltar(alvo);
                performClick();
                return true;
            }
            if(acao==MotionEvent.ACTION_CANCEL){
                if(!arrastando)return false;
                arrastando=false;
                snapFreq=0;
                freq=freqAtual;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                if(ouvinte!=null)ouvinte.aoCancelar();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        protected void onDraw(Canvas c){
            if(getWidth()==0||getHeight()==0)return;
            c.save();
            c.scale(getWidth()/1200f,getHeight()/88f);
            boolean fm=modo!=AM;
            int min=fm?8750:530,max=fm?10800:1600;
            float passo=1128f/(max-min);
            boolean emBusca=buscando&&!arrastando;
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(t.divider);
            pen.setStrokeWidth(1.5f);
            c.drawLine(36f,46f,1164f,46f,pen);
            pen.setTextSize(19);
            pen.setTextAlign(Paint.Align.CENTER);
            for(int f=min;f<=max;f+=10){
                boolean grande=f%(fm?200:100)==0;
                boolean medio=!grande&&(f%50==0);
                float x=36f+(f-min)*passo;
                pen.setColor(grande?t.inkSoft:(medio?t.border:t.track));
                pen.setStrokeWidth(grande?2f:1.5f);
                c.drawLine(x,grande?16f:(medio?26f:35f),x,46f,pen);
                if(grande){
                    pen.setColor(t.inkSoft);
                    c.drawText(String.valueOf(fm?f/100:f),x,74f,pen);
                }
            }
            if(estacoes!=null){
                for(int ef:estacoes){
                    if(ef<min||ef>max)continue;
                    float ex=36f+(ef-min)*passo;
                    boolean grudado=arrastando&&snapFreq==ef;
                    boolean atual=!emBusca&&!arrastando&&freqAtual>0&&ef==freqAtual;
                    if(grudado){
                        pen.setColor(Tema.comAlfa(t.ice,75));
                        c.drawCircle(ex,54f,8f,pen);
                        pen.setColor(t.ice);
                        c.drawCircle(ex,54f,4.2f,pen);
                    }else{
                        pen.setColor(atual?t.ice:Tema.comAlfa(t.inkMuted,185));
                        c.drawCircle(ex,54f,atual?3.2f:2.2f,pen);
                    }
                }
            }
            for(int pf:presets){
                if(pf<min||pf>max)continue;
                float px=36f+(pf-min)*passo;
                boolean atual=(!emBusca&&!arrastando&&freqAtual>0&&pf==freqAtual)||(arrastando&&snapFreq==pf);
                pen.setColor(atual?t.ice:t.primaryGlow);
                c.drawCircle(px,54f,3.6f,pen);
            }
            if(freq>0||emBusca){
                float x=36f+(emBusca?1128f*faseBusca:(Math.max(min,Math.min(max,freq))-min)*passo);
                if(arrastando){
                    pen.setColor(Tema.comAlfa(t.ice,60));
                    c.drawCircle(x,16f,15f,pen);
                    pen.setColor(t.ice);
                    c.drawRect(x-2f,16f,x+2f,52f,pen);
                    c.drawCircle(x,16f,9.5f,pen);
                    pen.setColor(t.onPrimary);
                    c.drawCircle(x,16f,3.5f,pen);
                }else{
                    pen.setColor(emBusca?t.warm:t.ice);
                    c.drawRect(x-1.5f,10f,x+1.5f,50f,pen);
                    seta.reset();
                    seta.moveTo(x,2f);
                    seta.lineTo(x-7f,11f);
                    seta.lineTo(x+7f,11f);
                    seta.close();
                    c.drawPath(seta,pen);
                }
            }
            c.restore();
        }
    }

}
