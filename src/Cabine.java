package br.com.painel.auto;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Corte lateral da cabine. Coordenadas de desenho em 432 x 340. */
final class Cabine extends View {
    private final Paint tinta=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path teto=new Path(),vidro=new Path(),painel=new Path(),friso=new Path();
    private final Path banco=new Path(),costura=new Path(),corpo=new Path(),pernas=new Path();
    private final Path[] dutos=new Path[3];
    private final PathMeasure[] percursos=new PathMeasure[3];
    private final boolean[] ativos=new boolean[3];
    private final float[] ponto=new float[2],tangente=new float[2];
    private final Path trecho=new Path();
    private Tema t;
    private Shader estofado,metal;
    private boolean animar;
    private float fase,velocidade;
    private long ultimo;

    Cabine(Context contexto){
        super(contexto);
        tinta.setStrokeCap(Paint.Cap.ROUND);
        tinta.setStrokeJoin(Paint.Join.ROUND);
        teto.moveTo(22,144);
        teto.cubicTo(73,118,117,65,178,39);
        teto.cubicTo(225,19,327,22,406,31);
        vidro.moveTo(53,139);
        vidro.cubicTo(112,92,152,57,204,47);
        vidro.cubicTo(247,39,324,40,400,47);
        vidro.lineTo(385,139);
        vidro.close();
        painel.moveTo(22,145);
        painel.cubicTo(51,139,95,129,129,139);
        painel.cubicTo(149,146,141,178,119,197);
        painel.lineTo(82,224);
        painel.lineTo(41,224);
        painel.close();
        friso.moveTo(29,157);
        friso.cubicTo(67,151,87,150,113,152);
        friso.lineTo(109,166);
        friso.lineTo(33,171);
        banco.moveTo(198,241);
        banco.cubicTo(211,226,278,251,299,231);
        banco.cubicTo(317,213,319,149,343,116);
        banco.cubicTo(358,96,386,113,380,139);
        banco.lineTo(351,246);
        banco.cubicTo(345,268,322,273,289,273);
        banco.lineTo(210,267);
        banco.cubicTo(193,266,188,251,198,241);
        banco.close();
        costura.moveTo(204,254);
        costura.cubicTo(240,252,313,278,326,233);
        costura.lineTo(357,130);
        corpo.moveTo(290,115);
        corpo.cubicTo(301,100,331,109,326,135);
        corpo.lineTo(305,207);
        corpo.cubicTo(300,226,289,235,268,233);
        corpo.lineTo(194,221);
        corpo.cubicTo(181,219,180,197,199,195);
        corpo.lineTo(259,195);
        corpo.close();
        pernas.moveTo(195,208);
        pernas.cubicTo(184,206,179,211,175,221);
        pernas.lineTo(150,282);
        pernas.lineTo(123,282);

        duto(0,82,130,101,95,136,79,164,57);
        duto(1,151,155,195,155,219,103,262,97);
        duto(2,83,231,85,248,104,253,128,253);
    }

    private void duto(int i,float x,float y,float a,float b,float d,float e,float f,float g){
        Path caminho=new Path();
        caminho.moveTo(x,y);
        caminho.cubicTo(a,b,d,e,f,g);
        dutos[i]=caminho;
        percursos[i]=new PathMeasure(caminho,false);
    }

    void atualizar(Tema tema,boolean ligado,boolean vidro,boolean rosto,boolean pes,
                   boolean auto,int nivel,boolean movimento){
        if(t!=tema){
            t=tema;
            estofado=new LinearGradient(310,130,352,254,t.cabLineSoft,t.cabSeat,Shader.TileMode.CLAMP);
            metal=new LinearGradient(0,136,0,224,t.cabLineSoft,t.cabBody,Shader.TileMode.CLAMP);
        }
        ativos[0]=ligado&&vidro;
        ativos[1]=ligado&&rosto;
        ativos[2]=ligado&&pes;
        animar=movimento&&ligado&&(vidro||rosto||pes)&&(auto||nivel>0);
        velocidade=auto?0.00062f:0.00034f+0.00009f*nivel;
        invalidate();
    }

