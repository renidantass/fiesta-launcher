package br.com.painel.auto;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Telas in-app de Contatos e Recentes, no padrão visual do Tema.
 * Contatos: ContactsContract.CommonDataKinds.Phone.
 * Recentes: CallLog.Calls.
 */
final class TelefoneTela {
    static final String TAG="TelefoneFiesta";
    static final int PEDIDO_CONTATOS=3,PEDIDO_RECENTES=4;
    static final String[] PERM_CONTATOS={"android.permission.READ_CONTACTS","android.permission.CALL_PHONE"};
    static final String[] PERM_RECENTES={"android.permission.READ_CALL_LOG","android.permission.CALL_PHONE"};
    static final int MAX_RECENTES=100;

    final Painel p;
    Tema t;
    int geracao;

    static final class Contato{
        final String nome,numero;
        Contato(String n,String num){nome=n;numero=num;}
    }
    static final class Chamada{
        final String nome,numero;
        final int tipo;
        final long data,duracao;
        Chamada(String n,String num,int ti,long d,long du){nome=n;numero=num;tipo=ti;data=d;duracao=du;}
    }

    TelefoneTela(Painel host){p=host;}

    void contatos(){mostrar(true);}
    void recentes(){mostrar(false);}

    void mostrar(boolean modoContatos){
        p.palette();t=p.tema;
        Painel.marcarTelefoneVisto(p);
        final String titulo=modoContatos?"Contatos":"Recentes";
        p.begin(titulo);
        p.root.setBackgroundColor(t.bg);
        p.barra();

        TextView cab=p.label(titulo,33,t.ink);
        cab.setTypeface(Typeface.DEFAULT_BOLD);
        cab.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.place(cab,36,90,700,72,0);

        aba("Contatos",modoContatos,880,()->{if(!"Contatos".equals(p.page))contatos();});
        aba("Recentes",!modoContatos,1058,()->{if(!"Recentes".equals(p.page))recentes();});

        String perm=modoContatos?Manifest.permission.READ_CONTACTS:Manifest.permission.READ_CALL_LOG;
        if(p.checkSelfPermission(perm)!=PackageManager.PERMISSION_GRANTED){
            mostrarPermissao(modoContatos);
        }else{
            carregar(modoContatos);
        }
        p.dock();
    }

    void aba(String nome,boolean ativo,int x,Runnable acao){
        TextView tab=txt(nome,22,ativo?t.onPrimary:t.inkSoft,true);
        tab.setGravity(Gravity.CENTER);
        tab.setClickable(true);tab.setFocusable(true);
        tab.setOnClickListener(v->acao.run());
        p.place(tab,x,96,170,60,0);
        t.aplicarBotao(tab,ativo?t.primary:t.btn,t.border);
        tab.setTextColor(ativo?t.onPrimary:t.inkSoft);
    }

    void mostrarPermissao(boolean modoContatos){
        String titulo=modoContatos?"Permissão de contatos necessária":"Permissão de chamadas necessária";
        String explica=modoContatos
            ?"O launcher precisa ler seus contatos para mostrar a lista aqui."
            :"O launcher precisa ler o histórico de chamadas para mostrar os recentes aqui.";
        p.place(new View(p),24,176,1232,432,t.card);
        TextView tt=p.label(titulo,26,t.ink);
        tt.setTypeface(Typeface.DEFAULT_BOLD);
        tt.setGravity(Gravity.CENTER);
        p.place(tt,80,270,1120,50,0);
        TextView ex=p.label(explica,20,t.inkSoft);
        ex.setGravity(Gravity.CENTER);
        p.place(ex,80,324,1120,44,0);
        final boolean cm=modoContatos;
        TextView b=p.button("Permitir",540,402,200,64,p.blue,()->
            p.requestPermissions(cm?PERM_CONTATOS:PERM_RECENTES,cm?PEDIDO_CONTATOS:PEDIDO_RECENTES));
        b.setTextColor(Color.WHITE);
    }

