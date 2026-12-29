package br.com.painel.auto;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * Lembretes de manutenção preventiva por hodômetro (3 itens fixos).
 * Lógica de cálculo e formatação pura para testes na JVM; UI chapada SYNC 3.
 */
final class Manutencao {
    static final String[] CHAVES={"manut.oleo","manut.filtros","manut.rodizio"};
    static final String[] NOMES={"Troca de óleo","Filtros","Rodízio e pneus"};
    static final String[] CURTOS={"Óleo","Filtros","Rodízio"};
    static final long INTERVALO_PADRAO_KM=10000L;
    static final long AVISO_KM=500L;

    static final class Resumo {
        final int nivel;   // -1 = sem config / sem hodômetro, 0 = em dia, 1 = próxima, 2 = vencida
        final int indice;  // 0..2 do item mais urgente, ou -1
        final String curto;
        final String aviso;

        Resumo(int nivel,int indice,String curto,String aviso){
            this.nivel=nivel;
            this.indice=indice;
            this.curto=curto;
            this.aviso=aviso;
        }
    }

    private Manutencao(){}

    static String formatarKm(long km){
        return NumberFormat.getIntegerInstance(new Locale("pt","BR")).format(km)+" km";
    }

    static int nivelAlerta(long proximoKm,long kmAtual){
        if(proximoKm<=0||kmAtual<0)return -1;
        long restante=proximoKm-kmAtual;
        if(restante<=0)return 2;
        if(restante<=AVISO_KM)return 1;
        return 0;
    }

    static String textoStatus(long proximoKm,long kmAtual){
        if(proximoKm<=0)return "Não definida";
        if(kmAtual<0)return "Próxima em "+formatarKm(proximoKm);
        long restante=proximoKm-kmAtual;
        if(restante<0)return "Vencida há "+formatarKm(-restante);
        if(restante==0)return "Vencida";
        return "Faltam "+formatarKm(restante);
    }

    static Resumo resumir(long[] proximosKm,long kmAtual){
        if(proximosKm==null||proximosKm.length==0){
            return new Resumo(-1,-1,"Configurar",null);
        }
        int n=Math.min(proximosKm.length,CHAVES.length);
        int menorProxIdx=-1;
        long menorProx=Long.MAX_VALUE;
        for(int i=0;i<n;i++){
            long p=proximosKm[i];
            if(p>0&&p<menorProx){
                menorProx=p;
                menorProxIdx=i;
            }
        }
        if(menorProxIdx<0){
            return new Resumo(-1,-1,"Configurar",null);
        }
        if(kmAtual<0){
            return new Resumo(-1,menorProxIdx,CURTOS[menorProxIdx]+" · "+formatarKm(menorProx),null);
        }
        int melhorIdx=menorProxIdx;
        long menorRestante=proximosKm[melhorIdx]-kmAtual;
        for(int i=0;i<n;i++){
            long p=proximosKm[i];
            if(p<=0)continue;
            long rest=p-kmAtual;
            if(rest<menorRestante){
                menorRestante=rest;
                melhorIdx=i;
            }
        }
        int nivel=nivelAlerta(proximosKm[melhorIdx],kmAtual);
        if(nivel==2){
            String aviso=menorRestante<0
                ?NOMES[melhorIdx]+" vencida há "+formatarKm(-menorRestante)
                :NOMES[melhorIdx]+" vencida";
            return new Resumo(2,melhorIdx,CURTOS[melhorIdx]+" · vencida",aviso);
        }
        if(nivel==1){
            String restFmt=formatarKm(menorRestante);
            return new Resumo(1,melhorIdx,CURTOS[melhorIdx]+" · "+restFmt,NOMES[melhorIdx]+" em "+restFmt);
        }
        return new Resumo(0,melhorIdx,"Em dia",null);
    }

    static long marcarFeita(long atual,long kmAtual){
        if(kmAtual>0)return kmAtual+INTERVALO_PADRAO_KM;
        return atual>0?atual+INTERVALO_PADRAO_KM:INTERVALO_PADRAO_KM;
    }

    static long ajustarKm(long atual,long kmAtual,long deltaKm){
        if(atual>0){
            return Math.max(1000L,atual+deltaKm);
        }
        if(deltaKm>0){
            return kmAtual>0?kmAtual+deltaKm:deltaKm;
        }
        return -1L;
    }

    static long[] lerProximos(SharedPreferences sp){
        long[] res=new long[CHAVES.length];
        for(int i=0;i<CHAVES.length;i++)res[i]=sp.getLong(CHAVES[i],-1L);
        return res;
    }

    static long lerProximo(SharedPreferences sp,int idx){
        return sp.getLong(CHAVES[idx],-1L);
    }

    static void salvarProximo(SharedPreferences sp,int idx,long km){
        SharedPreferences.Editor ed=sp.edit();
        if(km>0)ed.putLong(CHAVES[idx],km);
        else ed.remove(CHAVES[idx]);
        ed.apply();
    }

    static Resumo resumir(SharedPreferences sp,long kmAtual){
        return resumir(lerProximos(sp),kmAtual);
    }

    static void abrirDialogo(Painel p,Runnable aoAlterar){
        Dialogo.abrir(p,aoAlterar);
    }