    private void estilo(int cor,float largura){
        tinta.setShader(null);
        tinta.setColor(cor);
        tinta.setStyle(largura==0?Paint.Style.FILL:Paint.Style.STROKE);
        tinta.setStrokeWidth(largura);
    }

    protected void onDraw(Canvas c){
        if(t==null)return;
        c.save();
        c.scale(getWidth()/432f,getHeight()/340f);
        estilo(t.cabWindow,0);
        c.drawPath(vidro,tinta);
        estilo(t.cabLineSoft,5);
        c.drawPath(teto,tinta);
        c.drawLine(53,305,397,305,tinta);
        estilo(t.cabBody,0);
        tinta.setShader(metal);
        c.drawPath(painel,tinta);
        estilo(t.cabLine,2);
        c.drawPath(painel,tinta);
        estilo(t.cabWindow,0);
        c.drawPath(friso,tinta);
        c.drawRoundRect(118,151,135,163,4,4,tinta);
        estilo(t.cabLine,2);
        c.drawLine(122,155,131,155,tinta);
        c.drawLine(122,159,131,159,tinta);
        c.drawLine(38,178,106,173,tinta);

        estilo(t.cabLineSoft,7);
        c.drawLine(352,117,363,85,tinta);
        c.drawLine(246,270,246,290,tinta);
        c.drawLine(310,270,310,290,tinta);
        c.drawLine(217,291,339,291,tinta);
        estilo(t.cabSeat,0);
        tinta.setShader(estofado);
        c.drawPath(banco,tinta);
        estilo(t.cabLine,2);
        c.drawPath(banco,tinta);
        c.drawPath(costura,tinta);
        c.save();
        c.rotate(16,364,78);
        estilo(t.cabSeat,0);
        c.drawRoundRect(347,54,381,102,12,12,tinta);
        estilo(t.cabLine,2);
        c.drawRoundRect(347,54,381,102,12,12,tinta);
        c.restore();

        estilo(t.inkSoft,0);
        c.drawCircle(309,77,24,tinta);
        c.drawPath(corpo,tinta);
        estilo(t.inkSoft,26);
        c.drawPath(pernas,tinta);
        estilo(t.card,23);
        c.drawLine(295,138,269,177,tinta);
        c.drawLine(269,177,226,177,tinta);
        estilo(t.inkSoft,16);
        c.drawLine(295,138,269,177,tinta);
        c.drawLine(269,177,226,177,tinta);

        long agora=SystemClock.uptimeMillis();
        if(animar)fase=(fase+Math.min(64,agora-ultimo)*velocidade)%1f;
        ultimo=agora;
        for(int i=0;i<3;i++)fluxo(c,i);
        c.restore();
        if(animar)postInvalidateDelayed(33);
    }

    private void fluxo(Canvas c,int i){
        boolean ativo=ativos[i];
        PathMeasure guia=percursos[i];
        float comprimento=guia.getLength();
        if(ativo){
            estilo(Tema.comAlfa(t.ice,40),21);
            c.drawPath(dutos[i],tinta);
        }
        estilo(ativo?t.ice:t.cabLineSoft,ativo?6:3);
        c.drawPath(dutos[i],tinta);
        if(ativo&&animar){
            estilo(t.card,3);
            for(int j=-1;j<=0;j++){
                float inicio=(fase+j)*comprimento;
                trecho.rewind();
                if(guia.getSegment(Math.max(0,inicio),Math.min(comprimento,inicio+comprimento*.32f),trecho,true))
                    c.drawPath(trecho,tinta);
            }
        }
        guia.getPosTan(comprimento,ponto,tangente);
        c.save();
        c.translate(ponto[0],ponto[1]);
        c.rotate((float)Math.toDegrees(Math.atan2(tangente[1],tangente[0])));
        estilo(ativo?t.ice:t.cabLineSoft,ativo?6:3);
        c.drawLine(-11,-10,1,0,tinta);
        c.drawLine(-11,10,1,0,tinta);
        c.restore();
    }
}