    void carregar(final boolean modoContatos){
        final int gen=++geracao;
        ScrollView rolagem=new ScrollView(p);
        rolagem.setVerticalScrollBarEnabled(false);
        rolagem.setFillViewport(true);
        LinearLayout lista=new LinearLayout(p);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolagem.addView(lista,new ScrollView.LayoutParams(-1,-2));
        p.place(rolagem,24,176,1232,432,0);

        final TextView estado=p.label(modoContatos?"Carregando contatos…":"Carregando chamadas…",22,t.inkMuted);
        estado.setGravity(Gravity.CENTER);
        p.place(estado,24,330,1232,120,0);

        final String pagina=modoContatos?"Contatos":"Recentes";
        new Thread(()->{
            final List<?> dados=modoContatos?lerContatos():lerChamadas();
            p.runOnUiThread(()->{
                if(gen!=geracao||!pagina.equals(p.page))return;
                if(dados==null){
                    estado.setText(modoContatos?"Não foi possível ler os contatos":"Não foi possível ler as chamadas");
                    return;
                }
                if(dados.isEmpty()){
                    estado.setText(modoContatos?"Nenhum contato encontrado":"Nenhuma chamada recente");
                    return;
                }
                estado.setVisibility(View.GONE);
                if(modoContatos)for(Object o:dados)linhaContato(lista,(Contato)o);
                else for(Object o:dados)linhaChamada(lista,(Chamada)o);
            });
        },"telefone-lista").start();
    }

