package br.com.painel.auto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Faixa informativa acima da dock. Não recebe foco nem consome toques. */
final class AvisoClima {
    interface Escala { int u(int v); }
    static final int LARGURA=684, ALTURA=96;
    final Escala escala;
    final SharedPreferences prefs;
    final Faixa faixa;
    boolean visivel;

    AvisoClima(Painel host){this(host,host::u,host.prefs());}
    AvisoClima(Context ctx,Escala escala,SharedPreferences prefs){
        this.escala=escala;
        this.prefs=prefs;
        faixa=new Faixa(ctx);
    }

    boolean temDados(){
        return !ClienteVeiculo.temp.isEmpty()||!ClienteVeiculo.fan.isEmpty()||
            ClienteVeiculo.auto||!ClienteVeiculo.ligado||ClienteVeiculo.ac||ClienteVeiculo.acMax||
            ClienteVeiculo.recirc||ClienteVeiculo.defFront||ClienteVeiculo.defRear;
    }

    void mostrar(Tema t,String campo,boolean entrada){
        boolean motion=prefs.getBoolean("motion",true);
        faixa.animate().cancel();
        faixa.atualizar(t,campo,motion,entrada);
        if(entrada&&motion){
            faixa.setAlpha(0f);
            faixa.setTranslationY(escala.u(16));
        }
        if(motion){
            faixa.animate().alpha(1f).translationY(0).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
        }else{
            faixa.setAlpha(1f);
            faixa.setTranslationY(0);
        }
        visivel=true;
    }

    void esconder(){
        if(!visivel)return;
        visivel=false;
        faixa.animate().cancel();
        if(prefs.getBoolean("motion",true))
            faixa.animate().alpha(0f).setDuration(150).start();
        else faixa.setAlpha(0f);
    }

    static float escala(String texto){
        if("LO".equals(texto))return 0;
        if("HI".equals(texto))return 1;
        try{
            float graus=Float.parseFloat(texto.replace("°C","").replace(',','.').trim());
            return Math.max(0,Math.min(1,(graus-16)/12));
        }catch(NumberFormatException e){return -1;}
    }

    static final class Faixa extends View {
        static final String DESLIGADA="Climatização desligada";
        static final int ALTURA_DESLIGADA=64, MARGEM=22, ICONE=24, INTERVALO=12;
        final Paint legenda=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tinta=new Paint(Paint.ANTI_ALIAS_FLAG);
        final String[] campos={"ac","recirc","deff","defr"};
        final String[] simbolos={null,"Recircular","DesembDianteiro","DesembTraseiro"};
        final boolean[] ativos=new boolean[4];
        final Emblema[] icones=new Emblema[4];
        Emblema rotor,power;
        Tema t;
        Shader escalaCor;
        String temp,campo;
        boolean ligado,auto,max,motion,temFan;
        float pos=-1,nivel,origemTemp,origemFan,alvoTemp,alvoFan,angulo;
        long inicio,ultimoFrame;

