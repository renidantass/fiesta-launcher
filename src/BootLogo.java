package br.com.painel.auto;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.net.Uri;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Imagem de abertura (logo de boot) no mesmo mecanismo do BootLogo.apk da
 * iMotor: PPMs em /bootlogo/config/logo_data (+ uboot), default.logo apontando
 * pra imagem escolhida, cópia no store do usuário e ctl.start log_sync.
 */
final class BootLogo {
    static final String LOGO_DIR="/bootlogo/config/logo";
    static final String USER_DIR="/bootlogo/config/logo/user";
    static final String VENDOR_DIR="/bootlogo/config/logo_vendor";
    static final String DATA_DIR="/bootlogo/config/logo_data";
    static final String CURRENT_FILE=DATA_DIR+"/default.logo";
    private static final String TAG="FiestaBootLogo";

    static final class Resultado{
        boolean arquivos,sync;
        String erro="";
    }

    static boolean disponivel(){return new File(LOGO_DIR).isDirectory();}

    /** Garante a pasta existente e legível/gravável pelo bootanimation (graphics) e uboot. */
    static void garantirDir(File d)throws IOException{
        if(!d.isDirectory()&&!d.mkdirs()&&!d.isDirectory())
            throw new IOException("não foi possível criar "+d);
        boolean ok=d.setReadable(true,false);
        ok=d.setExecutable(true,false)&&ok;
        ok=d.setWritable(true,false)&&ok;
        if(!ok)Log.w(TAG,"chmod incompleto em "+d);
    }

    /** Apaga um destino que não pode ser sobrescrito antes de escrever de novo. */
    static void prepararEscrita(File f)throws IOException{
        if(f.exists()&&!f.canWrite()){
            if(!f.delete()&&f.exists())throw new IOException("não foi possível substituir "+f);
        }
    }

    static ArrayList<File> galeria(Context ctx){
        ArrayList<File> fotos=new ArrayList<>();
        File dir=new File(ctx.getCacheDir(),"logos-"+new File(ctx.getPackageCodePath()).lastModified());
        dir.mkdirs();
        try{
            for(String nome:ctx.getAssets().list("bootlogos")){
                File destino=new File(dir,nome);
                if(!destino.isFile()){
                    File tmp=File.createTempFile("logo",".tmp",dir);
                    try(InputStream in=ctx.getAssets().open("bootlogos/"+nome);
                        OutputStream out=new FileOutputStream(tmp)){
                        byte[] buf=new byte[16384];
                        int n;
                        while((n=in.read(buf))!=-1)out.write(buf,0,n);
                    }
                    if(!tmp.renameTo(destino))throw new IOException(nome);
                }
                fotos.add(destino);
            }
        }catch(IOException e){Log.w(TAG,"Falha ao carregar marcas",e);}
        fotos.addAll(listar());
        return fotos;
    }

    static ArrayList<File> listar(){
        ArrayList<File> r=new ArrayList<>();
        HashSet<String> vistos=new HashSet<>();
        for(String d:new String[]{LOGO_DIR,USER_DIR,VENDOR_DIR}){
            File[] fs=new File(d).listFiles();
            if(fs==null)continue;
            Arrays.sort(fs,(a,b)->a.getName().compareToIgnoreCase(b.getName()));
            for(File f:fs){
                if(!f.isFile())continue;
                String n=f.getName().toLowerCase(Locale.ROOT);
                if(!(n.endsWith(".png")||n.endsWith(".jpg")||n.endsWith(".jpeg")))continue;
                String abs=f.getAbsolutePath();
                if(vistos.add(abs))r.add(f);
            }
        }
        return r;
    }

    static String lerAtual(){
        try{
            File f=new File(CURRENT_FILE);
            if(!f.isFile())return null;
            byte[] b=new byte[(int)Math.min(f.length(),4096)];
            FileInputStream in=new FileInputStream(f);
            int n=in.read(b);in.close();
            if(n<=0)return null;
            String s=new String(b,0,n,StandardCharsets.UTF_8).trim();
            return s.isEmpty()?null:s;
        }catch(Throwable t){return null;}
    }

