package br.com.painel.auto;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Backup das prefs "Painel" em Downloads (JSON via MediaStore).
 *
 * Manual (Ajustes): exportar/importar com Toast, como antes.
 * Automático (Pacote 3): export com debounce silencioso para
 * fiesta-backup-auto.json e import na subida quando as prefs estão
 * vazias/sem sentinela (pós config.zip) — o arquivo é validado por
 * completo antes de tocar nas prefs; corrompido é pulado (descartado)
 * e o próximo candidato válido é tentado.
 */
final class Backup {
    static final String PREFS="Painel";
    static final String PREFIXO="fiesta-backup-";
    static final String AUTO_NOME=PREFIXO+"auto.json";
    static final String SENTINELA="sessao.sentinela";
    private static final String TAG="FiestaBackup";
    private static final long DEBOUNCE_MS=4000L;

    private static final Handler filaAuto=new Handler(Looper.getMainLooper());
    private static Runnable autoPendente;

    private Backup(){}

    // ---------- exportação ----------

    static boolean exportar(Context ctx){return gravar(ctx,false);}

    /** Export silencioso reutilizado pelo debounce pós-mudança. */
    static boolean exportarAutomatico(Context ctx){return gravar(ctx,true);}

    /** Agenda (debounce) o export automático; cada chamada adia o disparo. */
    static void agendarExportAutomatico(Context ctx){
        try{
            if(Build.VERSION.SDK_INT<29)return;
            final Context app=ctx.getApplicationContext();
            if(autoPendente!=null)filaAuto.removeCallbacks(autoPendente);
            autoPendente=()->new Thread(()->exportarAutomatico(app),"backup-auto").start();
            filaAuto.postDelayed(autoPendente,DEBOUNCE_MS);
        }catch(Throwable t){Log.w(TAG,"agendar backup automático",t);}
    }