        Faixa(Context p){
            super(p);
            tinta.setTextAlign(Paint.Align.CENTER);
            tinta.setTypeface(Typeface.DEFAULT_BOLD);
            legenda.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            legenda.setTextSize(24);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void atualizar(Tema tema,String chave,boolean animar,boolean entrada){
            boolean novoLigado=ClienteVeiculo.ligado;
            if(t!=tema){
                t=tema;
                if(ligado)setBackground(t.caixa(t.card,t.border,1));
                escalaCor=new LinearGradient(30,0,174,0,t.cold,t.warm,Shader.TileMode.CLAMP);
                power=new Emblema("Power",t.inkSoft);
            }
            if(ligado!=novoLigado){
                ligado=novoLigado;
                // Desligado: o cartão é desenhado no onDraw só em volta do conteúdo.
                setBackground(ligado?t.caixa(t.card,t.border,1):null);
            }
            campo=chave;
            temp=ClienteVeiculo.temp;
            auto=ClienteVeiculo.auto||"AUTO".equals(ClienteVeiculo.fan);
            temFan=!ClienteVeiculo.fan.isEmpty();
            max=ClienteVeiculo.acMax;
            ativos[0]=ClienteVeiculo.ac||max;
            ativos[1]=ClienteVeiculo.recirc;
            ativos[2]=ClienteVeiculo.defFront;
            ativos[3]=ClienteVeiculo.defRear;
            for(int i=1;i<4;i++)
                icones[i]=new Emblema(simbolos[i],ativos[i]?t.ice:t.inkMuted);
            rotor=new Emblema("Ventilação","fan".equals(campo)?t.ice:t.ink);
            alvoTemp=escala(temp);
            try{alvoFan=Math.max(0,Math.min(7,Integer.parseInt(ClienteVeiculo.fan)));}
            catch(NumberFormatException e){alvoFan=0;}
            motion=animar&&ligado;
            origemTemp=entrada||pos<0||!motion?alvoTemp:pos;
            origemFan=entrada||!motion?alvoFan:nivel;
            inicio=ultimoFrame=SystemClock.uptimeMillis();
            setContentDescription(!ligado?DESLIGADA:temp+
                (auto?", automático":temFan?", ventilação "+ClienteVeiculo.fan:"")+
                (max?", MAX A/C":ativos[0]?", A/C":"")+(ativos[1]?", recirculação":"")+
                (ativos[2]?", desembaçador dianteiro":"")+(ativos[3]?", desembaçador traseiro":""));
            invalidate();
        }

        void texto(Canvas c,String valor,float x,float y,float tamanho,int cor){
            tinta.setTextSize(tamanho);
            tinta.setColor(cor);
            c.drawText(valor,x,y,tinta);
        }

        void icone(Canvas c,Emblema ic,int x,int y,int raio){
            ic.setBounds(x-raio,y-raio,x+raio,y+raio);
            ic.draw(c);
        }

        protected void onDraw(Canvas c){
            c.save();
            c.scale(getWidth()/(float)LARGURA,getHeight()/(float)ALTURA);
            if(!ligado){
                // Janela fixa 684×96: o cartão desligado (64 de altura) fica centralizado.
                int largura=MARGEM*2+ICONE+INTERVALO+(int)Math.ceil(legenda.measureText(DESLIGADA));
                int esq=(LARGURA-largura)/2, topo=(ALTURA-ALTURA_DESLIGADA)/2;
                tinta.setStyle(Paint.Style.FILL);
                tinta.setColor(t.card);
                c.drawRect(esq,topo,esq+largura,topo+ALTURA_DESLIGADA,tinta);
                tinta.setStyle(Paint.Style.STROKE);
                tinta.setStrokeWidth(1);
                tinta.setColor(t.border);
                c.drawRect(esq+.5f,topo+.5f,esq+largura-.5f,topo+ALTURA_DESLIGADA-.5f,tinta);
                tinta.setStyle(Paint.Style.FILL);
                int centro=topo+ALTURA_DESLIGADA/2;
                // O traço do ícone ocupa cerca de 60% da área do desenho.
                icone(c,power,esq+MARGEM+ICONE/2,centro,20);
                legenda.setColor(t.ink);
                float base=centro-(legenda.ascent()+legenda.descent())/2;
                c.drawText(DESLIGADA,esq+MARGEM+ICONE+INTERVALO,base,legenda);
                c.restore();
                return;
            }
            long agora=SystemClock.uptimeMillis();
            float progresso=motion?Math.min(1,(agora-inicio)/240f):1;
            float curva=1-(1-progresso)*(1-progresso);
            pos=origemTemp+(alvoTemp-origemTemp)*curva;
            nivel=origemFan+(alvoFan-origemFan)*curva;
            tinta.setColor(t.divider);
            c.drawRect(204,16,206,80,tinta);
            c.drawRect(420,16,422,80,tinta);

            texto(c,temp.isEmpty()?"—":temp,102,55,36,"temp".equals(campo)?t.ice:t.ink);
            if(alvoTemp>=0){
                tinta.setShader(escalaCor);
                c.drawRect(30,71,174,76,tinta);
                tinta.setShader(null);
                float x=30+144*pos;
                tinta.setColor(t.card);
                c.drawRect(x-5,63,x+5,84,tinta);
                tinta.setColor(t.ink);
                c.drawRect(x-2,65,x+2,82,tinta);
            }

            boolean girar=motion&&(auto||nivel>0);
            if(girar)angulo=(angulo+(agora-ultimoFrame)*(auto?.12f:.05f+.022f*nivel))%360;
            ultimoFrame=agora;
            c.save();
            c.rotate(angulo,252,48);
            icone(c,rotor,252,48,25);
            c.restore();
            if(auto||!temFan)texto(c,auto?"AUTO":"—",344,58,28,t.ice);
            else for(int i=0;i<7;i++){
                float x=292+i*15,y=56-i*5;
                tinta.setColor(t.track);
                c.drawRect(x,y,x+11,68,tinta);
                if(nivel>i){
                    tinta.setColor(t.ice);
                    tinta.setAlpha(Math.round(255*Math.min(1,nivel-i)));
                    c.drawRect(x,y,x+11,68,tinta);
                }
            }

            for(int i=0;i<4;i++){
                int x=461+i*62;
                boolean mudou=campos[i].equals(campo)||(i==0&&"acmax".equals(campo));
                if(i==0){
                    if(max)texto(c,"MAX",x,30,15,t.ice);
                    texto(c,"A/C",x,max?54:48,21,ativos[i]?t.ice:t.inkMuted);
                }
                else icone(c,icones[i],x,40,21);
                tinta.setColor(ativos[i]?t.ice:t.track);
                int raio=mudou?21:12;
                c.drawRect(x-raio,69,x+raio,75,tinta);
            }
            c.restore();
            if((girar||progresso<1)&&getAlpha()>0f)postInvalidateDelayed(32);
        }
    }
}
