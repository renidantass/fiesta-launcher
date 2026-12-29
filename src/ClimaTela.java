package br.com.painel.auto;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Locale;

final class ClimaTela {
    static final String TAG="ClimaFiesta";
    static final String DESCRIPTOR="com.clw.vehicle.remote.VehicleServiceInterface";
    static final String LISTENER="com.clw.vehicle.remote.VehicleServiceListener";
    static final int CMD_AC=3001,CMD_AUTO=3002,CMD_AC_MAX=3003,CMD_RECYCLE=3005;
    static final int CMD_MODE_ROOF=3006,CMD_MODE_ROOF_DIRECT=3007,CMD_MODE_ROOF_FLOOR=3008;
    static final int CMD_MODE_DIRECT=3009,CMD_MODE_FLOOR=3010,CMD_MODE_FLOOR_DIRECT=3011,CMD_MODE_ALL=3012;
    static final int CMD_FRONT_DEFORST=3013,CMD_REAR_DEFORST=3014;
    static final int CMD_WIND_PLUS=3015,CMD_WIND_MINUS=3016,CMD_TEMP_PLUS=3019,CMD_TEMP_MINUS=3020;
    static final int CMD_POWER=1108;

    final Painel p;
    final Handler ui=new Handler(Looper.getMainLooper());
    IBinder binder;
    Binder listener;
    boolean conectado,registrado;

    // estado do veiculo
    float temp=21.5f; boolean tempOk; String tempTipo="";   // "", "valid", "low", "high"
    EstadoClima estado=new EstadoClima();
    Boolean alvoEnergia;
    final Runnable expirar=()->{
        if(alvoEnergia!=null)falhaEnergia("A central não confirmou a mudança");
    };
    int fan=0;
    boolean ac,auto,acMax,recirc,defFront,defRear,ligado=true;
    String direcao="";

    // tema
    Tema t;

    // views
    TextView statusChip,tempView,fanLabel,resumo;
    View[] fanBars=new View[7];
    LinearLayout[] zonaBtns=new LinearLayout[3];
    ImageView[] zonaIcons=new ImageView[3];
    TextView[] zonaLabels=new TextView[3];
    LinearLayout[] modoBtns=new LinearLayout[7];
    ImageView[] modoIcons=new ImageView[7];
    TextView[] modoLabels=new TextView[7];
    BarraTemp barraTemp;
    Cabine cabine;

    // animador de temperatura
    ValueAnimator animTemp;
    float fracAnimada=0.45f;

    ClimaTela(Painel host){p=host;}