    private static boolean gravar(Context ctx,boolean automatico){
        try{
            if(Build.VERSION.SDK_INT<29){
                if(!automatico)Toast.makeText(ctx,"Backup requer Android 10 ou superior",Toast.LENGTH_LONG).show();
                return false;
            }
            SharedPreferences sp=ctx.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
            JSONObject entradas=new JSONObject();
            for(Map.Entry<String,?> e:sp.getAll().entrySet()){
                Object v=e.getValue();
                JSONObject item=new JSONObject();
                if(v instanceof String){
                    item.put("t","s");item.put("v",v);
                }else if(v instanceof Boolean){
                    item.put("t","b");item.put("v",v);
                }else if(v instanceof Integer){
                    item.put("t","i");item.put("v",v);
                }else if(v instanceof Long){
                    item.put("t","l");item.put("v",v);
                }else if(v instanceof Float){
                    item.put("t","f");item.put("v",((Float)v).doubleValue());
                }else if(v instanceof Set){
                    JSONArray arr=new JSONArray();
                    for(Object o:(Set<?>)v)arr.put(String.valueOf(o));
                    item.put("t","set");item.put("v",arr);
                }else{
                    continue;
                }
                entradas.put(e.getKey(),item);
            }
            JSONObject doc=new JSONObject();
            doc.put("app","Fiesta Launcher");
            doc.put("version",1);
            doc.put("prefs",entradas);
            byte[] dados=doc.toString().getBytes(StandardCharsets.UTF_8);

            String nome=automatico?AUTO_NOME:PREFIXO+new SimpleDateFormat("yyyyMMdd-HHmm",Locale.US).format(new Date())+".json";
            ContentResolver cr=ctx.getContentResolver();
            if(automatico)apagarPorNome(cr,nome);
            ContentValues values=new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME,nome);
            values.put(MediaStore.Downloads.MIME_TYPE,"application/json");
            values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING,1);
            Uri uri=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
            if(uri==null)throw new IOException("MediaStore recusou o arquivo");
            try(OutputStream out=cr.openOutputStream(uri)){
                if(out==null)throw new IOException("sem fluxo de escrita");
                out.write(dados);
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING,0);
            cr.update(uri,values,null,null);
            if(!automatico)Toast.makeText(ctx,"Backup salvo em Downloads/"+nome,Toast.LENGTH_LONG).show();
            return true;
        }catch(Exception e){
            Log.w(TAG,"exportar backup",e);
            if(!automatico)Toast.makeText(ctx,"Falha ao exportar backup",Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static void apagarPorNome(ContentResolver cr,String nome){
        try{cr.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI,MediaStore.Downloads.DISPLAY_NAME+"=?",new String[]{nome});}
        catch(Throwable ignored){}
    }

    // ---------- importação ----------

    static boolean importar(Context ctx){return importarInterno(ctx,false);}

    /**
     * Pós-wipe (config.zip): se não há sentinela nem qualquer chave de
     * configuração do usuário, importa automaticamente o backup válido
     * mais recente. Instalação existente sem sentinela (upgrade) NÃO é
     * sobrescrita — a sentinela passa a ser gravada no próximo salvar.
     */
    static boolean importarAutomaticoSeNecessario(Context ctx){
        try{
            SharedPreferences sp=ctx.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
            if(sp.contains(SENTINELA))return false;
            for(String k:sp.getAll().keySet()){
                if(k.startsWith("sessao.")||k.startsWith("boot."))continue;
                return false; // configuração do usuário presente: não sobrescrever
            }
            return importarInterno(ctx,true);
        }catch(Throwable t){Log.w(TAG,"auto-import",t);return false;}
    }

    private static boolean importarInterno(Context ctx,boolean automatico){
        try{
            if(Build.VERSION.SDK_INT<29){
                if(!automatico)Toast.makeText(ctx,"Restauração requer Android 10 ou superior",Toast.LENGTH_LONG).show();
                return false;
            }
            ContentResolver cr=ctx.getContentResolver();
            ArrayList<Uri> candidatos=new ArrayList<>();
            String[] proj={MediaStore.Downloads._ID,MediaStore.Downloads.DISPLAY_NAME};
            try(Cursor c=cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,proj,
                    MediaStore.Downloads.DISPLAY_NAME+" LIKE ?",new String[]{PREFIXO+"%.json"},
                    MediaStore.Downloads.DATE_ADDED+" DESC")){
                if(c!=null)while(c.moveToNext()){
                    String nome=c.getString(1);
                    if(nome!=null&&nome.startsWith(PREFIXO)&&nome.endsWith(".json"))
                        candidatos.add(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0)));
                }
            }
            if(candidatos.isEmpty()){
                if(!automatico)Toast.makeText(ctx,"Nenhum backup encontrado em Downloads",Toast.LENGTH_LONG).show();
                return false;
            }
            // Valida por completo antes de tocar nas prefs: arquivo
            // corrompido é descartado e o próximo candidato é tentado.
            for(Uri uri:candidatos){
                Map<String,Object> valores;
                try{valores=lerEValidar(cr,uri);}catch(Exception e){continue;}
                SharedPreferences.Editor ed=ctx.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().clear();
                for(Map.Entry<String,Object> e:valores.entrySet()){
                    Object v=e.getValue();
                    if(v instanceof String)ed.putString(e.getKey(),(String)v);
                    else if(v instanceof Boolean)ed.putBoolean(e.getKey(),(Boolean)v);
                    else if(v instanceof Integer)ed.putInt(e.getKey(),(Integer)v);
                    else if(v instanceof Long)ed.putLong(e.getKey(),(Long)v);
                    else if(v instanceof Float)ed.putFloat(e.getKey(),(Float)v);
                    else if(v instanceof Set){
                        @SuppressWarnings("unchecked")Set<String> s=(Set<String>)v;
                        ed.putStringSet(e.getKey(),s);
                    }
                }
                ed.putBoolean(SENTINELA,true);
                ed.apply();
                if(!automatico)Toast.makeText(ctx,"Preferências restauradas",Toast.LENGTH_LONG).show();
                else Log.i(TAG,"backup auto-importado de "+uri);
                return true;
            }
            if(!automatico)Toast.makeText(ctx,"Falha ao restaurar backup",Toast.LENGTH_LONG).show();
            else Log.w(TAG,"auto-import: nenhum backup válido em Downloads");
            return false;
        }catch(Exception e){
            Log.w(TAG,"importar backup",e);
            if(!automatico)Toast.makeText(ctx,"Falha ao restaurar backup",Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static Map<String,Object> lerEValidar(ContentResolver cr,Uri uri)throws Exception{
        String texto;
        try(InputStream in=cr.openInputStream(uri)){
            if(in==null)throw new IOException("sem fluxo de leitura");
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            byte[] pedaco=new byte[8192];int lidos;
            while((lidos=in.read(pedaco))>0)buffer.write(pedaco,0,lidos);
            texto=new String(buffer.toByteArray(),StandardCharsets.UTF_8);
        }
        JSONObject doc=new JSONObject(texto);
        JSONObject entradas=doc.optJSONObject("prefs");
        if(entradas==null)throw new JSONException("formato inválido");
        Map<String,Object> valores=new HashMap<>();
        Iterator<String> chaves=entradas.keys();
        while(chaves.hasNext()){
            String chave=chaves.next();
            JSONObject item=entradas.getJSONObject(chave);
            switch(item.optString("t","")){
                case "s":valores.put(chave,item.getString("v"));break;
                case "b":valores.put(chave,item.getBoolean("v"));break;
                case "i":valores.put(chave,item.getInt("v"));break;
                case "l":valores.put(chave,item.getLong("v"));break;
                case "f":valores.put(chave,(float)item.getDouble("v"));break;
                case "set":{
                    JSONArray arr=item.optJSONArray("v");
                    if(arr==null)throw new JSONException("set sem lista: "+chave);
                    Set<String> s=new HashSet<>();
                    for(int i=0;i<arr.length();i++)s.add(arr.getString(i));
                    valores.put(chave,s);
                    break;
                }
                default:throw new JSONException("tipo desconhecido: "+chave);
            }
        }
        return valores;
    }
}
