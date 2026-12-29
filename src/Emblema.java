package br.com.painel.auto;

import android.graphics.*;
import android.graphics.drawable.Drawable;

final class Emblema extends Drawable {
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final String key;
    private static final java.util.HashMap<String,Path> CACHE=new java.util.HashMap<>();
    Emblema(String key,int color){
        this.key=key;
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.6f);
        p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setColor(color);
    }
    public void draw(Canvas c){
        Rect b=getBounds();
        c.save();c.translate(b.left,b.top);c.scale(b.width()/48f,b.height()/48f);
        c.drawPath(caminho(key),p);c.restore();
    }
    static synchronized Path caminho(String key){
        Path path=CACHE.get(key);
        if(path==null){path=montar(key);CACHE.put(key,path);}
        return path;
    }
    static void linha(Path p,float x1,float y1,float x2,float y2){p.moveTo(x1,y1);p.lineTo(x2,y2);}
    static void circulo(Path p,float x,float y,float r){p.addCircle(x,y,r,Path.Direction.CW);}
    static void arco(Path p,float l,float t,float r,float b,float ini,float varr){p.addArc(new RectF(l,t,r,b),ini,varr);}
    static void cantos(Path p,float l,float t,float r,float b,float raio){p.addRoundRect(new RectF(l,t,r,b),raio,raio,Path.Direction.CW);}
    static void girar(Path destino,Path origem,int vezes,float passo){
        for(int i=0;i<vezes;i++){
            if(i==0)destino.addPath(origem);
            else{
                Path copia=new Path(origem);
                Matrix m=new Matrix();m.setRotate(i*passo,24,24);copia.transform(m);
                destino.addPath(copia);
            }
        }
    }
    static Path montar(String key){
        Path line=new Path();
        switch(key){
            case "Motor":
                linha(line,16,7,30,7);linha(line,23,7,23,13);
                linha(line,3,20,3,33);linha(line,3,26,9,26);
                line.moveTo(9,17);line.lineTo(14,17);line.lineTo(18,13);line.lineTo(32,13);
                line.lineTo(32,18);line.lineTo(37,18);line.lineTo(37,23);
                line.lineTo(41,19);line.lineTo(45,19);line.lineTo(45,35);
                line.lineTo(41,35);line.lineTo(37,31);line.lineTo(37,39);
                line.lineTo(20,39);line.lineTo(15,34);line.lineTo(9,34);line.close();break;
            case "Alerta":
                line.moveTo(24,5);line.lineTo(45,42);line.lineTo(3,42);line.close();
                linha(line,24,18,24,28);linha(line,24,34,24,35);break;
            case "Busca":
                circulo(line,20,20,14);linha(line,30,30,43,43);break;
            case "Check":
                line.moveTo(8,25);line.lineTo(19,36);line.lineTo(40,12);break;
            case "Teclado":
                for(int x=12;x<=36;x+=12)for(int y=12;y<=36;y+=12)circulo(line,x,y,2.2f);
                break;
            case "Mais":
                line.moveTo(24,10);line.lineTo(24,38);line.moveTo(10,24);line.lineTo(38,24);break;
            case "Menos":
                line.moveTo(10,24);line.lineTo(38,24);break;
            case "SetaCima":
                line.moveTo(12,30);line.lineTo(24,17);line.lineTo(36,30);break;
            case "ChevronEsq":
                line.moveTo(30,12);line.lineTo(18,24);line.lineTo(30,36);break;
            case "ChevronDir":
                line.moveTo(18,12);line.lineTo(30,24);line.lineTo(18,36);break;
            case "Anterior":
                line.moveTo(8,12);line.lineTo(8,36);
                line.moveTo(22,12);line.lineTo(14,24);line.lineTo(22,36);
                line.moveTo(36,12);line.lineTo(28,24);line.lineTo(36,36);break;
            case "Proximo":
                line.moveTo(40,12);line.lineTo(40,36);
                line.moveTo(12,12);line.lineTo(20,24);line.lineTo(12,36);
                line.moveTo(26,12);line.lineTo(34,24);line.lineTo(26,36);break;
            case "SetaBaixo":
                line.moveTo(12,18);line.lineTo(24,31);line.lineTo(36,18);break;
            case "FluxoVidro":
                line.moveTo(6,14);line.quadTo(24,4,42,14);
                line.lineTo(36,35);line.quadTo(24,30,12,35);line.close();
                for(int x=19;x<=29;x+=10){
                    line.moveTo(x,41);line.lineTo(x,18);
                    line.moveTo(x-3,22);line.lineTo(x,18);line.lineTo(x+3,22);
                }break;
            case "FluxoRosto":case "FluxoPes":
                circulo(line,35,9,5);
                line.moveTo(35,19);line.lineTo(31,30);line.lineTo(20,30);line.lineTo(15,41);
                int altura=key.equals("FluxoRosto")?19:30;
                line.moveTo(3,altura-6);line.lineTo(23,altura-6);
                line.moveTo(17,altura-12);line.lineTo(23,altura-6);line.lineTo(17,altura);
                break;
            case "Ar":
                for(int i=0;i<3;i++){
                    int y=16+8*i;
                    line.moveTo(6,y);line.cubicTo(14,y-6,20,y+6,28,y);line.cubicTo(33,y-4,38,y-2,43,y);
                }break;
            case "Pessoa":
                circulo(line,24,15,7);
                line.moveTo(10,42);line.cubicTo(10,26,38,26,38,42);break;
            case "Pes":
                line.moveTo(10,10);line.lineTo(38,38);
                line.moveTo(38,38);line.lineTo(38,24);
                line.moveTo(38,38);line.lineTo(24,38);break;
            case "AutoAr":
                circulo(line,24,24,16);
                line.moveTo(17,32);line.lineTo(24,14);line.lineTo(31,32);
                line.moveTo(20,26);line.lineTo(28,26);break;
            case "Neve":{
                Path floco=new Path();
                linha(floco,24,24,24,6);linha(floco,24,13,19,9);linha(floco,24,13,29,9);
                girar(line,floco,6,60);break;}
            case "Recircular":
                arco(line,8,8,40,40,200,120);
                arco(line,8,8,40,40,20,120);
                line.moveTo(32,9);line.lineTo(37,17);line.lineTo(27,18);
                line.moveTo(16,39);line.lineTo(11,31);line.lineTo(21,30);break;
            case "DesembDianteiro":
                for(int i=0;i<3;i++){
                    int x=14+10*i;
                    line.moveTo(x,8);line.cubicTo(x-5,16,x+5,24,x,40);
                }break;
            case "DesembTraseiro":
                cantos(line,8,12,40,36,5);
                line.moveTo(16,18);line.lineTo(16,30);
                line.moveTo(24,18);line.lineTo(24,30);
                line.moveTo(32,18);line.lineTo(32,30);break;
            case "Power":
                arco(line,10,10,38,38,-60,300);
                line.moveTo(24,8);line.lineTo(24,24);break;
            case "Termômetro":
                cantos(line,19,5,29,35,5);
                circulo(line,24,36,7);
                linha(line,24,14,24,30);break;
            case "Centro":{
                circulo(line,24,24,15);circulo(line,24,24,5);
                Path tick=new Path();linha(tick,24,2,24,9);
                girar(line,tick,4,90);break;}
            case "Ventilação":{
                circulo(line,24,24,4);
                Path asa=new Path();asa.moveTo(24,19);asa.cubicTo(6,1,42,-4,28,20);asa.close();
                girar(line,asa,4,90);break;}
            case "Telefone":
                line.moveTo(13,5);line.lineTo(19,16);line.lineTo(14,21);
                line.quadTo(18,30,27,34);line.lineTo(32,29);line.lineTo(43,35);
                line.quadTo(42,44,34,43);line.cubicTo(19,40,8,29,5,14);
                line.quadTo(4,6,13,5);line.close();break;
            case "Recentes":
                arco(line,6,6,42,42,210,314);
                line.moveTo(4,7);line.lineTo(5,17);line.lineTo(15,16);
                line.moveTo(24,13);line.lineTo(24,25);line.lineTo(32,30);break;
            case "Contatos":
                cantos(line,9,4,41,44,5);
                circulo(line,25,18,5);
                line.moveTo(16,34);line.cubicTo(16,25,34,25,34,34);
                for(int y=13;y<=35;y+=11)linha(line,5,y,12,y);break;
            case "Mapas":case "Navegação":
                line.moveTo(24,4);line.lineTo(41,43);line.lineTo(24,34);
                line.lineTo(7,43);line.close();break;
            case "Dia":{
                circulo(line,24,24,10);
                Path raio=new Path();linha(raio,24,3,24,8);
                girar(line,raio,8,45);break;}
            case "Volume":case "Mudo":
                line.moveTo(4,17);line.lineTo(13,17);line.lineTo(23,7);line.lineTo(23,41);line.lineTo(13,31);line.lineTo(4,31);line.close();
                if(key.equals("Mudo")){linha(line,30,17,43,31);linha(line,30,31,43,17);}
                else{arco(line,13,9,42,39,-52,104);arco(line,20,16,34,32,-52,104);}break;
            case "Tema":
                line.moveTo(28,5);line.cubicTo(3,0,0,40,23,43);
                line.quadTo(37,45,43,30);line.cubicTo(26,37,15,15,28,5);break;
            case "Início":
                line.moveTo(4,22);line.lineTo(24,5);line.lineTo(44,22);
                line.moveTo(10,18);line.lineTo(10,42);line.lineTo(20,42);line.lineTo(20,29);
                line.lineTo(28,29);line.lineTo(28,42);line.lineTo(38,42);line.lineTo(38,18);break;
            case "Rádio":
                cantos(line,4,14,44,41,5);linha(line,9,14,34,4);
                circulo(line,16,28,6);linha(line,29,25,38,25);linha(line,29,31,38,31);break;
            case "Bluetooth":
                line.moveTo(11,12);line.lineTo(35,35);line.lineTo(23,45);
                line.lineTo(23,3);line.lineTo(35,13);line.lineTo(11,36);break;
            case "BluetoothConectado":
                line.moveTo(11,12);line.lineTo(35,35);line.lineTo(23,45);
                line.lineTo(23,3);line.lineTo(35,13);line.lineTo(11,36);
                circulo(line,38,37,7);break;
            case "Play":
                line.moveTo(16,8);line.lineTo(38,24);line.lineTo(16,40);line.close();break;
            case "Pause":
                line.moveTo(17,9);line.lineTo(17,39);
                line.moveTo(31,9);line.lineTo(31,39);break;
            case "Aleatorio":
                line.moveTo(6,15);line.lineTo(19,15);line.lineTo(31,33);line.lineTo(41,33);
                line.moveTo(36,28);line.lineTo(41,33);line.lineTo(36,38);
                line.moveTo(6,33);line.lineTo(19,33);line.lineTo(31,15);line.lineTo(41,15);
                line.moveTo(36,10);line.lineTo(41,15);line.lineTo(36,20);break;
            case "Repetir":
                line.moveTo(12,16);line.lineTo(36,16);
                line.moveTo(31,10);line.lineTo(36,16);line.lineTo(31,22);
                line.moveTo(36,16);line.lineTo(36,32);line.lineTo(12,32);
                line.moveTo(17,26);line.lineTo(12,32);line.lineTo(17,38);break;
            case "RepetirUm":
                line.moveTo(12,14);line.lineTo(36,14);
                line.moveTo(31,8);line.lineTo(36,14);line.lineTo(31,20);
                line.moveTo(36,14);line.lineTo(36,34);line.lineTo(12,34);
                line.moveTo(17,28);line.lineTo(12,34);line.lineTo(17,40);
                line.moveTo(22,30);line.lineTo(22,18);line.moveTo(19,20);line.lineTo(22,18);break;
            case "Música":
                line.moveTo(17,35);line.lineTo(17,11);line.lineTo(40,5);line.lineTo(40,30);
                line.addOval(new RectF(5,30,17,41),Path.Direction.CW);
                line.addOval(new RectF(28,25,40,36),Path.Direction.CW);break;
            case "Climatização":{
                Path baixo=new Path();
                linha(baixo,24,24,24,3);linha(baixo,24,13,18,7);linha(baixo,24,13,30,7);
                girar(line,baixo,6,60);break;}
            case "Aplicativos":
                for(int x=6;x<40;x+=21)for(int y=6;y<40;y+=21)cantos(line,x,y,x+14,y+14,3);
                break;
            case "Ajustes":
                for(int i=0;i<3;i++){
                    int y=10+14*i,x=i==1?31:16;
                    linha(line,5,y,x-5,y);linha(line,x+5,y,43,y);circulo(line,x,y,4);
                }break;
            case "Veículo":
                line.moveTo(5,31);line.lineTo(5,24);line.lineTo(11,22);line.lineTo(16,12);
                line.lineTo(32,12);line.lineTo(37,22);line.lineTo(43,24);line.lineTo(43,31);
                line.close();
                circulo(line,14,32,6);circulo(line,34,32,6);break;
            case "CarPlay":
                cantos(line,11,3,37,45,5);
                linha(line,20,8,28,8);linha(line,21,40,27,40);break;
            case "Android Auto":
                cantos(line,4,21,44,36,4);
                linha(line,8,21,13,10);linha(line,13,10,35,10);linha(line,35,10,40,21);
                linha(line,10,28,15,28);linha(line,33,28,38,28);
                linha(line,9,36,9,40);linha(line,39,36,39,40);break;
            case "Spotify":
                circulo(line,24,24,20);
                for(int i=0;i<3;i++){
                    line.moveTo(11+2*i,17+7*i);line.quadTo(24,13+7*i,37-2*i,20+7*i);
                }
                break;
            case "Continuar":
                circulo(line,24,24,19);
                line.moveTo(20,17);line.lineTo(31,24);line.lineTo(20,31);line.close();break;
            default:
                line.moveTo(24,45);line.cubicTo(21,40,8,28,8,18);
                line.cubicTo(8,-2,40,-2,40,18);line.cubicTo(40,28,27,40,24,45);
                circulo(line,24,18,6);
        }
        return line;
    }
    public void setAlpha(int a){p.setAlpha(a);}
    public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