    // ---------- cliente im_vehicle_service ----------
    void conectar(){
        if(binder!=null)return;
        try{
            binder=(IBinder)Class.forName("android.os.ServiceManager")
                .getMethod("getService",String.class).invoke(null,"im_vehicle_service");
            if(binder==null){Log.d(TAG,"im_vehicle_service ausente");return;}
            listener=new Binder(){
                protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) throws RemoteException{
                    if(code==1){
                        data.enforceInterface(LISTENER);
                        if(data.readInt()!=0)ler(data);
                        return true;
                    }
                    return super.onTransact(code,data,reply,flags);
                }
            };
            transact(3,false);
            transact(5,true);
            conectado=true;
            Log.d(TAG,"conectado ao im_vehicle_service");
        }catch(Throwable err){
            conectado=false;
            Log.d(TAG,"falha ao conectar: "+err);
        }
    }
    void transact(int code,boolean known) throws RemoteException{
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(listener);
            if(known)data.writeInt(1);
            if(!binder.transact(code,data,reply,0))throw new RemoteException("transact "+code+" recusado");
            reply.readException();
        }finally{reply.recycle();data.recycle();}
    }
    void parar(){
        pararAnimacoes();
        ui.removeCallbacks(expirar);
        alvoEnergia=null;
        EstadoClima.limparPedidoEnergia();
        estado=new EstadoClima();
        if(!registrado&&binder==null)return;
        if(binder!=null&&listener!=null)try{transact(4,false);}catch(Throwable err){Log.d(TAG,"unregister: "+err);}
        binder=null;listener=null;registrado=false;conectado=false;
        Log.d(TAG,"cliente parado");
    }
    void iniciar(){
        conectar();
        registrado=conectado;
        render();
    }
    void ler(Parcel data){
        String classe=data.readString();
        data.readValue(null); // timestamp
        String nome=data.readString();
        String unidade=data.readString();
        Object extras=data.readValue(null);
        Object valor=data.readValue(null);
        Object evento=null;
        if(classe!=null&&classe.endsWith("EventedVehicleMessage"))evento=data.readValue(null);
        else if(classe!=null&&classe.endsWith("IndexedVehicleMessage"))data.readInt();
        if(nome==null)return;
        if(aplicar(nome,valor,evento,unidade,extras))ui.post(this::render);
    }
    static String extra(Object extras,String chave){
        if(extras instanceof HashMap){
            Object v=((HashMap<?,?>)extras).get(chave);
            return v==null?null:String.valueOf(v);
        }
        return null;
    }
    boolean aplicar(String nome,Object valor,Object evento,String unidade,Object extras){
        if(nome.equals("HVACFanTargetTemp.DRIVER")){
            String tipo=extra(extras,"type");
            if("low".equals(tipo)||"high".equals(tipo)){
                String novo="low".equals(tipo)?"LO":"HI";
                if(novo.equals(tempTipo))return false;
                tempTipo=novo;
                Log.d(TAG,"temp="+novo+" (type="+tipo+")");
                return true;
            }
            if(tipo!=null&&!"valid".equals(tipo))return false;
            Object n=evento instanceof Number?evento:valor;
            if(!(n instanceof Number))return false;
            float g=((Number)n).floatValue();
            if("FAHRENHEIT".equalsIgnoreCase(unidade))g=(g-32f)*5f/9f;
            if(g<=0){
                ligado=estado.geral(false);
                return true;
            }
            if(g<14||g>34)return false;
            if("valid".equals(tempTipo)&&Math.abs(g-temp)<0.05f)return false;
            temp=g;tempTipo="valid";tempOk=true;
            Log.d(TAG,"temp="+temp);
            return true;
        }
        if(nome.equals("HVACFanSpeed")){
            if(!(valor instanceof Number))return false;
            int v=((Number)valor).intValue();
            boolean anterior=ligado;
            ligado=estado.ventilacao(v);
            if(v==fan&&anterior==ligado)return false;
            fan=v;
            Log.d(TAG,"fan="+fan);
            return true;
        }
        if(nome.equals("ACStatus")){
            if(!(valor instanceof String))return false;
            boolean on=!"off".equalsIgnoreCase(((String)valor).trim());
            Log.d(TAG,"ACStatus="+valor+" ligado="+on);
            boolean mudou=ligado!=on;
            ligado=estado.geral(on);
            return mudou;
        }
        if(nome.equals("AirConditioning")){
            Object v=valor instanceof Boolean?valor:evento;
            if(!(v instanceof Boolean))return false;
            ac=(Boolean)v;
            Log.d(TAG,"ac="+ac);
            return true;
        }
        if(nome.equals("AirRecirculation")){
            if(!(valor instanceof String))return false;
            recirc="int".equalsIgnoreCase((String)valor);
            Log.d(TAG,"recirc="+recirc+" ("+valor+")");
            return true;
        }
        if(nome.equals("HVACFanDirection")){
            if(!(valor instanceof String))return false;
            String d=((String)valor).toUpperCase(Locale.ROOT);
            if(d.equals(direcao))return false;
            direcao=d;
            Log.d(TAG,"direcao="+direcao);
            return true;
        }
        if(nome.startsWith("HVACFanMode.")){
            Object v=evento instanceof Boolean?evento:valor;
            if(!(v instanceof Boolean))return false;
            boolean on=(Boolean)v;
            switch(nome.substring("HVACFanMode.".length())){
                case "AUTO":auto=on;ligado=estado.automatico(on);break;
                case "AC_MAX":case "FRONT_MAX":acMax=on;break;
                case "FRONT_WINDOW_HEATING":defFront|=on;break;
                default:return false;
            }
            Log.d(TAG,nome+"="+on);
            return true;
        }
        if(nome.startsWith("Defrost.")){
            Object v=evento instanceof Boolean?evento:valor;
            if(!(v instanceof Boolean))return false;
            boolean on=(Boolean)v;
            switch(nome.substring("Defrost.".length())){
                case "WINDSHIEDLD":defFront=on;break;
                case "REAR":defRear=on;break;
                default:return false;
            }
            Log.d(TAG,nome+"="+on);
            return true;
        }
        return false;
    }
    boolean enviar(int id,Object param){
        if(binder==null){Log.d(TAG,"send "+id+" sem cliente");return false;}
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(1);
            data.writeString(param==null?"com.clw.vehicle.remote.SimpleCommand":"com.clw.vehicle.remote.ParamCommand");
            data.writeValue(null);
            data.writeString(null);
            data.writeString(null);
            data.writeValue(null);
            data.writeInt(id);
            if(param!=null)data.writeValue(param);
            if(!binder.transact(2,data,reply,0))throw new RemoteException("send recusado");
            reply.readException();
            boolean ok=reply.readInt()!=0;
            Log.d(TAG,"send id="+id+(param!=null?" param="+param:"")+" ok="+ok);
            return ok;
        }catch(Throwable err){
            Log.d(TAG,"send id="+id+" falhou: "+err);
            return false;
        }finally{reply.recycle();data.recycle();}
    }

    // ---------- acoes ----------
    void tempPasso(boolean mais){enviar(mais?CMD_TEMP_PLUS:CMD_TEMP_MINUS,null);}
    void fanPasso(boolean mais){enviar(mais?CMD_WIND_PLUS:CMD_WIND_MINUS,null);}
    void fanNivel(int alvo){
        alvo=Math.max(0,Math.min(7,alvo));
        int d=alvo-fan;
        for(int i=0;i<Math.abs(d);i++)enviar(d>0?CMD_WIND_PLUS:CMD_WIND_MINUS,null);
    }
    void toggleAc(){enviar(CMD_AC,!ac);}
    void toggleAuto(){enviar(CMD_AUTO,!auto);}
    void toggleAcMax(){enviar(CMD_AC_MAX,!acMax);}
    void toggleRecirc(){enviar(CMD_RECYCLE,!recirc);}
    void toggleDefFront(){enviar(CMD_FRONT_DEFORST,!defFront);}
    void toggleDefRear(){enviar(CMD_REAR_DEFORST,!defRear);}
    void alternarEnergia(){
        if(alvoEnergia!=null)return;
        boolean ligar=!ligado;
        alvoEnergia=ligar;
        EstadoClima.pedirEnergia(ligar);
        render();
        if(enviar(CMD_POWER,ligar))ui.postDelayed(expirar,2500);
        else falhaEnergia("Não foi possível enviar o comando");
    }
    void falhaEnergia(String mensagem){
        alvoEnergia=null;
        EstadoClima.limparPedidoEnergia();
        render();
        android.widget.Toast.makeText(p,mensagem,android.widget.Toast.LENGTH_SHORT).show();
    }
    boolean ativo(int z){ // 0=brisa,1=rosto,2=pes
        String d=direcao==null?"":direcao;
        boolean b=false,r=false,pe=false;
        switch(d){
            case "ROOF":case "ROOF_DEFROST":case "MAX_ROOF":b=true;break;
            case "DIRECT":case "DIRECT_DEFROST":r=true;break;
            case "FLOOR":case "FLOOR_DEFROST":pe=true;break;
            case "FLOOR_DIRECT":r=true;pe=true;break;
            case "ROOF_FLOOR":b=true;pe=true;break;
            case "ROOF_DIRECT":b=true;r=true;break;
            case "ALL":b=true;r=true;pe=true;break;
            default:break;
        }
        return z==0?b:z==1?r:pe;
    }
    void zona(int z){
        boolean b=ativo(0),r=ativo(1),pe=ativo(2);
        if(z==0)b=!b;else if(z==1)r=!r;else pe=!pe;
        if(!b&&!r&&!pe){Log.d(TAG,"direcao vazia ignorada");return;}
        int cmd;
        if(b&&r&&pe)cmd=CMD_MODE_ALL;
        else if(b&&r)cmd=CMD_MODE_ROOF_DIRECT;
        else if(b&&pe)cmd=CMD_MODE_ROOF_FLOOR;
        else if(b)cmd=CMD_MODE_ROOF;
        else if(r&&pe)cmd=CMD_MODE_FLOOR_DIRECT;
        else if(r)cmd=CMD_MODE_DIRECT;
        else cmd=CMD_MODE_FLOOR;
        Log.d(TAG,"direcao "+direcao+" -> cmd "+cmd);
        enviar(cmd,null);
    }

    // ---------- animacoes ----------
    void pararAnimacoes(){
        if(animTemp!=null){animTemp.cancel();animTemp=null;}
    }
    void animarTemp(float alvo){
        if(!p.prefs().getBoolean("motion",true)||Math.abs(alvo-fracAnimada)<0.004f){
            fracAnimada=alvo;
            if(barraTemp!=null){barraTemp.frac=fracAnimada;barraTemp.invalidate();}
            return;
        }
        if(animTemp!=null)animTemp.cancel();
        animTemp=ValueAnimator.ofFloat(fracAnimada,alvo);
        animTemp.setDuration(260L);
        animTemp.setInterpolator(new DecelerateInterpolator());
        animTemp.addUpdateListener(a->{
            fracAnimada=(Float)a.getAnimatedValue();
            if(barraTemp!=null){barraTemp.frac=fracAnimada;barraTemp.invalidate();}
        });
        animTemp.start();
    }

    // ---------- helpers ----------
    TextView txt(String s,int size,int color,boolean bold){
        TextView v=p.label(s,size,color);
        v.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.create("sans-serif",0));
        return v;
    }
    // ---------- construcao da tela ----------
    void mostrar(){
        p.palette();p.begin("Climatização");
        t=p.tema;
        p.root.setBackgroundColor(t.bg);
        p.barra();

        p.place(new View(p),16,82,528,416,t.card);
        p.place(new View(p),556,82,708,416,t.card);
        View divisor=new View(p);
        divisor.setBackgroundColor(t.divider);
        p.place(divisor,36,300,488,1,0);

        TextView titulo=txt("Temperatura",25,t.ink,true);
        titulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(titulo,40,94,260,42,0);
        statusChip=txt("",21,t.ice,true);
        statusChip.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(statusChip,300,94,220,42,0);

        p.comando("Diminuir temperatura","SetaBaixo",t.cold,36,152,88,()->tempPasso(false));
        p.comando("Aumentar temperatura","SetaCima",t.warm,436,152,88,()->tempPasso(true));
        tempView=txt("",76,t.ink,true);
        p.place(tempView,124,140,312,108,0);
        barraTemp=new BarraTemp(p);
        p.place(barraTemp,40,256,480,28,0);

        TextView vento=txt("Ventilação",25,t.ink,true);
        p.leading(vento,"Ventilação",32,12);
        vento.setPadding(0,0,0,0);
        p.place(vento,40,314,240,42,0);
        fanLabel=txt("",21,t.inkSoft,true);
        fanLabel.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(fanLabel,300,314,220,42,0);

        p.comando("Reduzir ventilação","Menos",t.ink,36,380,88,()->fanPasso(false));
        p.comando("Aumentar ventilação","Mais",t.ink,436,380,88,()->fanPasso(true));
        for(int i=0;i<7;i++){
            final int nivel=i+1;
            View bar=new View(p);
            p.place(bar,144+i*40,458-(20+i*8),32,20+i*8,0);
            fanBars[i]=bar;
            View alvo=new View(p);
            alvo.setContentDescription("Ventilação "+nivel);
            alvo.setFocusable(true);
            t.toque(alvo);
            alvo.setOnClickListener(v->{fanNivel(nivel);});
            p.place(alvo,136+i*40,380,48,88,0);
        }

        TextView fluxo=txt("Direção do ar",25,t.ink,true);
        fluxo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(fluxo,580,94,260,42,0);
        resumo=txt("",20,t.inkSoft,false);
        resumo.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        p.place(resumo,840,94,400,42,0);
        cabine=new Cabine(p);
        p.place(cabine,564,142,432,340,0);

        String[] nomes={"Para-brisa","Rosto","Pés"};
        for(int i=0;i<3;i++){
            final int z=i;
            LinearLayout b=new LinearLayout(p);
            b.setOrientation(LinearLayout.HORIZONTAL);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(p.u(20),0,p.u(12),0);
            b.setClickable(true);
            b.setFocusable(true);
            b.setOnClickListener(v->{zona(z);});

            ImageView ic=new ImageView(p);
            LinearLayout.LayoutParams il=new LinearLayout.LayoutParams(p.u(36),p.u(36));
            il.rightMargin=p.u(14);
            b.addView(ic,il);

            TextView lb=txt(nomes[i],22,t.ink,true);
            lb.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            lb.setSingleLine(true);
            b.addView(lb,new LinearLayout.LayoutParams(0,-2,1f));

            p.place(b,1004,158+i*106,240,94,0);
            zonaBtns[i]=b;zonaIcons[i]=ic;zonaLabels[i]=lb;
        }

        // ================= Barra inferior de 7 modos =================
        String[] rotulos={"AUTO","A/C","MAX A/C","Recircular","Desemb. diant.","Desemb. tras.","Desligar"};
        Runnable[] acoes={this::toggleAuto,this::toggleAc,this::toggleAcMax,this::toggleRecirc,this::toggleDefFront,this::toggleDefRear,this::alternarEnergia};
        for(int i=0;i<7;i++){
            final int idx=i;
            LinearLayout b=new LinearLayout(p);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(p.u(4),p.u(6),p.u(4),p.u(6));
            b.setClickable(true);
            b.setFocusable(true);
            b.setOnClickListener(v->{acoes[idx].run();});

            ImageView ic=new ImageView(p);
            b.addView(ic,p.u(36),p.u(36));

            TextView lb=txt(rotulos[i],rotulos[i].length()>10?18:20,t.ink,true);
            lb.setSingleLine(true);
            lb.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
            lp.topMargin=p.u(6);
            b.addView(lb,lp);

            p.place(b,16+i*180,510,168,96,0);
            modoBtns[i]=b;modoIcons[i]=ic;modoLabels[i]=lb;
        }

        p.dock();
        render();
    }

    void render(){
        if(tempView==null||!"Climatização".equals(p.page))return;
        t=p.tema;

        if(alvoEnergia!=null&&alvoEnergia==ligado){
            ui.removeCallbacks(expirar);
            alvoEnergia=null;
        }
        String energia=alvoEnergia!=null?(alvoEnergia?"Ligando…":"Desligando…"):
            (ligado?"Desligar":"Ligar");
        modoBtns[6].setEnabled(alvoEnergia==null);
        modoBtns[6].setContentDescription(energia+" climatização");
        modoLabels[6].setText(energia);

        // temperatura
        String num;
        float frac;
        if("LO".equals(tempTipo)||"low".equals(tempTipo)){num="LO";frac=0f;}
        else if("HI".equals(tempTipo)||"high".equals(tempTipo)){num="HI";frac=1f;}
        else{num=String.format(Locale.ROOT,"%.1f",temp).replace('.',',');frac=Math.max(0f,Math.min(1f,(temp-16f)/12f));}

        tempView.setTextColor(ligado?t.ink:t.inkMuted);
        if(num.length()<=2){
            tempView.setText(num);
        }else{
            SpannableStringBuilder sb=new SpannableStringBuilder(num+"°C");
            sb.setSpan(new AbsoluteSizeSpan(p.u(76),false),0,num.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(ligado?t.ink:t.inkMuted),0,num.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new AbsoluteSizeSpan(p.u(32),false),num.length(),num.length()+2,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(ligado?t.inkSoft:t.inkMuted),num.length(),num.length()+2,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tempView.setText(sb);
        }

        statusChip.setText(alvoEnergia!=null?energia:!ligado?"Desligado":(auto?"Automático":(acMax?"MAX A/C":"Manual")));
        statusChip.setTextColor(!ligado?t.danger:(auto||acMax?t.ice:t.inkSoft));

        barraTemp.marcador=t.primary;
        barraTemp.trilho=t.track;
        barraTemp.frio=t.cold;
        barraTemp.quente=t.warm;
        barraTemp.ativo=ligado;
        animarTemp(ligado?frac:0f);

        // ventilador
        String fanTxt=!ligado?"Desligado":(auto?"AUTO":(acMax?"MAX":fan+" / 7"));
        fanLabel.setText(fanTxt);
        fanLabel.setTextColor(!ligado?t.danger:t.inkSoft);

        for(int i=0;i<7;i++){
            boolean acesa=ligado&&(acMax||(auto&&i<4)||i<fan);
            fanBars[i].setBackground(t.caixa(acesa?t.ice:t.track,0,0));
        }

        // direcao + cabine
        boolean b=ativo(0),r=ativo(1),pe=ativo(2);
        cabine.atualizar(t,ligado,b,r,pe,auto,fan,p.prefs().getBoolean("motion",true));

        resumo.setText(ligado?resumoDirecao(b,r,pe):"Desligado");
        resumo.setTextColor(ligado&&(b||r||pe)?t.ice:t.inkMuted);

        boolean[] zs={b,r,pe};
        String[] ic={"FluxoVidro","FluxoRosto","FluxoPes"};
        for(int i=0;i<3;i++){
            boolean sel=ligado&&zs[i];
            zonaBtns[i].setSelected(sel);
            t.aplicarBotao(zonaBtns[i],sel?t.primary:t.btn,sel?t.primary:t.border);
            zonaIcons[i].setImageDrawable(new Emblema(ic[i],sel?t.onPrimary:(t.night?t.ice:t.primary)));
            zonaLabels[i].setTextColor(sel?t.onPrimary:t.ink);
        }

        // opacidade quando desligado
        float a=ligado?1f:0.45f;
        tempView.setAlpha(a);barraTemp.setAlpha(a);cabine.setAlpha(a);
        for(int i=0;i<7;i++)fanBars[i].setAlpha(a);
        for(int i=0;i<3;i++)zonaBtns[i].setAlpha(a);

        // barra inferior de 7 modos
        boolean[] on={ligado&&auto,ligado&&ac,ligado&&acMax,ligado&&recirc,ligado&&defFront,ligado&&defRear,!ligado};
        String[] ic2={"AutoAr","Climatização","Neve","Recircular","DesembDianteiro","DesembTraseiro","Power"};
        for(int i=0;i<7;i++){
            boolean sel=on[i];
            if(i==6){
                t.aplicarBotao(modoBtns[i],sel?t.primary:t.card,t.border);
                modoIcons[i].setImageDrawable(new Emblema(ic2[i],sel?t.onPrimary:t.danger));
                modoLabels[i].setTextColor(sel?t.onPrimary:t.danger);
            }else{
                t.aplicarBotao(modoBtns[i],sel?t.primary:t.card,sel?t.primary:t.border);
                modoIcons[i].setImageDrawable(new Emblema(ic2[i],sel?t.onPrimary:(t.night?t.ice:t.primary)));
                modoLabels[i].setTextColor(sel?t.onPrimary:t.ink);
            }
        }
    }

    String resumoDirecao(boolean b,boolean r,boolean pe){
        if(b&&r&&pe)return "Para-brisa · Rosto · Pés";
        if(b&&r)return "Para-brisa · Rosto";
        if(b&&pe)return "Para-brisa · Pés";
        if(r&&pe)return "Rosto · Pés";
        if(b)return "Para-brisa";
        if(r)return "Rosto";
        if(pe)return "Pés";
        return auto?"Automático":"USER_LAST_SET".equals(direcao)?"Último ajuste":"";
    }

    // ---------- View: barra horizontal de temperatura ----------
    static final class BarraTemp extends View {
        float frac=0.45f;
        boolean ativo=true;
        int marcador,trilho=0xff1d3452,frio=0xff4db8ff,quente=0xffff7e47;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r=new RectF();
        BarraTemp(Context c){super(c);}
        protected void onDraw(Canvas c){
            int w=getWidth(),h=getHeight();
            if(w<=0||h<=0)return;
            float raio=h*.42f,y=h*.5f;
            p.setShader(ativo?new LinearGradient(raio,0,w-raio,0,frio,quente,Shader.TileMode.CLAMP):null);
            p.setColor(trilho);
            r.set(raio,y-h*.15f,w-raio,y+h*.15f);
            c.drawRect(r,p);
            p.setShader(null);
            if(!ativo)return;
            float x=raio+(w-2*raio)*frac;
            p.setColor(Color.WHITE);
            c.drawRect(x-6,y-raio,x+6,y+raio,p);
            p.setColor(marcador);
            c.drawRect(x-3,y-raio+2,x+3,y+raio-2,p);
        }
    }

}
