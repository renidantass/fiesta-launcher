package br.com.painel.auto;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

final class Ajustes {
    final Painel p;
    final String[] sections={"Aparência","Atalhos","Localização","Sistema"};
    final String[] icons={"Tema","Aplicativos","Mapas","Ajustes"};
    final String[] keys={"Bluetooth","Música","Telefone","Recentes","Contatos","CarPlay","Android Auto","Spotify","Mapas"};
    int section,muted,accent,divider;
    String picking;
    boolean launchAfter,returnHome,detail;
    TextView gps;
    Ajustes(Painel p){this.p=p;}
    int u(int x){return p.u(x);}
    void show(int tab){
        picking=null;detail=false;section=tab;returnHome=false;render();
    }
    void choose(String key,boolean open){
        returnHome=!"Ajustes".equals(p.page);
        section="Navegação".equals(key)?2:1;
        detail=false;picking=key;launchAfter=open;render();
    }
    void back(){
        if(returnHome){returnHome=false;picking=null;detail=false;p.home();return;}
        if(picking!=null||detail){show(section);return;}
        p.home();
    }
    TextView text(String s,int x,int y,int w,int h,int size,int color){
        TextView t=p.label(s,size,color);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        p.place(t,x,y,w,h,0);return t;
    }
    void line(int x,int y,int width){
        View v=new View(p);v.setBackgroundColor(divider);p.place(v,x,y,width,1,0);
    }
    void render(){
        p.begin("Ajustes");p.barra();gps=null;
        muted=p.tema.inkSoft;
        accent=p.tema.ice;
        divider=p.tema.divider;

        View rail=new View(p);rail.setBackgroundColor(p.tema.bar);p.place(rail,0,72,310,548,0);
        View railLine=new View(p);railLine.setBackgroundColor(divider);p.place(railLine,310,72,1,548,0);
        text("Ajustes",30,86,244,48,30,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        for(int i=0;i<sections.length;i++){
            int index=i;boolean selected=i==section;
            TextView t=p.button(sections[i],16,150+96*i,278,84,selected?p.blue:0,()->show(index));
            t.setTextSize(0,u(22));
            if(!selected)t.setTextColor(p.tema.inkSoft);
            p.leading(t,icons[i],30,18);
        }
        String heading=picking!=null?picking:detail?"Sinal do GPS":sections[section];
        if(picking!=null||detail){
            TextView backBtn=p.button("Voltar",348,88,144,48,p.tema.btn,this::back);
            backBtn.setTextSize(0,u(20));
            Drawable chev=new Emblema("ChevronEsq",p.ink);
            chev.setBounds(0,0,u(22),u(22));
            backBtn.setCompoundDrawables(chev,null,null,null);
            backBtn.setCompoundDrawablePadding(u(6));
            backBtn.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            backBtn.setPadding(u(20),0,u(12),0);
        }
        text(heading,picking!=null||detail?508:348,88,picking!=null||detail?736:580,48,28,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        line(348,146,896);
        if(picking!=null)picker();
        else switch(section){
            case 0:appearance();break;
            case 1:shortcuts();break;
            case 2:location();break;
            case 3:system();break;
        }
        p.dock();
    }
    void appearance(){
        if(BootLogo.disponivel()){
            TextView b=p.button("Imagem de abertura",964,90,280,44,p.tema.btn,()->abrirBootLogo());
            b.setTextSize(0,u(18));
        }
        String[] modes={"Dia","Noite","Automático","Sistema"};
        int mode=p.mode();
        for(int i=0;i<4;i++){
            final int index=i;int x=348+i*227;
            boolean selected=mode==i;
            int bw=Math.max(1,u(selected?2:1));
            LinearLayout panel=new LinearLayout(p);panel.setOrientation(LinearLayout.VERTICAL);
            panel.setGravity(Gravity.CENTER);
            panel.setPadding(bw,bw,bw,bw);
            GradientDrawable bg=p.tema.caixa(p.tile,selected?accent:p.tema.border,bw);
            panel.setBackground(bg);p.tema.toque(panel);
            panel.addView(new Preview(p,i),new LinearLayout.LayoutParams(-1,u(112)-bw));
            View sep=new View(p);sep.setBackgroundColor(divider);
            panel.addView(sep,new LinearLayout.LayoutParams(-1,Math.max(1,u(1))));
            LinearLayout caption=new LinearLayout(p);
            caption.setOrientation(LinearLayout.HORIZONTAL);caption.setGravity(Gravity.CENTER);
            if(selected){
                ImageView check=new ImageView(p);
                check.setImageDrawable(new Emblema("Check",accent));
                caption.addView(check,u(20),u(20));
            }
            TextView name=p.label(modes[i],20,selected?accent:p.ink);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            if(selected)name.setPadding(u(8),0,0,0);
            caption.addView(name,new LinearLayout.LayoutParams(-2,-2));
            panel.addView(caption,new LinearLayout.LayoutParams(-1,0,1f));
            panel.setSelected(selected);
            panel.setFocusable(true);
            panel.setOnClickListener(v->{
                p.prefs().edit().putInt("themeMode",index).apply();p.palette();render();
            });
            p.place(panel,x,160,214,168,0);
        }
        String[] hints={"A tela fica clara e sincroniza o Android Auto/CarPlay.","A tela fica escura e sincroniza o Android Auto/CarPlay.","Segue o pôr-do-sol pelo GPS; sem sinal, 18h–6h.","Segue o sistema; o tema do Android Auto não é comandado."};
        text(hints[mode],348,336,896,28,18,muted);
        boolean motion=p.prefs().getBoolean("motion",true);
        int luz=luz();
        int y=372;
        interruptorH(y,72,"Animações","Transições de tela e indicadores do painel",motion,()->{
            p.prefs().edit().putBoolean("motion",!motion).apply();render();
        });y+=80;
        if(luz>=0){interruptorH(y,72,"Iluminação das teclas","Luz das teclas físicas da central",luz==1,()->{
            if(gravarLuz(1-luz))render();
            else Toast.makeText(p,"Não foi possível alterar a iluminação das teclas",Toast.LENGTH_SHORT).show();
        });y+=80;}
        boolean sync=p.prefs().getBoolean("syncTema",true);
        interruptorH(y,72,"Sincronizar Android Auto","Aplica ao Android Auto/CarPlay o tema escolhido aqui",sync,()->{
            p.prefs().edit().putBoolean("syncTema",!sync).apply();p.palette();render();
        });
    }
    void interruptorControle(int y,int h,boolean ativo){
        String estado=ativo?"Sim":"Não";
        TextView st=text(estado,1030,y,100,h,18,ativo?accent:p.tema.inkMuted);
        st.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        st.setTypeface(ativo?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
        View track=new View(p);
        track.setBackground(ativo?p.tema.caixa(p.blue,p.blue,1):p.tema.caixa(p.tema.track,p.tema.border,1));
        p.place(track,1146,y+(h-38)/2,74,38,0);
        View thumb=new View(p);thumb.setBackgroundColor(ativo?Color.WHITE:p.tema.inkSoft);
        p.place(thumb,ativo?1187:1151,y+(h-28)/2,28,28,0);
    }
    void interruptor(int y,String titulo,String descricao,boolean ativo,Runnable acao){
        String estado=ativo?"Sim":"Não";
        TextView botao=row(y,titulo,descricao,acao,false);
        botao.setContentDescription(titulo+" · "+estado);
        interruptorControle(y,104,ativo);
    }
    TextView rowH(int y,int h,String title,String desc,Runnable action){
        TextView btn=p.button("",348,y,896,h,p.tile,action);
        btn.setContentDescription(title+" · "+desc);
        text(title,376,y+10,638,28,20,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        text(desc,376,y+38,638,24,17,p.tema.inkMuted);
        return btn;
    }
    void interruptorH(int y,int h,String titulo,String descricao,boolean ativo,Runnable acao){
        String estado=ativo?"Sim":"Não";
        TextView botao=rowH(y,h,titulo,descricao,acao);
        botao.setContentDescription(titulo+" · "+estado);
        interruptorControle(y,h,ativo);
    }
    TextView row(int y,String title,String desc,Runnable action,boolean arrow){
        TextView btn=p.button("",348,y,896,104,p.tile,action);
        btn.setContentDescription(title+" · "+desc);
        text(title,376,y+12,arrow?780:638,42,24,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        text(desc,376,y+54,arrow?780:638,36,19,arrow?muted:p.tema.inkMuted);
        if(arrow){
            ImageView chev=new ImageView(p);
            chev.setImageDrawable(new Emblema("ChevronDir",accent));
            p.place(chev,1200,y+(104-24)/2,24,24,0);
        }
        return btn;
    }
    void row(int slot,String title,String desc,Runnable action){row(160+slot*112,title,desc,action,true);}
    String assigned(String key){
        String value=p.prefs().getString(p.binding(key),null);
        if(value==null)return "Padrão";
        try{return p.pm.getActivityInfo(ComponentName.unflattenFromString(value),0).loadLabel(p.pm).toString();}
        catch(Exception e){return "Escolher app";}
    }
    void shortcuts(){
        for(int i=0;i<keys.length;i++){
            String key=keys[i];int x=348+i%3*304,y=160+i/3*112;
            TextView btn=p.button("",x,y,288,104,p.tile,()->choose(key,false));
            String current=assigned(key);
            btn.setContentDescription(key+" · "+current);
            ImageView image=new ImageView(p);image.setImageDrawable(new Emblema(key,accent));
            p.place(image,x+18,y+33,38,38,0);
            text(key,x+72,y+12,204,41,22,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
            text(current,x+72,y+52,204,37,18,muted);
        }
        if(p.vehicle.current()>0||!p.vehicle.disponiveis().isEmpty())
            row(3,"Widget da tela inicial","Escolher um widget ou restaurar os atalhos",p.vehicle::menu);
    }
    void picker(){
        String key=picking;
        List<ResolveInfo> apps=p.apps();
        for(int i=apps.size()-1;i>=0;i--)if(p.getPackageName().equals(apps.get(i).activityInfo.packageName))apps.remove(i);
        String current=assigned(key);
        text("App atual  ·  "+current,348,160,600,56,21,muted);
        p.button("Restaurar padrão",964,160,280,56,p.tema.btn,()->{
            p.prefs().edit().remove(p.binding(key)).apply();back();
        });
        ListView list=new ListView(p);list.setBackground(p.tema.caixa(p.tile,p.tema.border,1));list.setClipToOutline(true);
        list.setDivider(new ColorDrawable(divider));list.setDividerHeight(1);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return apps.size();}
            public ResolveInfo getItem(int index){return apps.get(index);}
            public long getItemId(int index){return index;}
            public View getView(int index,View recycled,ViewGroup parent){
                ResolveInfo app=getItem(index);
                TextView v=recycled==null?p.label("",22,p.ink):(TextView)recycled;
                v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
                v.setPadding(u(24),0,u(20),0);v.setHeight(u(81));
                v.setText(app.loadLabel(p.pm));
                Drawable icon=app.loadIcon(p.pm);icon.setBounds(0,0,u(48),u(48));
                v.setCompoundDrawables(icon,null,null,null);v.setCompoundDrawablePadding(u(21));return v;
            }
        });
        list.setOnItemClickListener((parent,v,index,id)->{
            ResolveInfo app=apps.get(index);
            ComponentName c=new ComponentName(app.activityInfo.packageName,app.activityInfo.name);
            p.prefs().edit().putString(p.binding(key),c.flattenToString()).apply();
            back();if(launchAfter)p.launch(app);
        });
        p.place(list,348,228,896,376,0);
    }
    void location(){
        if(detail){
            gps=p.label(p.map.locator.report(),21,p.ink);gps.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            gps.setPadding(u(28),0,u(20),0);gps.setLineSpacing(u(4),1);p.place(gps,348,160,896,344,p.tile);
            p.button("Tentar novamente",348,516,896,88,p.tema.btn,()->{
                p.map.atlas.error="";p.map.locator.stop();p.map.locator.start();tick();
            });
            return;
        }
        row(0,"Sinal do GPS","Ver satélites e tempo desde a última posição",()->{detail=true;render();});
        row(1,"Localização da central","Configurar o GPS no Android",()->p.open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        row(2,"Permissões do Fiesta",p.map.precise()?"Localização precisa":p.map.allowed()?"Localização aproximada":"Localização desativada",
            ()->p.open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+p.getPackageName()))));
        row(3,"App de navegação",assigned("Navegação"),()->choose("Navegação",false));
    }
    void tick(){if(gps!=null&&"Ajustes".equals(p.page))gps.setText(p.map.locator.report());}
    static final android.net.Uri GLOBAL=android.net.Uri.parse("content://isettings/global");
    static final String LUZ="colorful_light_enabled";
    int luz(){
        try(android.database.Cursor c=p.getContentResolver().query(GLOBAL,new String[]{"value"},"name=?",new String[]{LUZ},null)){
            if(c!=null&&c.moveToFirst())return "0".equals(c.getString(0))?0:1;
        }catch(RuntimeException e){}
        return -1;
    }
    boolean gravarLuz(int valor){
        try{
            ContentValues values=new ContentValues();
            values.put("name",LUZ);values.put("value",String.valueOf(valor));
            android.net.Uri uri=p.getContentResolver().insert(GLOBAL,values);
            return uri!=null&&luz()==valor;
        }catch(RuntimeException e){return false;}
    }
    void linha(int slot,String title,String desc,Runnable action){
        int y=160+slot*74,x=348,w=896,h=68;
        TextView btn=p.button("",x,y,w,h,p.tile,action);
        btn.setContentDescription(title+" · "+desc);
        text(title,x+28,y+8,780,28,21,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        text(desc,x+28,y+36,780,24,17,muted);
        ImageView chev=new ImageView(p);
        chev.setImageDrawable(new Emblema("ChevronDir",accent));
        p.place(chev,1200,y+(h-24)/2,24,24,0);
    }
    void linhaValor(int slot,String title,String desc,String valor,boolean ativo,Runnable action){
        int y=160+slot*74,x=348,w=896,h=68;
        TextView btn=p.button("",x,y,w,h,p.tile,action);
        btn.setContentDescription(title+" · "+valor);
        text(title,x+28,y+8,656,28,21,p.ink).setTypeface(Typeface.DEFAULT_BOLD);
        text(desc,x+28,y+36,656,24,17,muted);
        TextView st=text(valor,1046,y,170,h,20,ativo?accent:p.tema.inkMuted);
        st.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        st.setTypeface(ativo?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
    }
    void system(){
        linha(0,"Configurações do Android","Rede, Bluetooth e preferências da central",()->p.open(new Intent(Settings.ACTION_SETTINGS)));
        linha(1,"Tela inicial padrão","Escolher o launcher da central",()->p.open(new Intent(Settings.ACTION_HOME_SETTINGS)));
        linha(2,"Exportar backup","Salvar as preferências em Downloads",()->Backup.exportar(p));
        linha(3,"Restaurar backup","Carregar o backup mais recente de Downloads",()->{
            if(p.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE")!=PackageManager.PERMISSION_GRANTED){
                p.requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"},3);
                return;
            }
            if(Backup.importar(p)){p.palette();p.home();}
        });
        linha(4,"Modo descanso","Tela apagada com relógio grande e toque bloqueado",()->p.descanso());
        int rawScv=p.prefs().getInt(VolumeVelocidade.PREF_MODO,VolumeVelocidade.DESLIGADO);
        final int scvModo=rawScv>=0&&rawScv<=2?rawScv:VolumeVelocidade.DESLIGADO;
        linhaValor(5,"Volume pela velocidade","Compensa o ruído da estrada acima de 50 km/h",
            VolumeVelocidade.rotulo(scvModo),scvModo!=VolumeVelocidade.DESLIGADO,()->{
                p.prefs().edit().putInt(VolumeVelocidade.PREF_MODO,(scvModo+1)%3).apply();
                Backup.agendarExportAutomatico(p);
                p.atualizarScv();
                render();
            });
        try{
            String versao=p.pm.getPackageInfo(p.getPackageName(),0).versionName;
            TextView v=text("Fiesta Launcher  "+versao,964,90,280,44,17,muted);
            v.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        }catch(PackageManager.NameNotFoundException ignored){}
    }
    static String mensagemBootLogo(BootLogo.Resultado r){
        if(r.arquivos)return "Imagem aplicada. Reinicie a central para ver a nova logo.";
        return "Não foi possível aplicar a imagem"+(r.erro.isEmpty()?"":": "+r.erro);
    }
    void aplicarBootLogo(final File origem,final AlertDialog dlg){
        new Thread(()->{
            final BootLogo.Resultado r=BootLogo.aplicar(p,origem);
            p.runOnUiThread(()->{
                Toast.makeText(p,mensagemBootLogo(r),Toast.LENGTH_LONG).show();
                if(r.arquivos)dlg.dismiss();
            });
        }).start();
    }
    void escolherImagemBootLogo(){
        try{
            p.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),9101);
        }catch(RuntimeException e){
            Toast.makeText(p,"Nenhum seletor de imagens disponível",Toast.LENGTH_LONG).show();
        }
    }
    void bootLogoImagem(final android.net.Uri uri){
        new Thread(()->{
            String msg;
            try{
                android.util.DisplayMetrics dm=p.getResources().getDisplayMetrics();
                Bitmap bmp=BootLogo.decodificarUri(p,uri);
                if(bmp==null)throw new Exception("decode error");
                Bitmap norm=BootLogo.normalizar(bmp,dm.widthPixels,dm.heightPixels);
                if(norm!=bmp)bmp.recycle();
                File dir=new File(p.getFilesDir(),"bootlogo");
                dir.mkdirs();
                File out=new File(dir,"personalizada.png");
                java.io.FileOutputStream fos=new java.io.FileOutputStream(out);
                norm.compress(Bitmap.CompressFormat.PNG,100,fos);
                fos.flush();fos.getFD().sync();fos.close();
                norm.recycle();
                msg=mensagemBootLogo(BootLogo.aplicar(p,out));
            }catch(Throwable t){msg="Falha ao ler a imagem: "+t;}
            final String m=msg;
            p.runOnUiThread(()->Toast.makeText(p,m,Toast.LENGTH_LONG).show());
        }).start();
    }
    void abrirBootLogo(){
        new Thread(()->{
            ArrayList<File> arquivos=BootLogo.galeria(p);
            String atual=BootLogo.lerAtual();
            p.runOnUiThread(()->{
                if(!p.isFinishing()&&!p.isDestroyed()&&"Ajustes".equals(p.page))
                    mostrarGaleria(arquivos,atual);
            });
        }).start();
    }
    void mostrarGaleria(ArrayList<File> arquivos,String atual){
        LinearLayout box=new LinearLayout(p);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(u(24),u(18),u(24),u(14));
        TextView titulo=p.label("Imagem de abertura",26,p.ink);
        titulo.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(titulo,new LinearLayout.LayoutParams(-1,u(44)));
        box.addView(p.label("Toque na marca para aplicar na próxima inicialização.",19,muted),
            new LinearLayout.LayoutParams(-1,u(42)));
        GridView list=new GridView(p);
        list.setNumColumns(5);
        list.setHorizontalSpacing(u(10));
        list.setVerticalSpacing(u(10));
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return arquivos.size();}
            public Object getItem(int i){return arquivos.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                File f=arquivos.get(i);
                LinearLayout row;
                ImageView thumb;
                TextView nome;
                if(recycled==null){
                    row=new LinearLayout(p);
                    row.setOrientation(LinearLayout.VERTICAL);
                    thumb=new ImageView(p);
                    thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    thumb.setBackgroundColor(Color.BLACK);
                    row.addView(thumb,new LinearLayout.LayoutParams(-1,u(100)));
                    nome=p.label("",18,p.ink);
                    nome.setGravity(Gravity.CENTER);
                    nome.setSingleLine(true);
                    nome.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(nome,new LinearLayout.LayoutParams(-1,u(36)));
                }else{
                    row=(LinearLayout)recycled;
                    thumb=(ImageView)row.getChildAt(0);
                    nome=(TextView)row.getChildAt(1);
                }
                boolean ehAtual=f.getAbsolutePath().equals(atual);
                String nomeBase=f.getName();
                int ponto=nomeBase.lastIndexOf('.');
                if(ponto>0)nomeBase=nomeBase.substring(0,ponto);
                nome.setText(ehAtual?nomeBase+"  · atual":nomeBase);
                nome.setTextColor(ehAtual?accent:p.ink);
                Bitmap mini=BootLogo.miniatura(f,200);
                if(mini!=null)thumb.setImageBitmap(mini);
                else thumb.setImageDrawable(new Emblema("Tema",muted));
                return row;
            }
        });
        box.addView(list,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout botoes=new LinearLayout(p);
        botoes.setOrientation(LinearLayout.HORIZONTAL);
        TextView bFoto=p.label("Minha imagem…",21,p.tema.onPrimary);
        bFoto.setGravity(Gravity.CENTER);
        bFoto.setClickable(true);bFoto.setFocusable(true);
        p.tema.aplicarBotao(bFoto,p.blue,p.blue);
        botoes.addView(bFoto,new LinearLayout.LayoutParams(0,p.u(64),1f));
        TextView bFechar=p.label("Fechar",21,p.ink);
        bFechar.setGravity(Gravity.CENTER);
        bFechar.setClickable(true);bFechar.setFocusable(true);
        p.tema.aplicarBotao(bFechar,p.tile,p.tema.border);
        LinearLayout.LayoutParams lpF=new LinearLayout.LayoutParams(0,p.u(64),1f);
        lpF.leftMargin=p.u(12);
        botoes.addView(bFechar,lpF);
        box.addView(botoes,new LinearLayout.LayoutParams(-1,p.u(64)));
        final AlertDialog dlg=new AlertDialog.Builder(p).setView(box).create();
        bFoto.setOnClickListener(v->{dlg.dismiss();escolherImagemBootLogo();});
        bFechar.setOnClickListener(v->dlg.dismiss());
        list.setOnItemClickListener((parent,v,pos,id)->aplicarBootLogo(arquivos.get(pos),dlg));
        dlg.show();
        if(dlg.getWindow()!=null)dlg.getWindow().setLayout(p.u(1080),p.u(620));
    }
    static final class Preview extends View {
        final int mode;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Preview(Painel p,int i){super(p);mode=i;}
        void rect(Canvas c,int color,int x,int y,int w,int h){
            paint.setColor(color);c.drawRect(x,y,x+w,y+h,paint);
        }
        void drawMode(Canvas c,boolean dark){
            rect(c,dark?0xff0c2039:0xffdbe6f2,0,0,240,117);
            rect(c,dark?0xffd1e7ff:0xff375775,101,7,38,5);
            rect(c,dark?0xff294562:0xffb1cadc,9,18,133,73);
            c.save();c.clipRect(10,19,141,90);c.rotate(-28,70,50);
            for(int i=-1;i<6;i++)rect(c,dark?0xff46617f:0xffe1edf6,i*32,0,5,130);
            rect(c,0xff2884e0,-10,45,190,6);c.restore();
            paint.setColor(Color.WHITE);c.drawCircle(72,47,7,paint);paint.setColor(0xff1367c8);c.drawCircle(72,47,4,paint);
            rect(c,0xff103965,150,18,81,32);
            rect(c,0xff54cddd,159,32,29,5);
            rect(c,0xff236ac4,150,56,38,35);rect(c,dark?0xff45628a:Color.WHITE,193,56,38,35);
            rect(c,0xff0b1b30,0,97,240,20);
            for(int i=0;i<7;i++)rect(c,i==0?0xff4fa6ff:0xffb1c7e2,11+i*34,105,14,4);
        }
        protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/240f,getHeight()/117f);
            drawMode(c,mode==1);
            if(mode==2){c.clipRect(120,0,240,117);drawMode(c,true);}
            else if(mode==3){
                paint.setColor(0xff1367c8);c.drawRect(166,56,222,92,paint);
                paint.setColor(Color.WHITE);paint.setTextSize(28);paint.setTypeface(Typeface.DEFAULT_BOLD);
                c.drawText("AA",176,84,paint);
            }
            c.restore();
        }
    }
}