    private static final class Dialogo {
        static void abrir(Painel p,Runnable aoAlterar){
            final Tema t=p.tema;
            final SharedPreferences sp=p.prefs();

            LinearLayout box=new LinearLayout(p);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(t.caixa(t.card,t.border,1));
            box.setPadding(p.u(24),p.u(20),p.u(24),p.u(20));

            TextView titulo=p.label("Manutenção",26,t.ink);
            titulo.setTypeface(Typeface.DEFAULT_BOLD);
            titulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            box.addView(titulo,new LinearLayout.LayoutParams(-1,p.u(42)));

            final TextView sub=p.label("",19,t.inkSoft);
            sub.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams lpSub=new LinearLayout.LayoutParams(-1,p.u(34));
            lpSub.bottomMargin=p.u(12);
            box.addView(sub,lpSub);

            final TextView[] statusViews=new TextView[CHAVES.length];

            final Runnable atualizarTela=()->{
                long kmAtual=ClienteVeiculo.hodometroKm;
                sub.setText(kmAtual>=0?"Hodômetro atual · "+ClienteVeiculo.hodometro:"Sem leitura do hodômetro");
                for(int i=0;i<CHAVES.length;i++){
                    long prox=lerProximo(sp,i);
                    int nivel=nivelAlerta(prox,kmAtual);
                    String txt=textoStatus(prox,kmAtual);
                    if(prox>0&&kmAtual>=0)txt=txt+" · "+formatarKm(prox);
                    statusViews[i].setText(txt);
                    statusViews[i].setTextColor(corNivel(t,nivel));
                }
            };

            for(int i=0;i<CHAVES.length;i++){
                final int idx=i;
                View div=new View(p);
                div.setBackgroundColor(t.divider);
                box.addView(div,new LinearLayout.LayoutParams(-1,1));

                LinearLayout row=new LinearLayout(p);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0,p.u(14),0,p.u(14));

                LinearLayout info=new LinearLayout(p);
                info.setOrientation(LinearLayout.VERTICAL);
                TextView nome=p.label(NOMES[i],22,t.ink);
                nome.setTypeface(Typeface.DEFAULT_BOLD);
                nome.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                nome.setSingleLine(true);
                nome.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(nome,new LinearLayout.LayoutParams(-1,p.u(32)));

                TextView st=p.label("",19,t.inkMuted);
                st.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                st.setSingleLine(true);
                st.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(st,new LinearLayout.LayoutParams(-1,p.u(28)));
                statusViews[i]=st;

                LinearLayout.LayoutParams lpInfo=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f);
                lpInfo.rightMargin=p.u(14);
                row.addView(info,lpInfo);

                row.addView(botaoCompacto(p,t,"−1k",t.btn,t.border,t.ink,()->{
                    long kmAtual=ClienteVeiculo.hodometroKm;
                    long novo=ajustarKm(lerProximo(sp,idx),kmAtual,-1000L);
                    salvarProximo(sp,idx,novo);
                    atualizarTela.run();
                    Backup.agendarExportAutomatico(p);
                    if(aoAlterar!=null)aoAlterar.run();
                }),lpBotao(p,78,0));

                row.addView(botaoCompacto(p,t,"+1k",t.btn,t.border,t.ink,()->{
                    long kmAtual=ClienteVeiculo.hodometroKm;
                    long novo=ajustarKm(lerProximo(sp,idx),kmAtual,1000L);
                    salvarProximo(sp,idx,novo);
                    atualizarTela.run();
                    Backup.agendarExportAutomatico(p);
                    if(aoAlterar!=null)aoAlterar.run();
                }),lpBotao(p,78,8));

                row.addView(botaoCompacto(p,t,"Feita",t.primary,t.primary,t.onPrimary,()->{
                    long kmAtual=ClienteVeiculo.hodometroKm;
                    long novo=marcarFeita(lerProximo(sp,idx),kmAtual);
                    salvarProximo(sp,idx,novo);
                    atualizarTela.run();
                    Backup.agendarExportAutomatico(p);
                    if(aoAlterar!=null)aoAlterar.run();
                }),lpBotao(p,104,8));

                row.addView(botaoCompacto(p,t,"Limpar",t.btn,t.border,t.inkSoft,()->{
                    salvarProximo(sp,idx,-1L);
                    atualizarTela.run();
                    Backup.agendarExportAutomatico(p);
                    if(aoAlterar!=null)aoAlterar.run();
                }),lpBotao(p,104,8));

                box.addView(row,new LinearLayout.LayoutParams(-1,ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            View divFim=new View(p);
            divFim.setBackgroundColor(t.divider);
            LinearLayout.LayoutParams lpDivFim=new LinearLayout.LayoutParams(-1,1);
            lpDivFim.bottomMargin=p.u(16);
            box.addView(divFim,lpDivFim);

            TextView fechar=p.label("Fechar",21,t.ink);
            fechar.setGravity(Gravity.CENTER);
            fechar.setClickable(true);
            fechar.setFocusable(true);
            t.aplicarBotao(fechar,t.btn,t.border);
            box.addView(fechar,new LinearLayout.LayoutParams(-1,p.u(60)));

            atualizarTela.run();

            final AlertDialog dlg=new AlertDialog.Builder(p).setView(box).create();
            fechar.setOnClickListener(v->dlg.dismiss());
            dlg.show();
            if(dlg.getWindow()!=null){
                dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dlg.getWindow().setLayout(p.u(880),ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        }

        private static int corNivel(Tema t,int nivel){
            if(nivel==2)return t.danger;
            if(nivel==1)return t.warm;
            if(nivel==0)return t.ice;
            return t.inkMuted;
        }

        private static TextView botaoCompacto(Painel p,Tema t,String texto,int fundo,int borda,int corTexto,Runnable acao){
            TextView b=p.label(texto,19,corTexto);
            b.setGravity(Gravity.CENTER);
            b.setClickable(true);
            b.setFocusable(true);
            t.aplicarBotao(b,fundo,borda);
            b.setOnClickListener(v->acao.run());
            return b;
        }

        private static LinearLayout.LayoutParams lpBotao(Painel p,int w,int margemEsq){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(p.u(w),p.u(56));
            if(margemEsq>0)lp.leftMargin=p.u(margemEsq);
            return lp;
        }
    }
}
