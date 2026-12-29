package br.com.painel.auto;
import android.graphics.*;
import android.graphics.drawable.Drawable;

final class Silhueta extends Drawable{
    final int portas;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    Silhueta(int bits){portas=bits;}
    public void draw(Canvas c){
        Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/80f,b.height()/96f);
        p.setColor(0xffc2d2e8);c.drawRoundRect(20,4,60,92,15,15,p);
        p.setColor(0xff374f71);c.drawRoundRect(23,23,57,74,9,9,p);
        p.setColor(0xffecf2fc);c.drawRoundRect(26,35,54,65,5,5,p);
        p.setColor(0xffe44242);
        for(int i=0;i<4;i++)if((portas&(1<<i))!=0){
            boolean left=i%2==0;float x=left?20:60,y=i<2?27:50;
            c.save();c.rotate(left?46:-46,x,y);c.drawRoundRect(x-3,y,x+3,y+23,3,3,p);c.restore();
        }
        if((portas&AvisoPorta.MALA)!=0)c.drawRoundRect(22,85,58,95,4,4,p);
        c.restore();
    }
    public void setAlpha(int alpha){p.setAlpha(alpha);}
    public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
