package br.com.painel.auto;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.provider.Settings;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.database.Cursor;
import android.provider.CallLog;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import java.util.*;

public class Painel extends Activity {
    static volatile Painel atual;
    static volatile boolean primeiroPlano;
    static boolean emPrimeiroPlano(Painel p){return p!=null&&p==atual&&primeiroPlano;}
    static boolean emPrimeiroPlano(){return atual!=null&&primeiroPlano;}
    Veiculo vehicle;
    final Ajustes prefsUI=new Ajustes(this);
    PackageManager pm;
    FrameLayout root;
    float scale;
    boolean drawer;
    boolean arranqueSeguro;
    String paginaSessao;
    int u(int v){return Math.round(v*scale);}
    public void onCreate(Bundle b){
        super.onCreate(b);
        pm=getPackageManager();
        vehicle=new Veiculo(this,b);
        map=new Mapa(this);audio=getSystemService(android.media.AudioManager.class);
        scv=new VolumeVelocidade(this);
        viagem.iniciar(android.os.SystemClock.elapsedRealtime());
        root=new FrameLayout(this);
        getWindow().setNavigationBarColor(0xff0b1b30);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xff0b1b30));
        setContentView(root);
        // Pacote 3: auto-restore pós-wipe, safe boot e sessão restaurável —
        // tudo antes do primeiro frame, com fallback silencioso a defaults.
        try{Backup.importarAutomaticoSeNecessario(this);}catch(Throwable ignored){}
        arranqueSeguro=SessaoRestauravel.iniciarArranque(this);
        paginaSessao=arranqueSeguro?null:SessaoRestauravel.lerPagina(this);
        if(!arranqueSeguro)SessaoRestauravel.restaurarVolume(this);
        try{startService(new Intent(this,Vigia.class));}catch(Throwable ignored){}
        registrarTemaSistema();registrarPacotes();registrarConexao();
        if(musica==null){musica=new MusicaTela(this);musica.registrar();}
        // Boot rápido: escrita de acessibilidade e reaplicação do logo vão
        // para depois do primeiro frame, sem mudar o visual.
        root.post(this::garantirTeclas);
        root.postDelayed(()->new Thread(()->BootLogo.reaplicarDoBackupSeNecessario(getApplicationContext()),"bootlogo-restore").start(),600);
        root.addOnLayoutChangeListener((v,l,t,r,bottom,ol,ot,or,ob)->{
            if(r-l!=or-ol || bottom-t!=ob-ot){
                scale=Math.min((r-l)/1280f,(bottom-t)/720f);
                root.post(this::abrirDestino);
            }
        });
    }
    protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        setIntent(i);
        if(scale>0)abrirDestino();
    }
    void abrirDestino(){
        if(descanso!=null)return;
        Intent i=getIntent();
        int tecla=i.getIntExtra(TeclasPainel.EXTRA,-1);
        i.removeExtra(TeclasPainel.EXTRA);
        palette();
        switch(tecla){
            case KeyEvent.KEYCODE_SETTINGS:home();break;
            case KeyEvent.KEYCODE_CALL:telefone();break;
            case TeclasPainel.RADIO:if(!"Rádio".equals(page))radio();break;
            default:{
                String restaurada=paginaSessao;paginaSessao=null;
                if(tecla==-1&&restaurada!=null&&!"Início".equals(restaurada)){abrirPagina(restaurada);break;}
                home();return;
            }
        }
        android.util.Log.i(TeclasPainel.TAG,"Tela "+page);
    }
    void abrirPagina(String nome){
        switch(nome){
            case "Rádio":radio();break;
            case "Bluetooth":bluetooth();break;
            case "Música":musica();break;
            case "Climatização":clima();break;
            case "Veículo":veiculo();break;
            case "Aplicativos":allApps();break;
            case "Ajustes":settings();break;
            case "Telefone":telefone();break;
            case "Contatos":contatos();break;
            case "Recentes":recentes();break;
            default:home();
        }
    }
    void telefone(){
        begin("Telefone");marcarTelefoneVisto(this);barra();
        TextView titulo=label("Telefone",33,ink);
        titulo.setTypeface(Typeface.DEFAULT_BOLD);
        titulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(titulo,36,90,800,72,0);
        String[] nomes={"Contatos","Recentes","Discador"};
        String[] icones={"Contatos","Recentes","Teclado"};
        for(int i=0;i<3;i++){
            int indice=i;
            TextView botao=button(nomes[i],16+i*420,180,408,310,tile,()->abrirTelefone(indice));
            botao.setTextSize(0,u(26));
            symbol(botao,icones[i],68,tema.ice,20);
            centerTile(botao,68,20);
        }
        leading(button("Bluetooth",16,508,1248,92,tema.btn,this::bluetooth),"Bluetooth",36,16);
        dock();
    }
    void abrirTelefone(int indice){
        if(indice==0){contatos();return;}
        if(indice==1){recentes();return;}
        open(new Intent(Intent.ACTION_DIAL));
    }
    public void onBackPressed(){
        if(descanso!=null){sairDescanso();return;}
        if("Ajustes".equals(page))prefsUI.back();
        else if("Contatos".equals(page)||"Recentes".equals(page))telefone();
        else if("Veículo".equals(page))allApps();
        else if(drawer)home();
    }
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus) root.setSystemUiVisibility(5894);
    }
    void open(Intent i){
        try {startActivity(i);}
        catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(this,"Aplicativo indisponível",Toast.LENGTH_SHORT).show();
        }
    }
    List<ResolveInfo> appsCache;
    BroadcastReceiver receptorPacotes;
    List<ResolveInfo> apps(){
        if(appsCache==null){
            appsCache=new ArrayList<>(pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
            Collections.sort(appsCache,new ResolveInfo.DisplayNameComparator(pm));
        }
        return new ArrayList<>(appsCache);
    }
    void registrarPacotes(){
        if(receptorPacotes!=null)return;
        receptorPacotes=new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){appsCache=null;}
        };
        try{
            IntentFilter f=new IntentFilter();
            f.addAction(Intent.ACTION_PACKAGE_ADDED);
            f.addAction(Intent.ACTION_PACKAGE_REMOVED);
            f.addAction(Intent.ACTION_PACKAGE_REPLACED);
            f.addDataScheme("package");
            if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(receptorPacotes,f,Context.RECEIVER_EXPORTED);
            else registerReceiver(receptorPacotes,f);
        }catch(Throwable ignored){receptorPacotes=null;}
    }
    void launch(ResolveInfo app){
        ActivityInfo a=app.activityInfo;
        open(Intent.makeMainActivity(new ComponentName(a.packageName,a.name)));
    }
    String page="",paginaAnterior="";
    void begin(String name){
        contaGiros=null;
        if(descanso!=null)sairDescanso();
        focoLembrete=page.equals(name)&&focoAtual!=null?assinaturaFoco(focoAtual):null;
        limparFoco();
        if("Rádio".equals(page)&&!"Rádio".equals(name)&&radio!=null)radio.parar();
        if("Climatização".equals(page)&&!"Climatização".equals(name)&&clima!=null)clima.parar();
        if("Bluetooth".equals(page)&&!"Bluetooth".equals(name)&&bt!=null)bt.parar();
        if("Música".equals(page)&&!"Música".equals(name)&&musica!=null)musica.parar();
        esconderClima();
        paginaAnterior=page;
        page=name;
        SessaoRestauravel.salvarTudo(this);
        drawer=!name.equals("Início");
        map.stop();
        root.removeAllViews();
        root.setBackgroundColor(paper);
        agendarColeta();
    }
    static int paginaIndice(String nome){
        if(nome==null)return -1;
        switch(nome){
            case "Início":return 0;
            case "Rádio":return 1;
            case "Bluetooth":case "Telefone":case "Contatos":case "Recentes":return 2;
            case "Música":return 3;
            case "Climatização":return 4;
            case "Veículo":return 5;
            case "Aplicativos":return 6;
            case "Ajustes":return 7;
            default:return -1;
        }
    }
    void dock(){
        String[] names={"Início","Rádio","Bluetooth","Música","Climatização","Aplicativos","Ajustes"};
        Runnable[] actions={this::home,this::radio,this::bluetooth,this::musica,this::clima,this::allApps,this::settings};
        if(!page.equals(paginaAnterior)&&prefs().getBoolean("motion",true)){
            int de=paginaIndice(paginaAnterior),para=paginaIndice(page);
            float deslize=(de>=0&&para>=0&&para<de)?-u(48):u(48);
            for(int i=0;i<root.getChildCount();i++){
                View v=root.getChildAt(i);
                v.setAlpha(.75f);v.setTranslationX(deslize);
                v.animate().alpha(1f).translationX(0f).setDuration(180).start();
            }
        }
        LinearLayout bar=new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBaselineAligned(false);
        bar.setBackgroundColor(tema.dock);
        root.addView(bar,new FrameLayout.LayoutParams(-1,u(100),Gravity.BOTTOM));
        View dockLine=new View(this);
        dockLine.setBackgroundColor(tema.night?0xff1e3554:0xff1a365d);
        FrameLayout.LayoutParams dlp=new FrameLayout.LayoutParams(-1,Math.max(1,u(1)),Gravity.BOTTOM);
        dlp.bottomMargin=u(100);
        root.addView(dockLine,dlp);
        for(int i=0;i<names.length;i++){
            String key=names[i];
            boolean selected=page.equals(key)||("Veículo".equals(page)&&"Aplicativos".equals(key));
            LinearLayout tab=new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            tab.setBackgroundColor(selected?tema.dockSelected:tema.dock);
            tema.toque(tab);
            View led=new View(this);
            led.setBackgroundColor(selected?tema.primaryGlow:Color.TRANSPARENT);
            tab.addView(led,new LinearLayout.LayoutParams(-1,u(4)));
            LinearLayout inner=new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER);
            int color=selected?Color.WHITE:tema.dockText;
            ImageView glyph=new ImageView(this);
            glyph.setImageDrawable(new Emblema(key,color));
            // Drawables without an intrinsic size fill the view bounds.
            inner.addView(glyph,u(34),u(34));
            TextView caption=label(key,18,color);
            caption.setTypeface(Typeface.create("sans-serif-medium",selected?Typeface.BOLD:0));
            caption.setPadding(0,u(4),0,0);
            inner.addView(caption,-1,u(30));
            tab.addView(inner,new LinearLayout.LayoutParams(-1,0,1f));
            Runnable action=actions[i];
            tab.setOnClickListener(v->action.run());
            if(i>=2&&i<=3)tab.setOnLongClickListener(v->{choose(key);return true;});
            bar.addView(tab,new LinearLayout.LayoutParams(0,-1,1f));
        }
        showDoors();
    }
    void barra(){
        int soft=tema.btn;
        place(new View(this),0,0,1280,72,tema.bar);
        place(new View(this),0,71,1280,1,tema.divider);
        TextView house=button("",20,10,56,52,soft,this::home);
        symbol(house,"Início",28,night?Color.WHITE:blue,0);
        house.setContentDescription("Início");
        TextClock date=new TextClock(this);
        date.setFormat12Hour("EEE, dd MMM");date.setFormat24Hour("EEE, dd MMM");
        date.setTextColor(tema.inkSoft);date.setTextSize(0,u(21));date.setGravity(Gravity.CENTER_VERTICAL);
        place(date,92,4,250,64,0);
        temperature=leading(button("",298,6,190,60,0,this::clima),"Climatização",27,10);
        temperature.setVisibility(View.GONE);
        vento=leading(button("",490,6,110,60,0,this::clima),"Ventilação",26,8);
        vento.setVisibility(View.GONE);
        place(new View(this),604,20,1,32,tema.divider);
        TextClock time=new TextClock(this);
        time.setFormat24Hour("HH:mm");time.setFormat12Hour("HH:mm");
        time.setGravity(Gravity.CENTER);time.setTextSize(0,u(30));time.setTextColor(ink);
        time.setTypeface(Typeface.DEFAULT_BOLD);place(time,616,4,130,64,0);
        time.setOnLongClickListener(v->{descanso();return true;});
        exterior=leading(button("",880,4,190,64,0,this::clima),"Termômetro",26,8);
        exterior.setContentDescription("Temperatura externa");
        exterior.setVisibility(View.GONE);
        phoneBadge=label("",18,night?tema.ice:tema.primary);
        phoneBadge.setTypeface(Typeface.DEFAULT_BOLD);
        phoneBadge.setSingleLine(true);
        phoneBadge.setGravity(Gravity.CENTER);
        place(phoneBadge,760,10,110,52,tema.iceSoft);
        phoneBadge.setVisibility(View.GONE);
        refreshPhoneType();
        estado=new Estado(this);
        if("Veículo".equals(page)){
            speed=null;
        }else{
            speed=label("—",32,ink);speed.setTypeface(Typeface.DEFAULT_BOLD);place(speed,1122,5,84,62,0);
            place(label("km/h",18,tema.inkSoft),1204,5,55,62,0);
        }
        refreshAir();
    }
    void settings(){prefsUI.show(0);}
    TextView leading(TextView v,String key,int size,int gap){
        Drawable icon=new Emblema(key,v.getCurrentTextColor()==Color.WHITE?Color.WHITE:(night?0xff95caff:0xff18529e));
        icon.setBounds(0,0,u(size),u(size));
        v.setCompoundDrawables(icon,null,null,null);
        v.setCompoundDrawablePadding(u(gap));
        v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setPadding(u(size>=30?24:12),0,u(4),0);
        return v;
    }
    void symbol(TextView v,String key,int size,int color,int gap){
        Drawable icon=new Emblema(key,color);
        icon.setBounds(0,0,u(size),u(size));
        v.setCompoundDrawables(null,icon,null,null);
        v.setCompoundDrawablePadding(u(gap));
        if(v.getText().length()==0&&v.getLayoutParams()!=null&&v.getLayoutParams().height>0){
            int h=v.getLayoutParams().height;
            v.setGravity(Gravity.CENTER);
            v.setPadding(v.getPaddingLeft(),Math.max(0,(h-u(size))/2),v.getPaddingRight(),0);
        }
    }
    void allApps(){
        begin("Aplicativos");barra();
        GridView grid=new GridView(this);
        grid.setNumColumns(5);grid.setVerticalSpacing(u(14));grid.setHorizontalSpacing(u(14));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(android.R.color.transparent);
        List<ResolveInfo> list=apps();
        for(int i=list.size()-1;i>=0;i--)if(getPackageName().equals(list.get(i).activityInfo.packageName))list.remove(i);
        grid.setAdapter(new BaseAdapter(){
            public int getCount(){return list.size()+1;}
            public ResolveInfo getItem(int i){return i==0?null:list.get(i-1);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                ResolveInfo app=getItem(i);
                LinearLayout cell=(LinearLayout)recycled;
                if(cell==null){
                    cell=new LinearLayout(Painel.this);cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setLayoutParams(new AbsListView.LayoutParams(-1,u(158)));
                    cell.setBackgroundColor(tile);
                    tema.toque(cell);
                    ImageView image=new ImageView(Painel.this);
                    image.setBackgroundColor(tema.btn);
                    image.setPadding(u(10),u(10),u(10),u(10));
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    cell.addView(image,u(86),u(86));
                    TextView name=label("",20,ink);name.setTypeface(Typeface.create("sans-serif-medium",0));
                    name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setPadding(u(6),u(9),u(6),0);
                    cell.addView(name,-1,u(44));
                }
                ImageView icon=(ImageView)cell.getChildAt(0);
                int pad=app==null?0:u(10);
                icon.setPadding(pad,pad,pad,pad);
                icon.setBackgroundColor(app==null?Color.TRANSPARENT:tema.btn);
                if(app==null)icon.setImageResource(getResources().getIdentifier("meu_fiesta","drawable",getPackageName()));
                else icon.setImageDrawable(app.loadIcon(pm));
                ((TextView)cell.getChildAt(1)).setText(app==null?"Meu Fiesta":app.loadLabel(pm));
                return cell;
            }
        });
        grid.setOnItemClickListener((parent,view,i,id)->{
            if(i==0){veiculo();}
            else launch(list.get(i-1));
        });
        place(grid,24,84,1232,528,0);
        dock();
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setText(s);
        t.setTextSize(0,u(size));
        t.setTextColor(color);
        return t;
    }
    Tema tema=new Tema(true);
    boolean night;
    int ink, paper, tile, blue=0xff1757ad;
    SharedPreferences prefs(){return getPreferences(0);}
    void place(View v,int x,int y,int w,int h,int bg){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(u(w),u(h));
        p.leftMargin=(root.getWidth()-u(1280))/2+u(x);
        p.topMargin=(root.getHeight()-u(720))/2+u(y);
        if(bg!=0)v.setBackground(tema.caixa(bg,bg==tile||bg==tema.btn?tema.border:0,1));
        root.addView(v,p);
    }
    ImageView comando(String nome,String glifo,int cor,int x,int y,int lado,Runnable acao){
        ImageView v=new ImageView(this);
        v.setContentDescription(nome);
        v.setImageDrawable(new Emblema(glifo,cor));
        int margem=u((lado-40)/2);
        v.setPadding(margem,margem,margem,margem);
        v.setFocusable(true);
        v.setOnClickListener(view->acao.run());
        place(v,x,y,lado,lado,0);
        tema.aplicarBotao(v,tema.btn,tema.border);
        return v;
    }
    TextView button(String s,int x,int y,int w,int h,int bg,Runnable action){
        TextView v=label(s,21,bg==blue?Color.WHITE:ink);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        place(v,x,y,w,h,bg);
        v.setOnClickListener(a->action.run());
        tema.toque(v);
        return v;
    }
    String binding(String key){
        return "Música".equals(key)?"native."+key:key;
    }
    void nativeMedia(String key){
        List<ResolveInfo> list=apps();
        String saved=prefs().getString(binding(key),null);
        ComponentName target=saved!=null?ComponentName.unflattenFromString(saved):null;
        ResolveInfo candidate=null;
        int best=0;
        boolean ambiguous=false;
        for(ResolveInfo r:list){
            ActivityInfo a=r.activityInfo;
            if(!a.exported||!a.enabled)continue;
            if(target!=null){
                if(target.equals(new ComponentName(a.packageName,a.name))){launch(r);return;}
                continue;
            }
            if(!"Música".equals(key))continue;
            int rank=Fonte.rank(a.packageName,r.loadLabel(pm).toString(),
                (a.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0);
            if(rank>best){candidate=r;best=rank;ambiguous=false;}
            else if(rank==best&&rank>0)ambiguous=true;
        }
        if(candidate!=null&&!ambiguous)launch(candidate);
        else choose(key,true);
    }
    void choose(String key){choose(key,false);}
    void choose(String key,boolean openAfter){prefsUI.choose(key,openAfter);}
    TextView shortcut(String key,String pattern,int x,int y,int w,int h,int bg){
        TextView t=button(key,x,y,w,h,bg,()->runApp(key,pattern));
        if(h==62){
            t.setTextSize(0,u(18));
            leading(t,key,25,8);t.setPadding(u(54),0,0,0);
        }
        if(h>=126){
            t.setPadding(0,0,0,0);
            t.setGravity(Gravity.CENTER);
            symbol(t,key,36,bg==blue?Color.WHITE:(night?0xff8fc2ff:0xff1552a4),8);
        }
        String saved=prefs().getString(key,null);
        if(saved!=null&&h>=126){
            ComponentName component=ComponentName.unflattenFromString(saved);
            if(component!=null)try{
                ActivityInfo a=pm.getActivityInfo(component,0);
                t.setText(a.loadLabel(pm));t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                Drawable icon=a.loadIcon(pm);icon.setBounds(0,0,u(36),u(36));
                t.setCompoundDrawables(null,icon,null,null);
            }catch(PackageManager.NameNotFoundException ignored){}
        }
        t.setOnLongClickListener(v->{choose(key);return true;});
        if(h>=126)centerTile(t,36,8);
        return t;
    }
    void centerTile(TextView t,int icon,int gap){
        int h=t.getLayoutParams()!=null?t.getLayoutParams().height:0;
        int line=Math.max(t.getLineHeight(),Math.round(t.getTextSize()*1.35f));
        int block=u(icon)+u(gap)+line;
        if(h<=block)return;
        int pad=Math.max(0,(h-block)/2-u(4));
        t.setGravity(Gravity.CENTER);
        t.setPadding(u(8),pad,u(8),pad);
    }
    void runApp(String key,String pattern){
            String saved=prefs().getString(key,null);
            if(saved!=null){open(Intent.makeMainActivity(ComponentName.unflattenFromString(saved)));return;}
            if("Recentes".equals(key)){recentes();return;}
            if("Contatos".equals(key)){contatos();return;}
            String nativeApp=null;
            switch(key){

                case "Telefone":case "Recentes":nativeApp="com.imotor.contacts/.ui.MainActivity";break;
                case "Bluetooth":nativeApp="com.imotor.btmusic/.ui.MainActivity";break;
                case "CarPlay":nativeApp="com.imotor.phoneconnect/.Carplay";break;
                case "Android Auto":nativeApp="com.imotor.phoneconnect/.AndroidAuto";break;
            }
            List<ResolveInfo> visible=apps();
            if(nativeApp!=null){
                ComponentName target=ComponentName.unflattenFromString(nativeApp);
                for(ResolveInfo a:visible)if(a.activityInfo.packageName.equals(target.getPackageName())&&
                    a.activityInfo.name.equals(target.getClassName())){launch(a);return;}
            }
            for(String match:pattern.split(","))for(ResolveInfo a:visible){
                if(a.loadLabel(pm).toString().toLowerCase(Locale.ROOT).contains(match)){
                    launch(a);return;
                }
            }
            choose(key);
    }
    static final String UI_NIGHT="ui_night_mode";
    android.database.ContentObserver temaObs;
    int mode(){
        int m=prefs().getInt("themeMode",prefs().getBoolean("night",false)?1:2);
        return m>=0&&m<=3?m:2;
    }
    void salvarPosicaoTema(){
        if(map==null||map.fix==null)return;
        double la=map.fix.getLatitude(),lo=map.fix.getLongitude();
        SharedPreferences sp=prefs();
        if(Math.abs(sp.getFloat("temaLat",999f)-la)>0.001||Math.abs(sp.getFloat("temaLon",999f)-lo)>0.001)
            sp.edit().putFloat("temaLat",(float)la).putFloat("temaLon",(float)lo).putBoolean("temaPos",true).apply();
    }
    boolean currentNight(){salvarPosicaoTema();return noiteAtual(this);}
    /** Tema vigente para qualquer tela/serviço: sistema no modo 3, sol no automático. */
    static boolean noiteAtual(Context ctx){
        try{
            SharedPreferences sp=ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE);
            int m=sp.getInt("themeMode",sp.getBoolean("night",false)?1:2);
            if(m<0||m>3)m=2;
            if(m==3){
                int v=Settings.Secure.getInt(ctx.getContentResolver(),UI_NIGHT,0);
                if(v==2)return true;
                if(v==1)return false;
                m=2;
            }
            return Horario.noite(m,Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                sp.getFloat("temaLat",0f),sp.getFloat("temaLon",0f),
                sp.getBoolean("temaPos",false),System.currentTimeMillis());
        }catch(Throwable t){return true;}
    }
    /** Propaga o tema ao Android Auto/CarPlay (CarLetter). */
    void sincronizarSistema(){
        if(mode()==3)return;
        if(!prefs().getBoolean("syncTema",true))return;
        TemaAa.aplicar(this,night);
    }
    void aplicarBrilho(){
        try{
            float desejado=night?0.35f:-1f;
            android.view.WindowManager.LayoutParams a=getWindow().getAttributes();
            if(a.screenBrightness!=desejado){a.screenBrightness=desejado;getWindow().setAttributes(a);}
        }catch(Throwable ignored){}
    }
    void registrarTemaSistema(){
        if(temaObs!=null)return;
        try{
            temaObs=new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())){
                public void onChange(boolean self){
                    if(mode()==3&&active&&currentNight()!=night)redraw();
                }
            };
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(UI_NIGHT),false,temaObs);
        }catch(Throwable ignored){temaObs=null;}
    }
    void redraw(){
        palette();
        switch(page){
            case "Ajustes":prefsUI.render();break;
            case "Telefone":telefone();break;
            case "Contatos":contatos();break;
            case "Recentes":recentes();break;
            case "Aplicativos":allApps();break;
            case "Rádio":radio();break;
            case "Climatização":clima();break;
            case "Veículo":veiculo();break;
            case "Bluetooth":bluetooth();break;
            case "Música":musica();break;

            default:home();
        }
        agendarColeta();
    }

    Estado estado;

    void palette(){
        night=currentNight();
        tema=new Tema(night);
        paper=tema.bg;
        ink=tema.ink;
        tile=tema.card;
        blue=tema.primary;
        sincronizarSistema();aplicarBrilho();
    }
    TextView speed,vento;
    TextView temperature,exterior,phoneBadge;
    static final String ACAO_CONEXAO="com.imotor.action.PHONE_CONNECT_TYPE_CHANGED";
    static final String EXTRA_CONEXAO="extra_phone_type";
    static final String SYS_CARLETTER_STATE="carletter_connect_state";
    static final String SYS_CARLETTER_MODE="carletter_connect_mode";
    static final String[][] PROPS_PROJECAO={
        {"aauto.phonelink.type","Android Auto"},
        {"zj.phonelink.type","CarPlay"},
        {"airplay.phonelink.type","AirPlay"},
        {"carlife.phonelink.type","CarLife"},
        {"androidLink.phonelink.type","Android Link"},
        {"hicar.phonelink.type","HiCar"}
    };
    BroadcastReceiver receptorConexao;
    android.database.ContentObserver carletterObs;
    static String nomePhoneType(String raw){
        if(raw==null)return null;
        switch(raw.trim()){
            case "aauto":return "Android Auto";
            case "carplay":return "CarPlay";
            case "carlife":return "CarLife";
            case "androidLink":return "Android Link";
            case "airplay":return "AirPlay";
            case "hicar":return "HiCar";
            default:return null;
        }
    }
    static String nomeModoCarletter(int mode){
        switch(mode){
            case 1:return "AirPlay";
            case 2:return "CarPlay";
            case 3:return "Android Auto";
            case 4:return "Android Link";
            case 5:return "CarLife";
            case 7:return "HiCar";
            default:return null;
        }
    }
    static String sysProp(String key){
        try{
            Class<?> sp=Class.forName("android.os.SystemProperties");
            Object v=sp.getMethod("get",String.class,String.class).invoke(null,key,"");
            return v!=null?v.toString().trim():"";
        }catch(Throwable ignored){return "";}
    }
    static boolean propAtiva(String v){
        if(v==null)return false;
        String s=v.trim().toLowerCase(Locale.ROOT);
        return !s.isEmpty()&&!"0".equals(s)&&!"false".equals(s)&&!"none".equals(s)
            &&!"null".equals(s)&&!"off".equals(s)&&!"disconnected".equals(s)&&!"disconnect".equals(s);
    }
    static String projecaoSysProps(){
        for(String[] par:PROPS_PROJECAO){
            if(propAtiva(sysProp(par[0])))return par[1];
        }
        return null;
    }
    static String curtoPhoneType(String nome){
        if(nome==null)return null;
        switch(nome){
            case "Android Auto":return "AA";
            case "CarPlay":return "CarPlay";
            case "CarLife":return "CarLife";
            case "Android Link":return "AL";
            case "AirPlay":return "AirPlay";
            case "HiCar":return "HiCar";
            default:return null;
        }
    }
    void sincronizarProjecao(boolean forcarTema){
        String anterior=prefs().getString("phoneType",null);
        String atualNome=projecaoAtual(this);
        if(atualNome==null?anterior!=null:!atualNome.equals(anterior)){
            SharedPreferences.Editor ed=prefs().edit();
            if(atualNome==null)ed.remove("phoneType");else ed.putString("phoneType",atualNome);
            ed.apply();
        }
        refreshPhoneType();
        if(musica!=null)musica.projecaoMudou();
        if(bt!=null)bt.render();
        if("Início".equals(page))atualizarHomeVivo();
        if(forcarTema&&atualNome!=null&&mode()!=3&&prefs().getBoolean("syncTema",true)&&root!=null){
            final boolean noite=night;
            root.postDelayed(()->TemaAa.forcar(Painel.this,noite),1500);
            root.postDelayed(()->TemaAa.forcar(Painel.this,noite),4000);
        }
    }
    void registrarConexao(){
        if(receptorConexao==null){
            receptorConexao=new BroadcastReceiver(){
                public void onReceive(Context c,Intent i){
                    if(i==null||!ACAO_CONEXAO.equals(i.getAction()))return;
                    String raw=i.getStringExtra(EXTRA_CONEXAO);
                    String nome=nomePhoneType(raw);
                    android.util.Log.i(TeclasPainel.TAG,"PHONE_CONNECT_TYPE_CHANGED raw="+raw+" -> "+nome);
                    SharedPreferences.Editor ed=prefs().edit();
                    if(nome==null)ed.remove("phoneType");else ed.putString("phoneType",nome);
                    ed.apply();
                    refreshPhoneType();
                    if(musica!=null)musica.projecaoMudou();
                    if(bt!=null)bt.render();
                    if("Início".equals(page))atualizarHomeVivo();
                    if(mode()!=3&&prefs().getBoolean("syncTema",true)&&root!=null){
                        final boolean noite=night;
                        root.postDelayed(()->TemaAa.forcar(Painel.this,noite),1500);
                        root.postDelayed(()->TemaAa.forcar(Painel.this,noite),4000);
                    }
                }
            };
            try{
                IntentFilter f=new IntentFilter(ACAO_CONEXAO);
                if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(receptorConexao,f,Context.RECEIVER_EXPORTED);
                else registerReceiver(receptorConexao,f);
            }catch(Throwable e){
                android.util.Log.w(TeclasPainel.TAG,"PHONE_CONNECT_TYPE_CHANGED register",e);
                receptorConexao=null;
            }
        }
        if(carletterObs==null){
            try{
                carletterObs=new android.database.ContentObserver(new Handler(Looper.getMainLooper())){
                    public void onChange(boolean self){
                        sincronizarProjecao(true);
                    }
                };
                ContentResolver cr=getContentResolver();
                cr.registerContentObserver(Settings.System.getUriFor(SYS_CARLETTER_STATE),false,carletterObs);
                cr.registerContentObserver(Settings.System.getUriFor(SYS_CARLETTER_MODE),false,carletterObs);
            }catch(Throwable e){
                android.util.Log.w(TeclasPainel.TAG,"carletter observer register",e);
                carletterObs=null;
            }
        }
    }
    void desregistrarConexao(){
        if(receptorConexao!=null){
            try{unregisterReceiver(receptorConexao);}catch(Throwable ignored){}
            receptorConexao=null;
        }
        if(carletterObs!=null){
            try{getContentResolver().unregisterContentObserver(carletterObs);}catch(Throwable ignored){}
            carletterObs=null;
        }
    }
    /** Nome amigável da projeção ativa (Android Auto/CarPlay/...), ou null. */
    static String projecaoAtual(Context ctx){
        if(ctx==null)return null;
        int clState=-1;
        try{
            ContentResolver cr=ctx.getContentResolver();
            clState=Settings.System.getInt(cr,SYS_CARLETTER_STATE,-1);
            if(clState==1){
                String porModo=nomeModoCarletter(Settings.System.getInt(cr,SYS_CARLETTER_MODE,-1));
                if(porModo!=null)return porModo;
            }
        }catch(Throwable ignored){}
        String porProp=projecaoSysProps();
        if(porProp!=null)return porProp;
        if(clState==0)return null;
        try{
            SharedPreferences sp=ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE);
            String nome=sp.getString("phoneType",null);
            if(nome==null||nome.isEmpty())return null;
            String mapeado=nomePhoneType(nome);
            return mapeado!=null?mapeado:nome;
        }catch(Throwable t){return null;}
    }
    void refreshPhoneType(){
        if(phoneBadge==null)return;
        String nome=projecaoAtual(this);
        String curto=curtoPhoneType(nome);
        if(curto==null){
            phoneBadge.setText("");
            phoneBadge.setContentDescription(null);
            phoneBadge.setVisibility(View.GONE);
            return;
        }
        phoneBadge.setText(curto);
        phoneBadge.setContentDescription("Projeção "+nome);
        phoneBadge.setVisibility(View.VISIBLE);
    }
    void refreshExterior(){
        if(exterior==null)return;
        String e=ClienteVeiculo.exterior;
        if(!e.contentEquals(exterior.getText())){
            exterior.setText(e);
            exterior.setContentDescription(e.isEmpty()?"Temperatura externa":"Temperatura externa "+e);
        }
        exterior.setVisibility(e.isEmpty()?View.GONE:View.VISIBLE);
    }
    void refreshAir(){
        if(temperature==null)return;
        boolean cv=ClienteVeiculo.conectado;
        boolean desligado=cv&&!ClienteVeiculo.ligado;
        String t=desligado?"":(!tempApi.isEmpty()?tempApi:cv?ClienteVeiculo.temp:"");
        String f=desligado?"":(!fanApi.isEmpty()?fanApi:cv?ClienteVeiculo.fan:"");
        t=t!=null?t.trim():"";
        f=f!=null?f.trim():"";
        if(t.isEmpty()||"—".equals(t))t="";
        if(f.isEmpty()||"—".equals(f))f="";
        temperature.setVisibility(t.isEmpty()?View.GONE:View.VISIBLE);
        vento.setVisibility(f.isEmpty()?View.GONE:View.VISIBLE);
        if(!t.contentEquals(temperature.getText())){
            temperature.setText(t);temperature.setTextSize(0,u(t.contains("/")?19:24));
        }
        if(!f.contentEquals(vento.getText())){
            vento.setText(f);vento.setTextSize(0,u(f.length()>2?20:26));
        }
        temperature.setAlpha(!tempApi.isEmpty()||!t.isEmpty()?1f:.65f);
        // encosta o vento no fim do texto da temperatura, com 24px de folga
        int tw=Math.round(temperature.getPaint().measureText(temperature.getText().toString()));
        int w=u(12)+u(27)+u(10)+tw+u(8);
        FrameLayout.LayoutParams tl=(FrameLayout.LayoutParams)temperature.getLayoutParams();
        if(tl!=null&&tl.width!=w){tl.width=w;temperature.setLayoutParams(tl);}
        int vx=t.isEmpty()?u(298):(u(298)+w+u(16));
        FrameLayout.LayoutParams vl=(FrameLayout.LayoutParams)vento.getLayoutParams();
        int lm=(root.getWidth()-u(1280))/2+vx;
        if(vl!=null&&vl.leftMargin!=lm){vl.leftMargin=lm;vento.setLayoutParams(vl);}
        refreshExterior();
    }
    // Home viva: referências dos tiles/overlays reconstruídos a cada home().
    TextView telefoneCard,btnRecentes,seloPerdidas;
    TextView atalhoCarPlay,atalhoAndroidAuto,atalhoContinuar;
    TextView subCarPlay,subAndroidAuto,subContinuar;
    View pontoCarPlay,pontoAndroidAuto,pontoContinuar;
    String telefoneTitulo="Telefone";
    int homeVivoGen;
    void home(){
        palette();begin("Início");barra();
        int soft=tema.btn;
        place(map,16,152,708,454,tile);
        map.setClipToOutline(true);
        map.setOnClickListener(v->{if(!map.allowed())enableGps();else routeApp();});
        map.setOnLongClickListener(v->{choose("Navegação");return true;});
        TextView nav=leading(button("Navegação",16,82,708,72,blue,this::routeApp),"Navegação",34,14);
        nav.setOnLongClickListener(v->{choose("Navegação");return true;});
        TextView buscar=button("Destino",528,91,180,54,0xff275799,this::destination);
        buscar.setTextColor(Color.WHITE);
        leading(buscar,"Busca",26,10);
        buscar.setOnLongClickListener(v->{cities();return true;});
        TextView centro=button("",644,168,60,60,tile,map::center);
        symbol(centro,"Centro",30,night?Color.WHITE:blue,0);centro.setContentDescription("Centralizar");
        map.centerButton=centro;
        map.centerButton.setVisibility(map.free?View.VISIBLE:View.GONE);
        TextView credit=button("© OpenStreetMap",520,565,196,48,night?0xbb152841:0xbbffffff,()->new android.app.AlertDialog.Builder(this)
            .setTitle("São Paulo · mapa offline")
            .setMessage("Dados © colaboradores do OpenStreetMap, licença ODbL 1.0. Extrato do Sudeste via Geofabrik. Limite estadual do IBGE.\n\nO mapa e a busca de cidades funcionam sem internet. Rotas e endereços dependem do navegador externo.")
            .setPositiveButton("Licença",(d,i)->open(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.openstreetmap.org/copyright"))))
            .setNegativeButton("Fechar",null).show());
        credit.setTextSize(0,u(14));
        place(new View(this),736,82,528,156,tile);
        TextView phone=shortcut("Telefone","bt phone,telefone,bluetooth",754,89,490,73,0);
        if(!prefs().contains("Telefone"))phone.setOnClickListener(v->telefone());
        phone.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);phone.setTextSize(0,u(25));
        Drawable handset=new Emblema("Telefone",night?Color.WHITE:blue);handset.setBounds(0,0,u(34),u(34));
        phone.setCompoundDrawables(null,null,handset,null);
        telefoneCard=phone;
        telefoneTitulo=phone.getText()!=null&&phone.getText().length()>0?phone.getText().toString():"Telefone";
        btnRecentes=shortcut("Recentes","bt phone,telefone,bluetooth",750,163,245,62,soft);
        seloPerdidas=label("",15,night?tema.bg:Color.WHITE);
        seloPerdidas.setTypeface(Typeface.DEFAULT_BOLD);
        seloPerdidas.setGravity(Gravity.CENTER);seloPerdidas.setSingleLine(true);
        seloPerdidas.setClickable(false);seloPerdidas.setFocusable(false);
        GradientDrawable seloBg=new GradientDrawable();
        seloBg.setShape(GradientDrawable.OVAL);seloBg.setColor(tema.listaCor(tema.danger));
        seloPerdidas.setBackground(seloBg);
        seloPerdidas.setVisibility(View.GONE);
        place(seloPerdidas,967,150,30,30,0);
        shortcut("Contatos","contatos,contacts,bt phone",1005,163,245,62,soft);
        if(!vehicle.render()){
            place(new View(this),736,250,528,356,tile);
            atalhoCarPlay=shortcut("CarPlay","appleplay,carplay,zlink,tlink,autokit",748,262,247,160,soft);
            atalhoAndroidAuto=shortcut("Android Auto","android auto,zlink,tlink,headunit",1005,262,247,160,soft);
            // Continuar no lugar do Spotify: volta à última sessão de mídia
            // (rádio ou Música/BT/AA) em vez de abrir um app de streaming avulso;
            // a faixa/estação atual aparece como estado por baixo do nome.
            atalhoContinuar=shortcut("Continuar","",748,433,247,161,soft);
            atalhoContinuar.setOnClickListener(v->abrirContinuar());
            atalhoContinuar.setOnLongClickListener(v->{musica();return true;});
            shortcut("Mapas","google maps,maps",1005,433,247,161,soft);
            subCarPlay=criarRotuloEstado(760,384,223,30);
            pontoCarPlay=criarPonto(967,274,Color.WHITE);
            subAndroidAuto=criarRotuloEstado(1017,384,223,30);
            pontoAndroidAuto=criarPonto(1224,274,Color.WHITE);
            subContinuar=criarRotuloEstado(760,556,223,30);
            pontoContinuar=criarPonto(967,445,night?tema.ice:tema.primary);
            pontoCarPlay.setVisibility(View.GONE);pontoAndroidAuto.setVisibility(View.GONE);pontoContinuar.setVisibility(View.GONE);
        }else{
            atalhoCarPlay=null;atalhoAndroidAuto=null;atalhoContinuar=null;
            subCarPlay=null;subAndroidAuto=null;subContinuar=null;
            pontoCarPlay=null;pontoAndroidAuto=null;pontoContinuar=null;
        }
        dock();refreshAir();atualizarHomeVivo();
        adiarMapa();
        map.update();
    }
    // ---- Home viva (sem polls): recalcula em home(), onResume com a Home
    // ---- ativa e no broadcast de projeção; o resto é estado já persistido.

    static final String PREF_PERDIDAS_VISTO="tel.perdidas.vistoEm";

    static void marcarTelefoneVisto(Context ctx){
        try{ctx.getSharedPreferences(Backup.PREFS,Context.MODE_PRIVATE).edit()
            .putLong(PREF_PERDIDAS_VISTO,System.currentTimeMillis()).apply();}catch(Throwable ignored){}
    }

    TextView criarRotuloEstado(int x,int y,int w,int h){
        TextView t=label("",16,ink);
        t.setGravity(Gravity.CENTER);t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        place(t,x,y,w,h,0);
        return t;
    }
    View criarPonto(int x,int y,int cor){
        View v=new View(this);
        GradientDrawable g=new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);g.setColor(tema.listaCor(cor));
        v.setBackground(g);
        place(v,x,y,16,16,0);
        return v;
    }

    String destinoContinuar(){
        if(projecaoAtual(this)!=null)return "musica";
        String ultima=SessaoRestauravel.lerUltimaMidia(this);
        if(ultima!=null)return ultima;
        try{
            SharedPreferences sp=prefs();
            String fonte=sp.getString("sessao.musica.fonte","");
            String tituloMus=sp.getString("sessao.musica.titulo","");
            String tituloBt=sp.getString("sessao.bt.titulo","");
            if((fonte!=null&&!fonte.isEmpty())||(tituloMus!=null&&!tituloMus.isEmpty())
                ||(tituloBt!=null&&!tituloBt.isEmpty()))return "musica";
            if(sp.getInt("sessao.radio.freq",0)>0)return "radio";
        }catch(Throwable ignored){}
        return "inicio";
    }

    void abrirContinuar(){
        String d=destinoContinuar();
        if("radio".equals(d))radio();
        else if("musica".equals(d))musica();
        else home();
    }

    String textoContinuar(){
        try{
            SharedPreferences sp=prefs();
            String destino=destinoContinuar();
            if("radio".equals(destino)){
                int freq=sp.getInt("sessao.radio.freq",0);
                int modo=sp.getInt("sessao.radio.bandMode",RadioTela.FM);
                String ps=sp.getString("sessao.radio.ps","");
                String base=freq>0?RadioTela.freqCompleta(modo,freq):"Rádio";
                return ps!=null&&!ps.trim().isEmpty()?base+" · "+ps.trim():base;
            }
            if("musica".equals(destino)){
                String titulo=sp.getString("sessao.musica.titulo","");
                String artista=sp.getString("sessao.musica.artista","");
                if(titulo==null||titulo.trim().isEmpty()){
                    titulo=sp.getString("sessao.bt.titulo","");
                    artista=sp.getString("sessao.bt.artista","");
                }
                if(titulo!=null&&!titulo.trim().isEmpty()){
                    String t=titulo.trim();
                    return artista!=null&&!artista.trim().isEmpty()?t+" · "+artista.trim():t;
                }
                String proj=projecaoAtual(this);
                if(proj!=null)return proj;
                String fonte=sp.getString("sessao.musica.fonte","");
                return "aa".equals(fonte)?"Projeção":"bt".equals(fonte)?"Bluetooth":fonte!=null&&!fonte.isEmpty()?"Música local":"Música";
            }
        }catch(Throwable ignored){}
        return "Página inicial";
    }

    void aplicarEstadoTile(TextView rotulo,View ponto,TextView tile,boolean ativo,
                           String estado,int corAtivo,int corInativo,String desc){
        if(rotulo!=null){
            rotulo.setText(estado!=null?estado:"");
            rotulo.setTextColor(ativo?corAtivo:corInativo);
            rotulo.setVisibility(estado!=null&&!estado.isEmpty()?View.VISIBLE:View.GONE);
        }
        if(ponto!=null)ponto.setVisibility(ativo?View.VISIBLE:View.GONE);
        if(tile!=null)tile.setContentDescription(desc);
    }

    /** Azul (blue) = projeção conectada; sem conexão o tile volta ao tom normal (btn). */
    void aplicarDestaqueProjecao(TextView tile,String chave,boolean ativo){
        if(tile==null)return;
        try{
            int bg=ativo?blue:tema.btn;
            tile.setBackground(tema.caixa(bg,bg==tema.btn?tema.border:0,1));
            tile.setTextColor(ativo?Color.WHITE:ink);
            if(prefs().getString(chave,null)==null){
                Drawable icon=new Emblema(chave,ativo?Color.WHITE:(night?0xff8fc2ff:0xff1552a4));
                icon.setBounds(0,0,u(36),u(36));
                tile.setCompoundDrawables(null,icon,null,null);
            }
        }catch(Throwable ignored){}
    }

    void atualizarHomeVivo(){
        if(!"Início".equals(page))return;
        final int gen=++homeVivoGen;
        String proj=projecaoAtual(this);
        boolean cp="CarPlay".equals(proj),aa="Android Auto".equals(proj);
        int corAtivoSoft=night?tema.ice:tema.primary;
        aplicarEstadoTile(subCarPlay,pontoCarPlay,atalhoCarPlay,cp,cp?"Conectado":"Não conectado",
            Color.WHITE,tema.inkMuted,"CarPlay, "+(cp?"conectado":"não conectado"));
        aplicarDestaqueProjecao(atalhoCarPlay,"CarPlay",cp);
        aplicarEstadoTile(subAndroidAuto,pontoAndroidAuto,atalhoAndroidAuto,aa,aa?"Conectado":"Não conectado",
            Color.WHITE,tema.inkMuted,"Android Auto, "+(aa?"conectado":"não conectado"));
        aplicarDestaqueProjecao(atalhoAndroidAuto,"Android Auto",aa);
        boolean sessao=!"inicio".equals(destinoContinuar());
        String txtContinuar=textoContinuar();
        aplicarEstadoTile(subContinuar,pontoContinuar,atalhoContinuar,sessao,txtContinuar,
            corAtivoSoft,tema.inkSoft,"Continuar: "+txtContinuar);
        atualizarBtCard(gen);
        atualizarPerdidas(gen);
    }

    static final int[] PERFIS_BT_CARD={11,16,BluetoothProfile.A2DP,BluetoothProfile.HEADSET};

    void atualizarBtCard(final int gen){
        if(telefoneCard==null)return;
        BluetoothAdapter ad=null;
        try{
            BluetoothManager bm=(BluetoothManager)getSystemService(Context.BLUETOOTH_SERVICE);
            ad=bm!=null?bm.getAdapter():null;
            if(ad==null||!ad.isEnabled()){aplicarEstadoTelefone(null);return;}
        }catch(Throwable ignored){aplicarEstadoTelefone(null);return;}
        perfilBt(ad,0,gen);
    }

    void perfilBt(final BluetoothAdapter ad,final int idx,final int gen){
        if(idx>=PERFIS_BT_CARD.length){
            root.post(()->{if(gen==homeVivoGen&&"Início".equals(page))aplicarEstadoTelefone(null);});
            return;
        }
        final int perfil=PERFIS_BT_CARD[idx];
        try{
            boolean ok=ad.getProfileProxy(this,new BluetoothProfile.ServiceListener(){
                public void onServiceConnected(int p,BluetoothProfile proxy){
                    List<BluetoothDevice> devs=null;
                    try{devs=proxy!=null?proxy.getConnectedDevices():null;}catch(Throwable ignored){}
                    try{ad.closeProfileProxy(p,proxy);}catch(Throwable ignored){}
                    if(gen!=homeVivoGen)return;
                    if(devs!=null&&!devs.isEmpty()){
                        final String txt=textoAparelho(devs.get(0));
                        if(txt!=null&&!txt.isEmpty()){
                            root.post(()->{if(gen==homeVivoGen&&"Início".equals(page))aplicarEstadoTelefone(txt);});
                            return;
                        }
                    }
                    perfilBt(ad,idx+1,gen);
                }
                public void onServiceDisconnected(int p){}
            },perfil);
            if(!ok)perfilBt(ad,idx+1,gen);
        }catch(Throwable ignored){
            perfilBt(ad,idx+1,gen);
        }
    }

    static String textoAparelho(BluetoothDevice d){
        if(d==null)return null;
        String nome=BluetoothTela.nome(d);
        if(nome==null||nome.trim().isEmpty())return null;
        int bat=bateriaBt(d);
        return bat>=0?nome.trim()+" · "+bat+"%":nome.trim();
    }

    static int bateriaBt(BluetoothDevice d){
        try{
            Object v=BluetoothDevice.class.getMethod("getBatteryLevel").invoke(d);
            if(v instanceof Number){int b=((Number)v).intValue();return b>=0&&b<=100?b:-1;}
        }catch(Throwable ignored){}
        try{
            java.lang.reflect.Method m=BluetoothDevice.class.getDeclaredMethod("getBatteryLevel");
            m.setAccessible(true);
            Object v=m.invoke(d);
            if(v instanceof Number){int b=((Number)v).intValue();return b>=0&&b<=100?b:-1;}
        }catch(Throwable ignored){}
        return -1;
    }

    void aplicarEstadoTelefone(String estado){
        if(telefoneCard==null||!telefoneCard.isAttachedToWindow())return;
        String titulo=telefoneTitulo!=null&&!telefoneTitulo.isEmpty()?telefoneTitulo:"Telefone";
        telefoneCard.setMaxLines(2);
        telefoneCard.setSingleLine(false);
        telefoneCard.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(estado==null||estado.trim().isEmpty()){
            telefoneCard.setText(titulo);
            telefoneCard.setContentDescription("Telefone");
            return;
        }
        SpannableStringBuilder sb=new SpannableStringBuilder(titulo);
        sb.setSpan(new StyleSpan(Typeface.BOLD),0,titulo.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new AbsoluteSizeSpan(u(23)),0,titulo.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int ini=sb.length();
        sb.append("\n").append(estado.trim());
        sb.setSpan(new AbsoluteSizeSpan(u(16)),ini+1,sb.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(tema.inkSoft),ini+1,sb.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        telefoneCard.setText(sb);
        telefoneCard.setContentDescription("Telefone, "+estado.trim());
    }

    void atualizarPerdidas(final int gen){
        if(seloPerdidas==null)return;
        new Thread(()->{
            int total=0;
            try{
                if(checkSelfPermission("android.permission.READ_CALL_LOG")==PackageManager.PERMISSION_GRANTED){
                    SharedPreferences sp=prefs();
                    long visto;
                    if(sp.contains(PREF_PERDIDAS_VISTO)){
                        visto=sp.getLong(PREF_PERDIDAS_VISTO,0);
                    }else{
                        visto=System.currentTimeMillis();
                        sp.edit().putLong(PREF_PERDIDAS_VISTO,visto).apply();
                    }
                    Cursor c=null;
                    try{
                        c=getContentResolver().query(CallLog.Calls.CONTENT_URI,
                            new String[]{CallLog.Calls._ID},
                            CallLog.Calls.TYPE+"=? AND "+CallLog.Calls.DATE+">?",
                            new String[]{String.valueOf(CallLog.Calls.MISSED_TYPE),String.valueOf(visto)},
                            null);
                        if(c!=null)total=c.getCount();
                    }finally{if(c!=null)try{c.close();}catch(Throwable ignored){}}
                }
            }catch(Throwable ignored){total=0;}
            final int n=total;
            root.post(()->{
                if(gen!=homeVivoGen||!"Início".equals(page))return;
                if(seloPerdidas==null||!seloPerdidas.isAttachedToWindow())return;
                if(n>0){
                    seloPerdidas.setText(n>99?"99+":String.valueOf(n));
                    seloPerdidas.setVisibility(View.VISIBLE);
                    if(btnRecentes!=null)btnRecentes.setContentDescription("Recentes, "+n+(n==1?" chamada perdida":" chamadas perdidas"));
                }else{
                    seloPerdidas.setVisibility(View.GONE);
                    if(btnRecentes!=null)btnRecentes.setContentDescription("Recentes");
                }
            });
        },"home-perdidas").start();
    }

    /** Boot rápido/safe boot: tiles do mapa só depois do primeiro frame. */
    void adiarMapa(){
        if(map==null)return;
        Runnable ligar=()->{if(active&&"Início".equals(page))map.start();};
        if(arranqueSeguro)root.postDelayed(ligar,1500);else root.post(ligar);
    }
    Mapa map;
    android.media.AudioManager audio;
    VolumeVelocidade scv;
    final Viagem viagem=new Viagem();
    boolean avisoManutencaoMostrado;
    void atualizarScv(){
        if(scv!=null)scv.atualizar(map!=null?map.ultimoKmh:-1,android.os.SystemClock.elapsedRealtime());
    }
    void verificarManutencao(){
        long km=ClienteVeiculo.hodometroKm;
        if(km>0)viagem.registrarHodometro(km,android.os.SystemClock.elapsedRealtime());
        if(km>0&&!avisoManutencaoMostrado){
            Manutencao.Resumo r=Manutencao.resumir(prefs(),km);
            if(r.nivel>=1&&r.aviso!=null){
                avisoManutencaoMostrado=true;
                Toast.makeText(this,"Manutenção: "+r.aviso,Toast.LENGTH_LONG).show();
            }
        }
    }
    boolean active,hasDoors;
    Runnable disconnect;
    int portasApi,mostradas;
    TextView doors,volume;
    String tempApi="",fanApi="";
    void cities(){
        ArrayList<String> names=new ArrayList<>();Map<String,int[]> points=new HashMap<>();
        try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("cidades.tsv"),"UTF-8"))){
            for(String row;(row=reader.readLine())!=null;){
                String[] v=row.split("\t");String name=v[0];int index=2;while(points.containsKey(name))name=v[0]+" ("+(index++)+")";names.add(name);points.put(name,new int[]{Integer.parseInt(v[1]),Integer.parseInt(v[2])});
            }
        }catch(Exception e){Toast.makeText(this,"Lista de cidades indisponível",Toast.LENGTH_SHORT).show();return;}
        EditText query=new EditText(this);query.setSingleLine();query.setHint("Buscar cidade em SP");
        ListView list=new ListView(this);
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.addView(query);body.addView(list,-1,u(330));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(names));
        list.setAdapter(adapter);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setView(body).setNegativeButton("Fechar",null).show();
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){}
            String fold(String s){return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);}
            public void onTextChanged(CharSequence s,int a,int b,int c){
                String q=fold(s.toString().trim());adapter.setNotifyOnChange(false);adapter.clear();
                for(String n:names)if(fold(n).contains(q))adapter.add(n);
                adapter.notifyDataSetChanged();
            }
        });
        list.setOnItemClickListener((par,v,i,id)->{int[] xy=points.get(adapter.getItem(i));dialog.dismiss();map.city(xy[0],xy[1]);});
    }
    void destination(){
        EditText input=new EditText(this);input.setHint("Endereço ou lugar");input.setSingleLine();
        new android.app.AlertDialog.Builder(this).setTitle("Buscar no navegador GPS").setView(input)
            .setPositiveButton("Buscar",(d,i)->{
                String text=input.getText().toString().trim();if(text.isEmpty())return;
                Intent search=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("geo:0,0?q="+android.net.Uri.encode(text)));
                String saved=prefs().getString("Navegação",null);
                if(saved!=null){
                    ComponentName chosen=ComponentName.unflattenFromString(saved);
                    if(chosen!=null)search.setPackage(chosen.getPackageName());
                }else{
                    for(String pkg:new String[]{"com.waze","com.google.android.apps.maps"}){
                        search.setPackage(pkg);
                        if(search.resolveActivity(pm)!=null)break;
                    }
                }
                if(search.resolveActivity(pm)==null)search.setPackage(null);
                open(search);
            }).setNegativeButton("Cancelar",null).show();
    }
    void routeApp(){runApp("Navegação","waze,google maps,maps");}
    void enableGps(){
        new android.app.AlertDialog.Builder(this).setTitle("Mapa em tempo real")
            .setMessage("O GPS centraliza o mapa offline de São Paulo. Sua posição é processada na central.")
            .setNeutralButton("Permissões",(d,i)->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))))
            .setPositiveButton("Ativar",(d,i)->requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION","android.permission.ACCESS_COARSE_LOCATION"},2))
            .setNegativeButton("Cancelar",null).show();
    }
    public void onRequestPermissionsResult(int r,String[] names,int[] grants){
        super.onRequestPermissionsResult(r,names,grants);
        if(r==2&&active){map.locator.stop();if(!drawer)map.start();else map.locator.start();}
        if(r==3&&grants!=null&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED){
            if(Backup.importar(this)){palette();home();}
        }
        if((r==TelefoneTela.PEDIDO_CONTATOS||r==TelefoneTela.PEDIDO_RECENTES)
            &&("Contatos".equals(page)||"Recentes".equals(page)))redraw();
    }
    protected void onResume(){
        super.onResume();atual=this;primeiroPlano=true;active=true;
        AvisoFlutuante.esconderTudo();
        registrarConexao();
        sincronizarProjecao(false);
        refreshExterior();
        if(descanso==null&&"Ajustes".equals(page)&&prefsUI.picking==null)prefsUI.render();
        if(!drawer)map.start();else map.locator.start();
        if(pm.hasSystemFeature("android.hardware.type.automotive")&&android.os.Build.VERSION.SDK_INT>=29){
            try{disconnect=Carro.connect(this);}catch(LinkageError|RuntimeException ignored){}
        }
        agendarOsd();
        root.post(watch);
        root.post(this::agendarColeta);
        ClienteVeiculo.iniciar(this);
        if("Rádio".equals(page)&&radio!=null)radio.iniciar();
        if("Climatização".equals(page)&&clima!=null)clima.iniciar();
        if("Bluetooth".equals(page)&&bt!=null)bt.iniciar();
        if("Música".equals(page)&&musica!=null)musica.iniciar();
    }
    protected void onPause(){
        SessaoRestauravel.salvarTudo(this);
        if(atual==this)primeiroPlano=false;
        active=false;root.removeCallbacks(osd);osdAgendado=false;root.removeCallbacks(watch);map.stop();map.locator.stop();
        if(radio!=null)radio.parar();
        if(clima!=null)clima.parar();
        if(bt!=null)bt.parar();
        if(musica!=null)musica.parar();
        try{if(disconnect!=null)disconnect.run();}catch(RuntimeException|LinkageError ignored){}
        if(contaGiros!=null)contaGiros.atualizar(-1);
        disconnect=null;hasDoors=false;portasApi=0;tempApi=fanApi="";
        long agora=android.os.SystemClock.uptimeMillis();
        String campoAtual=null;long restante=0;
        if(climaAte>agora&&climaCampo!=null&&avisoClima!=null&&avisoClima.visivel){
            campoAtual=climaCampo;restante=climaAte-agora;
        }
        showDoors();
        esconderClima();
        AvisoFlutuante a=AvisoFlutuante.obter(this);
        a.atualizarPorta(true);
        if(campoAtual!=null)a.mostrarClima(campoAtual,restante);
        super.onPause();
    }
    protected void onDestroy(){
        SessaoRestauravel.cancelarArranque();
        SessaoRestauravel.salvarTudo(this);
        if(temaObs!=null)try{getContentResolver().unregisterContentObserver(temaObs);}catch(Throwable ignored){}
        if(receptorPacotes!=null)try{unregisterReceiver(receptorPacotes);}catch(Throwable ignored){}
        desregistrarConexao();
        if(musica!=null)musica.encerrar();
        sairDescanso();
        if(atual==this){atual=null;primeiroPlano=false;}
        limparFoco();
        AvisoFlutuante.esconderTudo();
        Chime.parar();
        ClienteVeiculo.parar();
        if(scv!=null)scv.restaurar();
        if(radio!=null)radio.parar();if(clima!=null)clima.parar();if(bt!=null)bt.parar();if(musica!=null)musica.parar();map.locator.stop();map.atlas.fechar();super.onDestroy();
    }
    void garantirTeclas(){
        try{
            ContentResolver cr=getContentResolver();
            String atuais=Settings.Secure.getString(cr,"enabled_accessibility_services");
            java.util.LinkedHashSet<String> lista=new java.util.LinkedHashSet<>();
            if(atuais!=null)for(String item:atuais.split(":")){
                item=item.trim();
                if(!item.isEmpty())lista.add(item);
            }
            boolean mudou=false;
            for(String antigo:new String[]{"br.com.painel.auto/.TeclasVolume","br.com.painel.auto/br.com.painel.auto.TeclasVolume"})if(lista.remove(antigo))mudou=true;
            for(ComponentName componente:new ComponentName[]{
                new ComponentName(this,TeclasPainel.class)}){
                String alvo=componente.flattenToShortString();
                String completo=componente.flattenToString();
                boolean presente=false;
                for(String item:lista)if(item.equals(alvo)||item.equals(completo)){presente=true;break;}
                if(!presente){lista.add(alvo);mudou=true;}
            }
            int ativo=Settings.Secure.getInt(cr,"accessibility_enabled",0);
            if(mudou||ativo!=1){
                String texto=android.text.TextUtils.join(":",lista);
                Settings.Secure.putString(cr,"enabled_accessibility_services",texto);
                Settings.Secure.putInt(cr,"accessibility_enabled",1);
                android.util.Log.i(TeclasPainel.TAG,"Acessibilidade habilitada "+texto);
            }
        }catch(Throwable erro){
            android.util.Log.w(TeclasPainel.TAG,"Falha ao habilitar TeclasPainel",erro);
        }
    }

    final List<View> focaveis=new ArrayList<>();
    final IdentityHashMap<View,Drawable> origensFoco=new IdentityHashMap<>();
    View focoAtual;
    String focoLembrete;
    boolean usandoDpad,dpadPendente;
    boolean coletaAgendada;
    final Handler filaTeclas=new Handler(Looper.getMainLooper());

    public boolean dispatchTouchEvent(android.view.MotionEvent ev){
        if(ev!=null&&ev.getActionMasked()==android.view.MotionEvent.ACTION_DOWN)usandoDpad=false;
        return super.dispatchTouchEvent(ev);
    }

    String assinaturaFoco(View v){
        if(v==null)return null;
        CharSequence desc=v.getContentDescription();
        if(desc!=null){
            String s=desc.toString();
            int corte=s.indexOf(" · ");
            if(corte>=0)s=s.substring(0,corte);
            s=s.trim();
            if(!s.isEmpty())return s;
        }
        if(v instanceof TextView){
            CharSequence texto=((TextView)v).getText();
            if(texto!=null){
                String s=texto.toString().trim();
                if(!s.isEmpty())return s;
            }
        }
        return v instanceof ViewGroup?primeiroTexto((ViewGroup)v):null;
    }

    String primeiroTexto(ViewGroup grupo){
        for(int i=0;i<grupo.getChildCount();i++){
            View filho=grupo.getChildAt(i);
            if(filho==null||filho.getVisibility()!=View.VISIBLE)continue;
            if(filho instanceof TextView){
                CharSequence texto=((TextView)filho).getText();
                if(texto!=null){
                    String s=texto.toString().trim();
                    if(!s.isEmpty())return s;
                }
            }else if(filho instanceof ViewGroup){
                String s=primeiroTexto((ViewGroup)filho);
                if(s!=null)return s;
            }
        }
        return null;
    }

    static boolean teclaDPAD(int tecla){
        if(!TeclasPainel.dpad(tecla))return false;
        final Painel p=atual;
        if(p==null||!primeiroPlano||!p.active)return false;
        p.filaTeclas.post(()->{if(p==atual&&primeiroPlano&&p.active)p.navegarDPAD(tecla);});
        return true;
    }

    void agendarColeta(){
        if(coletaAgendada||!active||root==null)return;
        coletaAgendada=true;
        root.postDelayed(()->{coletaAgendada=false;coletarFocaveis();},80);
    }

    void limparFoco(){
        restaurarFoco();
        focaveis.clear();
        origensFoco.clear();
    }

    void restaurarFoco(){
        if(focoAtual==null)return;
        Drawable original=origensFoco.remove(focoAtual);
        try{focoAtual.setForeground(original);}catch(RuntimeException ignored){}
        focoAtual=null;
    }

    void coletarFocaveis(){
        if(!active||root==null||root.getWidth()==0)return;
        List<View> lista=new ArrayList<>();
        coletarCandidatos(root,lista);
        if(focoAtual!=null&&(!focoAtual.isAttachedToWindow()||!lista.contains(focoAtual)))restaurarFoco();
        focaveis.clear();
        focaveis.addAll(lista);
        if(focoLembrete!=null&&!focaveis.isEmpty()){
            if(focoAtual==null){
                for(View c:focaveis){
                    if(focoLembrete.equals(assinaturaFoco(c))){focar(c);break;}
                }
            }
            focoLembrete=null;
        }
        if(usandoDpad&&focoAtual==null&&!focaveis.isEmpty())focar(focaveis.get(0));
    }

    void coletarCandidatos(View v,List<View> saida){
        if(v==null||v.getVisibility()!=View.VISIBLE)return;
        if(v instanceof AdapterView){
            AdapterView<?> av=(AdapterView<?>)v;
            for(int i=0;i<av.getChildCount();i++){
                View item=av.getChildAt(i);
                if(candidato(item))saida.add(item);
            }
            return;
        }
        if(v instanceof ViewGroup){
            ViewGroup grupo=(ViewGroup)v;
            for(int i=0;i<grupo.getChildCount();i++){
                View filho=grupo.getChildAt(i);
                if(filho==null||filho.getVisibility()!=View.VISIBLE)continue;
                if(candidato(filho))saida.add(filho);
                if(filho instanceof ViewGroup)coletarCandidatos(filho,saida);
            }
        }
    }

    boolean candidato(View v){
        if(v==null||v instanceof AdapterView)return false;
        if(v.getVisibility()!=View.VISIBLE||!v.isShown())return false;
        if(v.getWidth()<=0||v.getHeight()<=0||!v.isEnabled())return false;
        if(v.isClickable()||v.hasOnClickListeners())return true;
        return v.getParent() instanceof AdapterView;
    }

    void focar(View v){
        if(v==null||v==focoAtual)return;
        restaurarFoco();
        focoAtual=v;
        origensFoco.put(v,v.getForeground());
        GradientDrawable destaque=new GradientDrawable();
        destaque.setCornerRadius(u(12));
        destaque.setColor(Tema.comAlfa(tema.primaryGlow,0x24));
        destaque.setStroke(Math.max(2,u(3)),tema.primaryGlow);
        v.setForeground(destaque);
        try{
            if(v.getParent() instanceof AdapterView){
                AdapterView<?> av=(AdapterView<?>)v.getParent();
                int pos=av.getPositionForView(v);
                if(pos>=0&&av instanceof AbsListView)((AbsListView)av).smoothScrollToPosition(pos);
            }
            v.requestRectangleOnScreen(new Rect(0,0,Math.max(1,v.getWidth()),Math.max(1,v.getHeight())),true);
        }catch(RuntimeException ignored){}
    }

    void acionarFoco(View v){
        if(v==null)return;
        try{
            ViewParent pai=v.getParent();
            if(pai instanceof AdapterView){
                AdapterView<?> av=(AdapterView<?>)pai;
                int pos=av.getPositionForView(v);
                if(pos>=0){av.performItemClick(v,pos,av.getItemIdAtPosition(pos));return;}
            }
            v.performClick();
        }catch(RuntimeException e){
            android.util.Log.w(TeclasPainel.TAG,"Falha ao acionar foco",e);
        }
    }

    void navegarDPAD(int tecla){navegarDPAD(tecla,true);}

    void navegarDPAD(int tecla,boolean podeReagendar){
        if(!active)return;
        usandoDpad=true;
        android.util.Log.i(TeclasPainel.TAG,"DPAD "+tecla+" foco="+(focoAtual!=null));
        if(focaveis.isEmpty()||focoAtual==null||!focoAtual.isAttachedToWindow()||!focaveis.contains(focoAtual)){
            if(focoAtual!=null&&(!focoAtual.isAttachedToWindow()||!focaveis.contains(focoAtual)))restaurarFoco();
            coletarFocaveis();
        }
        if(focaveis.isEmpty()){
            if(podeReagendar&&!dpadPendente&&root!=null){
                dpadPendente=true;
                root.postDelayed(()->{
                    dpadPendente=false;
                    if(active&&primeiroPlano)navegarDPAD(tecla,false);
                },40);
            }
            return;
        }
        if(tecla==KeyEvent.KEYCODE_DPAD_CENTER){
            if(focoAtual==null)focar(focaveis.get(0));
            else acionarFoco(focoAtual);
            return;
        }
        if(focoAtual==null){focar(focaveis.get(0));return;}
        ViewGroup container=containerDe(focoAtual);
        if(container!=null&&(tecla==KeyEvent.KEYCODE_DPAD_UP||tecla==KeyEvent.KEYCODE_DPAD_DOWN)){
            View dentro=proximoFoco(focoAtual,tecla,container);
            if(dentro!=null){focar(dentro);return;}
            if(container instanceof AdapterView){
                AdapterView<?> av=(AdapterView<?>)container;
                int pos=av.getPositionForView(focoAtual);
                int alvo=pos+(tecla==KeyEvent.KEYCODE_DPAD_DOWN?1:-1);
                if(pos>=0&&alvo>=0&&alvo<av.getCount()&&av instanceof AbsListView){
                    ((AbsListView)av).setSelection(alvo);
                    final AdapterView<?> lista=av;final int indice=alvo;
                    root.postDelayed(()->{
                        if(!active||focoAtual==null)return;
                        View item=lista.getChildAt(indice-lista.getFirstVisiblePosition());
                        if(item!=null&&item.isAttachedToWindow())focar(item);
                    },80);
                    return;
                }
            }
        }
        View proximo=proximoFoco(focoAtual,tecla,null);
        if(proximo!=null)focar(proximo);
    }

    ViewGroup containerDe(View v){
        if(v==null)return null;
        ViewParent pai=v.getParent();
        while(pai instanceof View){
            if(pai instanceof AbsListView||pai instanceof ScrollView)return (ViewGroup)pai;
            pai=((View)pai).getParent();
        }
        return null;
    }

    View proximoFoco(View atual,int tecla){return proximoFoco(atual,tecla,null);}

    View proximoFoco(View atual,int tecla,ViewGroup limite){
        int[] la=new int[2];
        atual.getLocationOnScreen(la);
        Rect ra=new Rect(la[0],la[1],la[0]+atual.getWidth(),la[1]+atual.getHeight());
        float ax=ra.exactCenterX(),ay=ra.exactCenterY();
        View melhor=null;
        double melhorNota=Double.MAX_VALUE;
        for(View c:focaveis){
            if(c==atual||c==null||!c.isAttachedToWindow())continue;
            if(limite!=null&&containerDe(c)!=limite)continue;
            int[] lc=new int[2];
            c.getLocationOnScreen(lc);
            Rect rc=new Rect(lc[0],lc[1],lc[0]+c.getWidth(),lc[1]+c.getHeight());
            float cx=rc.exactCenterX(),cy=rc.exactCenterY();
            float dx=cx-ax,dy=cy-ay,principal,perpendicular;
            switch(tecla){
                case KeyEvent.KEYCODE_DPAD_UP:
                    if(dy>=-1)continue;
                    principal=-dy;
                    perpendicular=rc.right>ra.left&&rc.left<ra.right?0:Math.abs(dx);
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if(dy<=1)continue;
                    principal=dy;
                    perpendicular=rc.right>ra.left&&rc.left<ra.right?0:Math.abs(dx);
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if(dx>=-1)continue;
                    principal=-dx;
                    perpendicular=rc.bottom>ra.top&&rc.top<ra.bottom?0:Math.abs(dy);
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if(dx<=1)continue;
                    principal=dx;
                    perpendicular=rc.bottom>ra.top&&rc.top<ra.bottom?0:Math.abs(dy);
                    break;
                default:continue;
            }
            double nota=principal+perpendicular*4.0;
            if(nota<melhorNota){melhorNota=nota;melhor=c;}
        }
        return melhor;
    }

    int mascaraPortas(){return active?(ClienteVeiculo.conectado?ClienteVeiculo.portas:hasDoors?portasApi:0):0;}
    void showDoors(){
        try{renderizarPortas();}finally{AvisosFord.alinhar();}
    }
    private void renderizarPortas(){
        if(descanso!=null){mostradas=0;return;}
        int mask=mascaraPortas();
        if(mask!=0)agendarOsd();
        if("Veículo".equals(page))mask=0; // A coluna lateral já mostra os avisos.
        if(mask==mostradas&&(mask==0||doors!=null&&doors.getParent()==root))return;
        if(doors!=null)root.removeView(doors);
        mostradas=mask;
        if(mask==0||scale==0)return;
        doors=label(AvisoPorta.titulo(mask),22,ink);
        doors.setTypeface(Typeface.DEFAULT_BOLD);
        doors.setPadding(u(14),0,u(18),0);
        Drawable car=new Silhueta(mask);car.setBounds(0,0,u(76),u(91));
        doors.setCompoundDrawables(car,null,null,null);
        GradientDrawable card=tema.caixa(tile,0xffdc3c42,u(3));
        doors.setBackground(card);
        place(doors,844,87,414,116,0);
    }
    AvisoClima avisoClima;
    long climaAte;
    String climaCampo;
    final Runnable ocultarClima=new Runnable(){
        public void run(){
            climaAte=0;
            if(avisoClima!=null)avisoClima.esconder();
        }
    };
    void esconderClima(){
        climaAte=0;
        root.removeCallbacks(ocultarClima);
        if(avisoClima!=null)avisoClima.esconder();
    }
    boolean anexarClima(){
        if(avisoClima==null)avisoClima=new AvisoClima(this);
        if(avisoClima.faixa.getParent()==root){
            root.bringChildToFront(avisoClima.faixa);
            return false;
        }
        if(avisoClima.faixa.getParent() instanceof ViewGroup)
            ((ViewGroup)avisoClima.faixa.getParent()).removeView(avisoClima.faixa);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(u(AvisoClima.LARGURA),u(AvisoClima.ALTURA),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=u(112);
        root.addView(avisoClima.faixa,lp);
        return true;
    }
    void showClima(String campo){
        if(!active||scale==0)return;
        if(descanso!=null){esconderClima();return;}
        if("Climatização".equals(page)||!ClienteVeiculo.conectado){esconderClima();return;}
        if(avisoClima==null)avisoClima=new AvisoClima(this);
        if(!avisoClima.temDados()){esconderClima();return;}
        agendarOsd();
        climaCampo=campo;
        climaAte=android.os.SystemClock.uptimeMillis()+3000;
        root.removeCallbacks(ocultarClima);
        boolean anexou=anexarClima();
        avisoClima.mostrar(tema,campo,anexou);
        root.postDelayed(ocultarClima,3000);
    }
    boolean osdAgendado;
    void agendarOsd(){
        if(osdAgendado||!active||root==null)return;
        osdAgendado=root.post(osd);
    }
    final Runnable osd=new Runnable(){
        public void run(){
            if(!active){osdAgendado=false;return;}
            // showDoors também chama agendarOsd. Manter a reserva durante o
            // desenho evita enfileirar uma chamada imediata por porta aberta.
            showDoors();refreshAir();
            osdAgendado=descanso==null
                &&(mascaraPortas()!=0||(avisoClima!=null&&avisoClima.visivel))
                &&root.postDelayed(this,180);
        }
    };
    final Runnable watch=new Runnable(){
        public void run(){
            if(!active)return;

            if(descanso==null&&!page.isEmpty()&&currentNight()!=night)redraw();
            if("Veículo".equals(page))refreshVeiculo();
            if(estado!=null)estado.update();
            map.locator.tick();prefsUI.tick();map.update();root.postDelayed(this,800);
        }
    };
    ClimaTela clima;
    void clima(){
        if(clima==null)clima=new ClimaTela(this);
        clima.mostrar();
        clima.iniciar();
    }
    static final int[] PORTAS_BITS={1,2,4,8,32};
    static final String[] PORTAS_NOMES={"Motorista","Passageiro","Traseira esquerda","Traseira direita","Porta-malas"};
    TextView vExterior,vViagem,vViagemSub,vHodometro,vManutencao,vManutencaoSub;
    ContaGiros contaGiros;
    static final String MOTOR="android.car.permission.CAR_ENGINE_DETAILED_3P";
    TextView resumoPortas,resumoClima,resumoClimaSub;
    ImageView silhuetaResumo;
    void veiculo(){
        palette();begin("Veículo");barra();
        cardTitle("Meu Fiesta",36,88,500);
        place(new FotoVeiculo(this),322,131,534,274,0);
        speed=label("—",180,ink);
        speed.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));
        speed.setIncludeFontPadding(false);
        speed.setSingleLine(true);
        speed.setGravity(Gravity.CENTER);
        speed.setTextScaleX(.78f);
        place(speed,20,146,306,210,0);
        TextView unidade=label("km/h",26,tema.inkSoft);
        unidade.setGravity(Gravity.CENTER);
        unidade.setTypeface(Typeface.DEFAULT_BOLD);
        place(unidade,20,348,306,42,0);
        contaGiros=new ContaGiros(this);
        map.update();
        place(contaGiros,34,410,800,64,0);
        if(pm.hasSystemFeature("android.hardware.type.automotive")&&checkSelfPermission(MOTOR)!=PackageManager.PERMISSION_GRANTED){
            try{
                pm.getPermissionInfo(MOTOR,0);
                contaGiros.setOnClickListener(v->{
                    if(checkSelfPermission(MOTOR)!=PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{MOTOR},93);
                });
            }catch(PackageManager.NameNotFoundException ignored){}
        }
        place(new View(this),12,496,844,100,tile);
        statArea(12,280,"Viagem · toque para zerar",this::confirmarZerarViagem);
        statArea(293,280,"Hodômetro · abrir manutenção",()->Manutencao.abrirDialogo(this,this::refreshVeiculo));
        statArea(574,282,"Manutenção · abrir ajustes",()->Manutencao.abrirDialogo(this,this::refreshVeiculo));
        place(new View(this),292,512,1,68,tema.divider);
        place(new View(this),573,512,1,68,tema.divider);
        statTitulo("VIAGEM",32,248);
        statTitulo("HODÔMETRO",313,248);
        statTitulo("MANUTENÇÃO",594,250);
        vViagem=statValor("—",32,248,23);
        vViagemSub=statSub("Viagem atual",32,248);
        vHodometro=statValor("—",313,248,26);
        statSub("Total do veículo",313,248);
        vManutencao=statValor("—",594,250,23);
        vManutencaoSub=statSub("Toque para ajustar",594,250);
        place(new View(this),864,128,1,468,tema.divider);
        place(new View(this),884,279,364,1,tema.divider);
        place(new View(this),884,439,364,1,tema.divider);
        silhuetaResumo=new ImageView(this);
        silhuetaResumo.setContentDescription("Mapa de portas");
        place(silhuetaResumo,880,161,64,80,0);
        cardTitle("Portas",960,145,295);
        resumoPortas=label("—",23,ink);
        resumoPortas.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        resumoPortas.setMaxLines(2);
        place(resumoPortas,960,184,295,76,0);
        iconeResumo("Ventilação",331);
        cardTitle("Climatização",960,287,295);
        resumoClima=label("—",42,ink);
        resumoClima.setTypeface(Typeface.DEFAULT_BOLD);
        resumoClima.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(resumoClima,960,326,295,57,0);
        resumoClimaSub=label("",18,tema.inkSoft);
        resumoClimaSub.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(resumoClimaSub,960,383,295,46,0);
        iconeResumo("Termômetro",490);
        cardTitle("Temperatura externa",960,460,295);
        vExterior=label("—",46,ink);
        vExterior.setTypeface(Typeface.DEFAULT_BOLD);
        vExterior.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(vExterior,960,501,295,68,0);
        dock();
        refreshVeiculo();
    }
    void iconeResumo(String nome,int y){
        ImageView icone=new ImageView(this);
        icone.setImageDrawable(new Emblema(nome,tema.inkSoft));
        place(icone,885,y,54,54,0);
    }
    View statArea(int x,int w,String desc,Runnable acao){
        View v=new View(this);
        v.setClickable(true);
        v.setFocusable(true);
        v.setContentDescription(desc);
        tema.toque(v);
        v.setOnClickListener(a->acao.run());
        place(v,x,496,w,100,0);
        return v;
    }
    void confirmarZerarViagem(){
        new android.app.AlertDialog.Builder(this)
            .setMessage("Zerar viagem atual?")
            .setPositiveButton("Zerar",(d,i)->{
                viagem.zerar(android.os.SystemClock.elapsedRealtime());
                refreshVeiculo();
            })
            .setNegativeButton("Cancelar",null)
            .show();
    }
    void statTitulo(String s,int x,int w){
        TextView t=label(s.toUpperCase(Locale.ROOT),16,tema.inkMuted);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        place(t,x,504,w,22,0);
    }
    TextView statValor(String s,int x,int w,int size){
        TextView t=label(s,size,ink);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        place(t,x,528,w,34,0);
        return t;
    }
    TextView statSub(String s,int x,int w){
        TextView t=label(s,16,tema.inkMuted);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        place(t,x,564,w,24,0);
        return t;
    }
    void cardTitle(String s,int x,int y,int w){
        TextView t=label(s,22,ink);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(t,x,y,w,40,0);
    }
    static void textoSeMudou(TextView t,String s){if(t!=null&&s!=null&&!s.contentEquals(t.getText()))t.setText(s);}
    static void corSeMudou(TextView t,int cor){if(t!=null&&t.getCurrentTextColor()!=cor)t.setTextColor(cor);}
    TextView resumoVista;
    int resumoMask=-1;
    boolean resumoConectado;
    void refreshVeiculo(){
        verificarManutencao();
        if(!"Veículo".equals(page)||contaGiros==null)return;
        contaGiros.expirar();
        boolean cv=ClienteVeiculo.conectado;
        int mask=ClienteVeiculo.portas;
        if(!cv)mask=hasDoors?portasApi:0;
        if(resumoPortas!=resumoVista){resumoVista=resumoPortas;resumoMask=-1;}
        if(mask!=resumoMask||resumoConectado!=(cv||hasDoors)){
            resumoConectado=cv||hasDoors;
            resumoMask=mask;
            if(silhuetaResumo!=null)silhuetaResumo.setImageDrawable(new Silhueta(mask));
            StringBuilder nomes=new StringBuilder();
            for(int i=0;i<5;i++)if((mask&PORTAS_BITS[i])!=0){
                if(nomes.length()>0)nomes.append(", ");
                nomes.append(PORTAS_NOMES[i]);
            }
            if((mask&AvisoPorta.GENERICA)!=0)nomes.append(nomes.length()==0?"Porta aberta":", outra porta");
            textoSeMudou(resumoPortas,!cv&&!hasDoors?"Sem conexão":nomes.length()==0?"Sem aviso de abertura":mask==1?"Motorista · Aberta":
                Integer.bitCount(mask)>2?Integer.bitCount(mask)+" aberturas":nomes.toString());
            corSeMudou(resumoPortas,mask!=0?tema.danger:!cv&&!hasDoors?tema.inkMuted:ink);
        }
        String temp=ClienteVeiculo.temp;
        textoSeMudou(resumoClima,!cv?"—":!ClienteVeiculo.ligado?"Desligada":temp.isEmpty()?"—":temp);
        corSeMudou(resumoClima,!cv?tema.inkMuted:ink);
        textoSeMudou(resumoClimaSub,!cv?"Sem conexão com o veículo":!ClienteVeiculo.ligado?"Desligada":
            (ClienteVeiculo.auto?"AUTO":"vent "+(ClienteVeiculo.fan.isEmpty()?"—":ClienteVeiculo.fan))+" · "+(ClienteVeiculo.ac?"A/C ligado":"A/C desligado"));
        String fora=ClienteVeiculo.exterior;
        textoSeMudou(vExterior,!cv||fora.isEmpty()?"—":fora);
        corSeMudou(vExterior,!cv||fora.isEmpty()?tema.inkMuted:ink);
        long agora=android.os.SystemClock.elapsedRealtime();
        textoSeMudou(vViagem,viagem.resumoPrincipal(agora));
        textoSeMudou(vViagemSub,viagem.resumoSecundario(agora));
        textoSeMudou(vHodometro,cv?ClienteVeiculo.hodometro:"—");
        Manutencao.Resumo m=Manutencao.resumir(prefs(),ClienteVeiculo.hodometroKm);
        textoSeMudou(vManutencao,m.curto);
        int corManut=m.nivel==2?tema.danger:m.nivel==1?tema.warm:m.nivel==0?tema.ice:tema.inkSoft;
        corSeMudou(vManutencao,corManut);
        textoSeMudou(vManutencaoSub,"Toque para ajustar");
    }
    RadioTela radio;
    void radio(){
        if(radio==null)radio=new RadioTela(this);
        radio.mostrar();
        radio.iniciar();
    }
    BluetoothTela bt;
    void bluetooth(){
        if(bt==null)bt=new BluetoothTela(this);
        bt.mostrar();
        bt.iniciar();
    }
    TelefoneTela tel;
    void contatos(){if(tel==null)tel=new TelefoneTela(this);tel.contatos();}
    void recentes(){if(tel==null)tel=new TelefoneTela(this);tel.recentes();}
    MusicaTela musica;
    void musica(){
        if(musica==null)musica=new MusicaTela(this);
        musica.mostrar();
        musica.iniciar();
    }
    View descanso;
    final Handler descansoHandler=new Handler(Looper.getMainLooper());
    final Runnable descansoAcao=new Runnable(){
        public void run(){sairDescanso();}
    };
    void descanso(){
        if(descanso!=null||scale==0)return;
        final FrameLayout overlay=new FrameLayout(this);
        overlay.setBackgroundColor(Color.BLACK);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setFocusableInTouchMode(true);
        LinearLayout centro=new LinearLayout(this);
        centro.setOrientation(LinearLayout.VERTICAL);
        centro.setGravity(Gravity.CENTER_HORIZONTAL);
        TextClock relogio=new TextClock(this);
        relogio.setFormat24Hour("HH:mm");
        relogio.setFormat12Hour("HH:mm");
        relogio.setTextColor(Color.WHITE);
        relogio.setTextSize(0,u(180));
        relogio.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        relogio.setGravity(Gravity.CENTER);
        centro.addView(relogio,new LinearLayout.LayoutParams(-2,-2));
        TextClock data=new TextClock(this);
        data.setFormat24Hour("EEEE, dd 'de' MMMM");
        data.setFormat12Hour("EEEE, dd 'de' MMMM");
        data.setTextColor(0xff9fb4cc);
        data.setTextSize(0,u(30));
        data.setGravity(Gravity.CENTER);
        centro.addView(data,new LinearLayout.LayoutParams(-2,-2));
        overlay.addView(centro,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        TextView dica=label("Segure para sair",20,0xff6f8299);
        dica.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams dlp=new FrameLayout.LayoutParams(-1,u(40),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dlp.bottomMargin=u(40);
        overlay.addView(dica,dlp);
        overlay.setOnTouchListener((v,e)->{
            int acao=e.getActionMasked();
            if(acao==MotionEvent.ACTION_DOWN){
                descansoHandler.removeCallbacks(descansoAcao);
                descansoHandler.postDelayed(descansoAcao,1200);
            }else if(acao==MotionEvent.ACTION_UP||acao==MotionEvent.ACTION_CANCEL){
                descansoHandler.removeCallbacks(descansoAcao);
            }
            return true;
        });
        descanso=overlay;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mostradas=0;
        if(doors!=null&&doors.getParent()==root)root.removeView(doors);
        AvisosFord.alinhar();
        if(avisoClima!=null)avisoClima.esconder();
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.bringToFront();
        overlay.requestFocus();
    }
    void sairDescanso(){
        descansoHandler.removeCallbacks(descansoAcao);
        if(descanso!=null){
            if(descanso.getParent()==root)root.removeView(descanso);
            descanso=null;
        }
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        restaurarFoco();agendarOsd();
    }
    protected void onStart(){super.onStart();vehicle.listen(true);}
    protected void onStop(){vehicle.listen(false);super.onStop();}
    protected void onSaveInstanceState(Bundle b){vehicle.save(b);super.onSaveInstanceState(b);}
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==9101&&result==RESULT_OK&&data!=null&&data.getData()!=null){prefsUI.bootLogoImagem(data.getData());return;}
        vehicle.result(request,result);
    }
}
