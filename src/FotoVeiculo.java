package br.com.painel.auto;

import android.graphics.*;
import android.util.Log;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** A foto permanece fixa. Os sensores atualizam apenas a silhueta lateral. */
final class FotoVeiculo extends View {
    private static final Executor loader=Executors.newSingleThreadExecutor();
    private static volatile Bitmap foto;
    private final Paint imagem=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint sombra=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF destino=new RectF(-887,-449,887,438);

    FotoVeiculo(Painel host){
        super(host);
        sombra.setColor(0x44000000);
        setContentDescription("New Fiesta branco");
        if(foto==null)postDelayed(()->loader.execute(this::carregar),host.arranqueSeguro?1500:0);
    }

    private void carregar(){
        if(foto==null){
            try(InputStream in=getContext().getAssets().open("fiesta.png")){
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inSampleSize=2;
                foto=BitmapFactory.decodeStream(in,null,options);
            }catch(IOException e){Log.w("FotoVeiculo","Imagem indisponível",e);}
        }
        postInvalidate();
    }

    @Override protected void onDraw(Canvas canvas){
        Bitmap bmp=foto;
        if(bmp==null)return;
        canvas.save();
        canvas.translate(getWidth()*.5f,getHeight()*.5f);
        float escala=Math.min(getWidth()/1810f,getHeight()/940f);
        canvas.scale(escala,escala);
        canvas.drawOval(-810,241,775,425,sombra);
        canvas.drawBitmap(bmp,null,destino,imagem);
        canvas.restore();
    }
}