    List<Contato> lerContatos(){
        List<Contato> out=new ArrayList<>();
        Cursor c=null;
        try{
            c=p.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},
                null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");
            if(c==null)return out;
            while(c.moveToNext()){
                String nome=c.isNull(0)?null:c.getString(0);
                String numero=c.isNull(1)?null:c.getString(1);
                if(numero==null||numero.trim().isEmpty())continue;
                if(nome==null||nome.trim().isEmpty())nome=numero.trim();
                out.add(new Contato(nome.trim(),numero.trim()));
            }
            Log.d(TAG,"contatos="+out.size());
        }catch(Throwable e){
            Log.d(TAG,"lerContatos: "+e);
            return null;
        }finally{
            if(c!=null)try{c.close();}catch(Throwable ignored){}
        }
        return out;
    }

    List<Chamada> lerChamadas(){
        List<Chamada> out=new ArrayList<>();
        Cursor c=null;
        try{
            c=p.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER,CallLog.Calls.CACHED_NAME,CallLog.Calls.TYPE,CallLog.Calls.DATE,CallLog.Calls.DURATION},
                null,null,CallLog.Calls.DATE+" DESC");
            if(c==null)return out;
            while(c.moveToNext()&&out.size()<MAX_RECENTES){
                String numero=c.isNull(0)?"":c.getString(0);
                String nome=c.isNull(1)?"":c.getString(1);
                int tipo=c.isNull(2)?0:c.getInt(2);
                long data=c.isNull(3)?0:c.getLong(3);
                long dur=c.isNull(4)?0:c.getLong(4);
                if(numero.trim().isEmpty()&&nome.trim().isEmpty())continue;
                out.add(new Chamada(nome.trim(),numero.trim(),tipo,data,dur));
            }
            Log.d(TAG,"chamadas="+out.size());
        }catch(Throwable e){
            Log.d(TAG,"lerChamadas: "+e);
            return null;
        }finally{
            if(c!=null)try{c.close();}catch(Throwable ignored){}
        }
        return out;
    }

    void ligar(String numero){
        if(numero==null||numero.trim().isEmpty())return;
        String n=numero.trim();
        boolean podeLigar=p.checkSelfPermission(Manifest.permission.CALL_PHONE)==PackageManager.PERMISSION_GRANTED;
        Intent i=new Intent(podeLigar?Intent.ACTION_CALL:Intent.ACTION_DIAL,Uri.fromParts("tel",n,null));
        try{
            p.startActivity(i);
            Log.d(TAG,(podeLigar?"ACTION_CALL ":"ACTION_DIAL ")+n);
        }catch(ActivityNotFoundException|SecurityException e){
            Log.d(TAG,"sem app para tel:, abrindo discador: "+e);
            try{
                p.startActivity(new Intent(Intent.ACTION_DIAL));
            }catch(ActivityNotFoundException|SecurityException e2){
                p.open(i);
            }
        }
    }

    // ---------- helpers visuais ----------
    TextView txt(String s,int size,int color,boolean bold){
        TextView v=p.label(s,size,color);
        v.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.create("sans-serif",0));
        return v;
    }
    void fundo(View v,int cor){
        GradientDrawable g=t.caixa(cor,t.border,1);
        g.setCornerRadius(p.u(8));
        v.setBackground(g);
        StateListDrawable sl=new StateListDrawable();
        GradientDrawable pre=t.caixa(t.ripple,0,0);pre.setCornerRadius(p.u(8));
        GradientDrawable foc=t.caixa(Color.TRANSPARENT,t.ice,2);foc.setCornerRadius(p.u(8));
        sl.addState(new int[]{android.R.attr.state_pressed},pre);
        sl.addState(new int[]{android.R.attr.state_focused},foc);
        sl.addState(new int[0],new ColorDrawable(Color.TRANSPARENT));
        v.setForeground(sl);
    }
    LinearLayout linha(String icone,int corIcone){
        LinearLayout row=new LinearLayout(p);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);row.setFocusable(true);
        row.setPadding(p.u(16),0,p.u(14),0);
        fundo(row,t.cardAlt);
        ImageView ic=new ImageView(p);
        ic.setImageDrawable(new Emblema(icone,corIcone));
        int m=p.u(4);
        ic.setPadding(m,m,m,m);
        row.addView(ic,p.u(40),p.u(40));
        return row;
    }
    void adicionarLinha(LinearLayout lista,LinearLayout row){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,p.u(76));
        lp.bottomMargin=p.u(8);
        lista.addView(row,lp);
    }

    void linhaContato(LinearLayout lista,Contato c){
        LinearLayout row=linha("Pessoa",t.ice);
        row.setContentDescription("Ligar para "+c.nome);
        row.setOnClickListener(v->ligar(c.numero));

        LinearLayout col=new LinearLayout(p);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        TextView nome=txt(c.nome,22,t.ink,true);
        nome.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        nome.setSingleLine(true);nome.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nome,new LinearLayout.LayoutParams(-1,-2));
        TextView num=txt(c.numero,18,t.inkSoft,false);
        num.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        num.setSingleLine(true);num.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(num,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1f);
        clp.leftMargin=p.u(14);
        row.addView(col,clp);
        adicionarLinha(lista,row);
    }

    void linhaChamada(LinearLayout lista,Chamada c){
        boolean perdida=c.tipo==CallLog.Calls.MISSED_TYPE;
        boolean efetuada=c.tipo==CallLog.Calls.OUTGOING_TYPE;
        String tipo=perdida?"Chamada perdida":efetuada?"Efetuada"
            :c.tipo==CallLog.Calls.INCOMING_TYPE?"Recebida"
            :c.tipo==CallLog.Calls.REJECTED_TYPE?"Rejeitada"
            :c.tipo==CallLog.Calls.VOICEMAIL_TYPE?"Correio de voz":"Chamada";
        boolean temNome=!c.nome.isEmpty();
        String nome=temNome?c.nome:(!c.numero.isEmpty()?c.numero:"Número desconhecido");

        LinearLayout row=linha("Telefone",perdida?t.danger:efetuada?t.inkMuted:t.ice);
        row.setContentDescription((perdida?"Perdida ":"")+nome);
        row.setOnClickListener(v->ligar(c.numero));

        LinearLayout col=new LinearLayout(p);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        TextView titulo=txt(nome,22,t.ink,true);
        titulo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        titulo.setSingleLine(true);titulo.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(titulo,new LinearLayout.LayoutParams(-1,-2));

        StringBuilder sub=new StringBuilder();
        if(temNome&&!c.numero.isEmpty())sub.append(c.numero).append(" · ");
        sub.append(tipo);
        if(c.duracao>0)sub.append(" · ").append(duracao(c.duracao));
        TextView det=txt(sub.toString(),18,perdida?t.danger:t.inkSoft,false);
        det.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        det.setSingleLine(true);det.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(det,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1f);
        clp.leftMargin=p.u(14);
        row.addView(col,clp);

        TextView quando=txt(hora(c.data),17,t.inkMuted,false);
        quando.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        quando.setSingleLine(true);
        quando.setPadding(p.u(10),0,0,0);
        row.addView(quando,new LinearLayout.LayoutParams(-2,-2));
        adicionarLinha(lista,row);
    }

    static String duracao(long seg){
        if(seg<60)return seg+" s";
        long m=seg/60,s=seg%60;
        return s>0?m+" min "+s+" s":m+" min";
    }
    static String hora(long ms){
        if(ms<=0)return "";
        Calendar agora=Calendar.getInstance();
        Calendar quando=Calendar.getInstance();
        quando.setTimeInMillis(ms);
        boolean hoje=agora.get(Calendar.YEAR)==quando.get(Calendar.YEAR)
            &&agora.get(Calendar.DAY_OF_YEAR)==quando.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(hoje?"HH:mm":"dd/MM HH:mm",Locale.getDefault()).format(new Date(ms));
    }
}