    static Bitmap miniatura(File f,int larguraPx){
        try{
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(f.getAbsolutePath(),o);
            if(o.outWidth<=0)return null;
            int amostra=1;
            while(o.outWidth/amostra>larguraPx)amostra*=2;
            o.inJustDecodeBounds=false;o.inSampleSize=amostra;
            o.inPreferredConfig=Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getAbsolutePath(),o);
        }catch(Throwable t){return null;}
    }

    static Bitmap decodificarArquivo(String path){
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(path,o);
        if(o.outWidth<=0)return null;
        int amostra=1;
        int maior=Math.max(o.outWidth,o.outHeight);
        while(maior/amostra>2560)amostra*=2;
        o.inJustDecodeBounds=false;o.inSampleSize=amostra;
        o.inPreferredConfig=Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(path,o);
    }

    static Bitmap decodificarUri(Context ctx,Uri uri)throws Exception{
        BitmapFactory.Options o=new BitmapFactory.Options();
        InputStream in=ctx.getContentResolver().openInputStream(uri);
        if(in==null)return null;
        o.inJustDecodeBounds=true;
        BitmapFactory.decodeStream(in,null,o);
        in.close();
        if(o.outWidth<=0)return null;
        int amostra=1;
        int maior=Math.max(o.outWidth,o.outHeight);
        while(maior/amostra>2560)amostra*=2;
        o.inJustDecodeBounds=false;o.inSampleSize=amostra;
        o.inPreferredConfig=Bitmap.Config.ARGB_8888;
        in=ctx.getContentResolver().openInputStream(uri);
        if(in==null)return null;
        Bitmap b=BitmapFactory.decodeStream(in,null,o);
        in.close();
        return b;
    }

    static Bitmap normalizar(Bitmap bmp,int W,int H){
        float alvo=(float)W/H,atual=(float)bmp.getWidth()/bmp.getHeight();
        Bitmap cortado=bmp;
        if(atual>alvo){
            int cw=(int)(bmp.getHeight()*alvo),x=(bmp.getWidth()-cw)/2;
            cortado=Bitmap.createBitmap(bmp,x,0,cw,bmp.getHeight());
        }else if(atual<alvo){
            int ch=(int)(bmp.getWidth()/alvo),y=(bmp.getHeight()-ch)/2;
            cortado=Bitmap.createBitmap(bmp,0,y,bmp.getWidth(),ch);
        }
        Bitmap escalado=Bitmap.createScaledBitmap(cortado,W,H,true);
        if(cortado!=bmp)cortado.recycle();
        Bitmap out=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);
        c.drawColor(0xff000000);
        c.drawBitmap(escalado,0,0,null);
        if(escalado!=out)escalado.recycle();
        return out;
    }

    static Resultado aplicar(Context ctx,File origem){
        Resultado r=new Resultado();
        try{
            DisplayMetrics dm=new DisplayMetrics();
            ((WindowManager)ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            int W=dm.widthPixels,H=dm.heightPixels;
            File dataDir=new File(DATA_DIR);
            File userDir=new File(USER_DIR);
            garantirDir(dataDir);
            garantirDir(userDir);
            String src=origem.getAbsolutePath();
            int rot=rotacaoDisplay();
            converter(src,new File(dataDir,"logo_"+W+"x"+H+".ppm"),W,H,0,false);
            converter(src,new File(dataDir,"uboot_logo_"+W+"x"+H+"_"+rot+".ppm"),W,H,rot,true);
            File pai=origem.getParentFile();
            if(pai!=null&&pai.getName().matches("\\d+x\\d+")){
                File[] irmaos=pai.getParentFile().listFiles((d,n)->n.matches("\\d+x\\d+"));
                if(irmaos!=null)for(File res:irmaos){
                    File f2=new File(res,origem.getName());
                    if(!f2.isFile())continue;
                    String[] p=res.getName().split("x");
                    int rw=Integer.parseInt(p[0]),rh=Integer.parseInt(p[1]);
                    converter(f2.getAbsolutePath(),new File(dataDir,"logo_"+rw+"x"+rh+".ppm"),rw,rh,0,false);
                    converter(f2.getAbsolutePath(),new File(dataDir,"uboot_logo_"+rw+"x"+rh+"_"+rot+".ppm"),rw,rh,rot,true);
                }
            }
            String destino;
            if(src.startsWith(LOGO_DIR)||src.startsWith(VENDOR_DIR)||src.startsWith(USER_DIR)){
                destino=src;
            }else{
                File[] antigos=userDir.listFiles();
                if(antigos!=null)for(File f:antigos)apagarRecursivo(f);
                File copia=new File(userDir,origem.getName());
                prepararEscrita(copia);
                copiar(origem,copia);
                copia.setReadable(true,false);
                destino=copia.getAbsolutePath();
            }
            escreverTexto(new File(CURRENT_FILE),destino);
            new File(CURRENT_FILE).setReadable(true,false);
            // Pós-wipe: lembra a escolha e guarda cópia do PNG junto ao
            // backup em Downloads (o caminho em /bootlogo pode sumir e
            // sobrar só o logo de fábrica).
            guardarEscolha(ctx,origem);
            File[] ppms=dataDir.listFiles((d,n)->n.endsWith(".ppm"));
            if(ppms!=null)for(File f:ppms)f.setReadable(true,false);
            r.arquivos=true;
            r.sync=dispararSync();
            Log.i(TAG,"logo aplicada destino="+destino+" sync="+r.sync);
        }catch(Throwable t){
            r.erro=t.toString();
            Log.w(TAG,"falha ao aplicar logo",t);
        }
        return r;
    }

    static final String COPIA_BACKUP_NOME="fiesta-bootlogo.png";

    /** Registra nome/caminho escolhidos nas prefs e copia o PNG para Downloads. */
    static void guardarEscolha(Context ctx,File origem){
        if(origem==null)return;
        try{
            ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE).edit()
                .putString("bootlogo.nome",origem.getName())
                .putString("bootlogo.caminho",origem.getAbsolutePath()).apply();
        }catch(Throwable ignored){}
        guardarCopiaNoBackup(ctx,origem);
    }

    static boolean guardarCopiaNoBackup(Context ctx,File origem){
        if(ctx==null||origem==null||!origem.isFile())return false;
        if(android.os.Build.VERSION.SDK_INT<29)return false;
        android.content.ContentResolver cr=null;
        try{
            cr=ctx.getContentResolver();
            try{
                cr.delete(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    android.provider.MediaStore.Downloads.DISPLAY_NAME+"=?",new String[]{COPIA_BACKUP_NOME});
            }catch(Throwable ignored){}
            android.content.ContentValues values=new android.content.ContentValues();
            values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME,COPIA_BACKUP_NOME);
            values.put(android.provider.MediaStore.Downloads.MIME_TYPE,"image/png");
            values.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS);
            values.put(android.provider.MediaStore.Downloads.IS_PENDING,1);
            Uri uri=cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
            if(uri==null)return false;
            try(FileInputStream in=new FileInputStream(origem);
                OutputStream out=cr.openOutputStream(uri)){
                if(out==null)return false;
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))>0)out.write(buf,0,n);
                out.flush();
            }
            values.clear();
            values.put(android.provider.MediaStore.Downloads.IS_PENDING,0);
            cr.update(uri,values,null,null);
            Log.i(TAG,"cópia do logo guardada em Downloads/"+COPIA_BACKUP_NOME);
            return true;
        }catch(Throwable t){
            Log.w(TAG,"falha ao guardar cópia do logo",t);
            return false;
        }
    }

    /** Lê a cópia do logo de Downloads para um arquivo temporário reutilizável. */
    static File lerCopiaDoBackup(Context ctx){
        if(ctx==null||android.os.Build.VERSION.SDK_INT<29)return null;
        try{
            android.content.ContentResolver cr=ctx.getContentResolver();
            Uri uri=null;
            try(android.database.Cursor c=cr.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{android.provider.MediaStore.Downloads._ID},
                    android.provider.MediaStore.Downloads.DISPLAY_NAME+"=?",new String[]{COPIA_BACKUP_NOME},
                    android.provider.MediaStore.Downloads.DATE_ADDED+" DESC")){
                if(c!=null&&c.moveToFirst())
                    uri=android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));
            }
            if(uri==null)return null;
            File out=new File(ctx.getCacheDir(),"bootlogo-restaurada.png");
            try(InputStream in=cr.openInputStream(uri);
                FileOutputStream fos=new FileOutputStream(out)){
                if(in==null)return null;
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))>0)fos.write(buf,0,n);
                fos.flush();
            }
            return out.isFile()&&out.length()>0?out:null;
        }catch(Throwable t){
            Log.w(TAG,"falha ao ler cópia do logo",t);
            return null;
        }
    }

    /**
     * Reaplica o logo escolhido quando o caminho atual sumiu no wipe
     * (sobrou só o robô de fábrica). No-op quando a escolha continua lá.
     */
    static boolean reaplicarDoBackupSeNecessario(Context ctx){
        try{
            if(ctx==null)return false;
            try{
                garantirDir(new File(DATA_DIR));
                garantirDir(new File(USER_DIR));
            }catch(IOException e){Log.w(TAG,"falha ao ajustar pastas do bootlogo",e);}
            String nome=ctx.getSharedPreferences("Painel",Context.MODE_PRIVATE)
                .getString("bootlogo.nome",null);
            if(nome==null||nome.isEmpty())return false;
            String atual=lerAtual();
            if(atual!=null&&new File(atual).isFile()){
                for(File f:listar())if(f.getName().equals(nome))return false;
            }
            File copia=lerCopiaDoBackup(ctx);
            if(copia==null)return false;
            Resultado r=aplicar(ctx,copia);
            Log.i(TAG,"logo restaurado do backup sync="+r.sync);
            return r.arquivos;
        }catch(Throwable t){
            Log.w(TAG,"reaplicar logo do backup",t);
            return false;
        }
    }

    static void converter(String src,File dst,int W,int H,int rot,boolean bgr)throws Exception{
        Bitmap bmp=decodificarArquivo(src);
        if(bmp==null)throw new Exception("decode error: "+src);
        Bitmap s1=Bitmap.createScaledBitmap(bmp,W*2,H*2,true);
        if(s1!=bmp)bmp.recycle();
        Bitmap s2=Bitmap.createScaledBitmap(s1,W,H,true);
        if(s2!=s1)s1.recycle();
        Bitmap fin=s2;
        if(rot!=0){
            fin=girar(s2,rot);
            if(fin!=s2)s2.recycle();
        }
        escreverPPM(fin,dst,bgr);
        fin.recycle();
    }

    static void escreverPPM(Bitmap bmp,File dst,boolean bgr)throws IOException{
        int w=bmp.getWidth(),h=bmp.getHeight();
        int[] px=new int[w*h];
        bmp.getPixels(px,0,w,0,0,w,h);
        int stride=w*3,pad=(4-(stride%4))%4;
        byte[] data=new byte[(stride+pad)*h];
        for(int i=0;i<px.length;i++){
            int idx=(i/w)*(stride+pad)+i%w*3,c=px[i];
            if(bgr){
                data[idx]=(byte)c;data[idx+1]=(byte)(c>>>8);data[idx+2]=(byte)(c>>>16);
            }else{
                data[idx]=(byte)(c>>>16);data[idx+1]=(byte)(c>>>8);data[idx+2]=(byte)c;
            }
        }
        prepararEscrita(dst);
        FileOutputStream out=new FileOutputStream(dst);
        out.write(("P3\n"+w+" "+h+"\n255\n").getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();out.getFD().sync();out.close();
        dst.setReadable(true,false);
    }

    static Bitmap girar(Bitmap bmp,int rot){
        int r=((rot%360)+360)%360;
        if(r==0)return bmp;
        Matrix m=new Matrix();
        m.postRotate(r,bmp.getWidth()/2f,bmp.getHeight()/2f);
        boolean troca=r==90||r==270;
        Bitmap out=Bitmap.createBitmap(troca?bmp.getHeight():bmp.getWidth(),troca?bmp.getWidth():bmp.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);
        c.drawBitmap(bmp,m,null);
        return out;
    }

    static int rotacaoDisplay(){
        try{
            Class<?> metazone=Class.forName("com.imotor.common.persist.Metazone");
            byte[] b=new byte[4];
            Object r=metazone.getMethod("readbinary",int.class,byte[].class,int.class).invoke(null,65571,b,4);
            if(r instanceof Number&&((Number)r).intValue()>0)return b[0]*90;
        }catch(Throwable ignored){}
        return 0;
    }

    static boolean dispararSync(){
        try{
            Class<?> sp=Class.forName("android.os.SystemProperties");
            sp.getMethod("set",String.class,String.class).invoke(null,"ctl.start","log_sync");
            return true;
        }catch(Throwable t){
            try{
                Process pr=Runtime.getRuntime().exec(new String[]{"setprop","ctl.start","log_sync"});
                return pr.waitFor()==0;
            }catch(Throwable t2){return false;}
        }
    }

    static void copiar(File src,File dst)throws IOException{
        prepararEscrita(dst);
        FileInputStream in=new FileInputStream(src);
        FileOutputStream out=new FileOutputStream(dst);
        byte[] buf=new byte[8192];
        int n;
        while((n=in.read(buf))>0)out.write(buf,0,n);
        out.flush();out.getFD().sync();out.close();in.close();
    }

    static void escreverTexto(File f,String s)throws IOException{
        prepararEscrita(f);
        FileOutputStream out=new FileOutputStream(f);
        out.write(s.getBytes(StandardCharsets.UTF_8));
        out.flush();out.getFD().sync();out.close();
        f.setReadable(true,false);
    }

    static void apagarRecursivo(File f){
        if(f.isDirectory()){
            File[] filhos=f.listFiles();
            if(filhos!=null)for(File c:filhos)apagarRecursivo(c);
        }
        f.delete();
    }
}
