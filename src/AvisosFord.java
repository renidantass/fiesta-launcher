package br.com.painel.auto;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Mensagens do perfil HiWorld Ford da Nagoya, recebidas pelo serviço do veículo. */
final class AvisosFord {
    private static final String PACOTE="com.clw.vehicleinfos", TAG="FiestaAvisos";
    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ArrayList<Integer> fila=new ArrayList<>();
    private String[] mensagens;
    private TextView cartao;
    private int atual=-1;

    AvisosFord(Context c){
        ctx=c;
        wm=c.getSystemService(WindowManager.class);
        try{
            String codec=(String)Class.forName("android.os.SystemProperties")
                .getMethod("get",String.class).invoke(null,"prop.sys.vehicle_codec");
            if(!"HiWorldFordCodec".equals(codec))return;
            Resources r=c.getPackageManager().getResourcesForApplication(PACOTE);
            String[] tabela=r.getStringArray(r.getIdentifier("hiworld_ford_warnings","array",PACOTE));
            if(tabela.length==80&&tabela[45].equals(r.getString(r.getIdentifier("ford_warning_3","string",PACOTE)))
                    &&tabela[24].equals(r.getString(r.getIdentifier("ford_warning_20","string",PACOTE)))){
                mensagens=tabela;
                Log.i(TAG,"Tabela HiWorld Ford disponível");
            }
        }catch(Exception e){Log.w(TAG,"Tabela do veículo indisponível",e);}
    }
    static int porta(int id){
        switch(id){
            case 16:case 22:return 1;
            case 18:case 23:case 24:return 2;
            case 17:return 4;
            case 19:case 25:return 8;
            case 20:case 26:return AvisoPorta.MALA;
            default:return 0;
        }
    }
    static String texto(int id,String original){
        int bit=porta(id);
        if(bit!=0)return AvisoPorta.titulo(bit);
        if(id==45)return "Falha no motor. Repare imediatamente.";
        return original;
    }
    void receber(String json){
        if(mensagens==null)return;
        LinkedHashMap<String,Integer> novos=new LinkedHashMap<>();
        try{
            JSONArray itens=new JSONObject(json).getJSONArray("items");
            for(int i=0;i<itens.length();i++){
                // O codec envia cada objeto serializado como string dentro da lista.
                JSONObject item=new JSONObject(itens.get(i).toString());
                int id=item.getInt("index");
                if(id<0||id>=mensagens.length||mensagens[id].trim().isEmpty())continue;
                if((porta(id)&ClienteVeiculo.portas)!=0)continue;
                novos.put(texto(id,mensagens[id]),id);
            }
        }catch(JSONException e){Log.w(TAG,"Formato de aviso desconhecido");return;}
        fila.retainAll(novos.values());
        for(int id:novos.values())if(id!=atual&&!fila.contains(id))fila.add(id);
        if(!novos.containsValue(atual))proximo();
    }
    static int topo(boolean portaVisivel){
        return portaVisivel?87+116+12:87;
    }
    private int posicao(AvisoFlutuante a){
        Painel p=Painel.atual;
        boolean interna=Painel.emPrimeiroPlano(p)&&p.doors!=null&&p.doors.getParent()==p.root;
        return a.deslocY+a.u(topo(interna||a.porta!=null));
    }
    static void alinhar(){
        AvisosFord avisos=ClienteVeiculo.avisos;
        if(avisos!=null&&avisos.cartao!=null)avisos.reposicionar();
    }
    private void reposicionar(){
        WindowManager.LayoutParams p=(WindowManager.LayoutParams)cartao.getLayoutParams();
        int y=posicao(AvisoFlutuante.obter(ctx));
        if(p.y==y)return;
        p.y=y;
        try{wm.updateViewLayout(cartao,p);}
        catch(IllegalArgumentException e){Log.w(TAG,"Cartão já removido",e);}
    }
    private void proximo(){
        ocultar();
        if(fila.isEmpty())return;
        atual=fila.remove(0);
        int bit=porta(atual);
        Tema t=new Tema(Painel.noiteAtual(ctx));
        AvisoFlutuante a=AvisoFlutuante.obter(ctx);
        TextView v=new TextView(ctx);
        v.setText(texto(atual,mensagens[atual]));
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextSize(0,a.u(22));
        v.setTextColor(t.ink);
        v.setGravity(Gravity.CENTER);
        v.setPadding(a.u(14),a.u(8),a.u(18),a.u(8));
        android.graphics.drawable.Drawable icone=bit!=0?new Silhueta(bit)
            :new Emblema(atual==45?"Motor":"Alerta",t.danger);
        icone.setBounds(0,0,a.u(68),a.u(bit!=0?82:68));
        v.setCompoundDrawables(icone,null,null,null);
        v.setCompoundDrawablePadding(a.u(10));
        v.setBackground(t.caixa(t.card,0xffdc3c42,a.u(3)));
        v.setMinimumHeight(a.u(116));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(a.u(414),
            WindowManager.LayoutParams.WRAP_CONTENT,a.tipoOverlay(),a.flagsOverlay(),PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.START;
        p.x=a.deslocX+a.u(844);
        p.y=posicao(a);
        p.setTitle("Fiesta · Aviso do veículo");
        try{
            wm.addView(v,p);
            cartao=v;
            Log.i(TAG,"Cartão "+atual+" y="+p.y);
        }catch(RuntimeException e){Log.w(TAG,"Cartão indisponível",e);}
        ui.postDelayed(this::proximo,5000);
    }
    private void ocultar(){
        ui.removeCallbacksAndMessages(null);
        if(cartao!=null)try{wm.removeViewImmediate(cartao);}catch(IllegalArgumentException ignored){}
        cartao=null;atual=-1;
    }
    void limpar(){fila.clear();ocultar();}
}
