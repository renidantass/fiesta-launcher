package br.com.painel.auto;

import android.graphics.drawable.ColorDrawable;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

/**
 * Tokens unificados do Fiesta Launcher (inspirado no Ford SYNC 3).
 *
 * Noite: navy profundo sem halacao, acento Ford Blue rico (#1658B0) para botoes
 * ativos (evita blocos pastel ofuscantes ao dirigir no escuro) e Ice Blue (#76C7FF)
 * para indicadores, texto de destaque e contornos sutis.
 *
 * Dia: fundo claro frio de alto contraste (#EDF2F9) com cards brancos (#FFFFFF),
 * tinta azul-grafite (#0D1B2E) e Ford Oval Blue (#003B7B).
 *
 * Contraste WCAG medido (razões texto/fundo, AA normal = 4,5):
 * noite ink 17,3 · inkSoft 11,3 · inkMuted 7,1 (bg) a 5,0 (btn) ·
 * onPrimary/primary 7,0 · ice 8,6 · warm 6,5 · cold 7,5 · danger 6,6.
 * dia ink 15,6 · inkSoft 8,1 · inkMuted 4,8 (bg) a 4,6 (btn) ·
 * onPrimary/primary 10,2 · ice 6,0 · cold 5,1 · danger 6,6 · warm 5,6
 * (warm dia escurecido de #D4491B/4,4 para #BC3A0E/5,6 — única reprovação).
 * primary noite (2,4 sobre card) nunca é cor de texto no escuro: só
 * preenchimento com onPrimary branco (7,0) e ícones via ice.
 * iceSoft é fundo translúcido (15%/9%): texto sobre ele fica ≥6,3.
 */
final class Tema {
    final boolean night;

    // Superficies
    final int bg;           // fundo geral da tela
    final int bar;          // barra superior
    final int dock;         // barra inferior
    final int dockSelected; // aba ativa na dock
    final int dockText;     // icone/texto inativo na dock
    final int card;         // card primario
    final int cardAlt;      // container elevado dentro de card
    final int btn;          // botao secundario / inativo
    final int border;       // borda hairline sutil
    final int divider;      // divisor interno

    // Tipografia
    final int ink;          // texto principal (alto contraste)
    final int inkSoft;      // texto secundario
    final int inkMuted;     // legendas / dicas

    // Acentos Ford SYNC 3
    final int primary;      // preenchimento ativo (botoes, abas, seletores)
    final int onPrimary;    // texto/icone sobre primary
    final int primaryGlow;  // borda/realce sutil do ativo
    final int ice;          // Ice Blue (indicadores, barras, destaque sobre card)
    final int iceSoft;      // fundo translúcido para chips/badges
    final int warm;         // calor / temp alta
    final int cold;         // frio / temp baixa / A/C
    final int danger;       // desligar / alerta critico
    final int track;        // trilho inativo de barras/gauges
    final int ripple;       // toque

    // Cabine / ilustracao de climatizacao
    final int cabBody;      // preenchimento carroceria
    final int cabWindow;    // vidro / area interna
    final int cabSeat;      // banco / painel
    final int cabLine;      // contorno principal
    final int cabLineSoft;  // detalhes internos

    Tema(boolean night){
        this.night=night;
        if(night){
            bg=0xff071220;
            bar=0xff0c1b2e;
            dock=0xff0a1728;
            dockSelected=0xff164e9a;
            dockText=0xffb9cbe2;
            card=0xff102035;
            cardAlt=0xff172a43;
            btn=0xff1a304d;
            border=0xff274060;
            divider=0xff203652;

            ink=0xfff0f6ff;
            inkSoft=0xffb8cae0;
            inkMuted=0xff88a1be;

            primary=0xff1757ad;
            onPrimary=0xffffffff;
            primaryGlow=0xff5dafff;
            ice=0xff6ec4ff;
            iceSoft=0x266ec4ff;
            warm=0xffff7e47;
            cold=0xff4db8ff;
            danger=0xffff7c74;
            track=0xff1d3452;
            ripple=0x446ec4ff;

            cabBody=0xff162942;
            cabWindow=0xff0c1a2d;
            cabSeat=0xff20395a;
            cabLine=0xff6f8eb2;
            cabLineSoft=0xff355070;
        }else{
            bg=0xffedf2f9;
            bar=0xffffffff;
            dock=0xff0d223d;
            dockSelected=0xff004c9c;
            dockText=0xffcfe0f5;
            card=0xffffffff;
            cardAlt=0xfff1f5fc;
            btn=0xffe5edf8;
            border=0xffc5d1e2;
            divider=0xffd8e2ef;

            ink=0xff0c1a2b;
            inkSoft=0xff354a64;
            inkMuted=0xff566c86;

            primary=0xff003f88;
            onPrimary=0xffffffff;
            primaryGlow=0xff1b6ec2;
            ice=0xff0066ad;
            iceSoft=0x180066ad;
            warm=0xffbc3a0e;
            cold=0xff0072bd;
            danger=0xffb42318;
            track=0xffd4dfee;
            ripple=0x2e0052a5;

            cabBody=0xffe2eaf5;
            cabWindow=0xfff7faff;
            cabSeat=0xffccd8e9;
            cabLine=0xff4a607a;
            cabLineSoft=0xff96a8bf;
        }
    }

    // Superfícies retangulares, sem relevo. O toque destaca a área inteira.
    private final java.util.HashMap<Integer,android.content.res.ColorStateList> listasCor=new java.util.HashMap<>();
    android.content.res.ColorStateList listaCor(int cor){
        android.content.res.ColorStateList l=listasCor.get(cor);
        if(l==null){l=android.content.res.ColorStateList.valueOf(cor);listasCor.put(cor,l);}
        return l;
    }
    GradientDrawable caixa(int cor,int borda,int strokePx){
        GradientDrawable d=new GradientDrawable();
        d.setColor(listaCor(cor));
        if(borda!=0&&strokePx>0)d.setStroke(strokePx,listaCor(borda));
        return d;
    }

    private ColorDrawable toquePressionado,toqueNormal;
    private GradientDrawable toqueFoco;
    void toque(View v){
        if(toquePressionado==null){
            toquePressionado=new ColorDrawable(ripple);
            toqueFoco=caixa(Color.TRANSPARENT,ice,2);
            toqueNormal=new ColorDrawable(Color.TRANSPARENT);
        }
        StateListDrawable destaque=new StateListDrawable();
        destaque.addState(new int[]{android.R.attr.state_pressed},toquePressionado);
        destaque.addState(new int[]{android.R.attr.state_focused},toqueFoco);
        destaque.addState(new int[0],toqueNormal);
        v.setForeground(destaque);
    }

    void aplicarBotao(View v,int cor,int borda){
        v.setBackground(caixa(cor,borda,1));
        toque(v);
    }

    static int comAlfa(int cor,int alfa){
        return (cor&0x00ffffff)|((Math.max(0,Math.min(255,alfa)))<<24);
    }
}
