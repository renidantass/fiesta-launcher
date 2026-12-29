package br.com.painel.auto;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
public class BaseSPTest {
    public static void main(String[] args)throws Exception{
        try(FileInputStream f=new FileInputStream(args[0])){
            BaseSP db=new BaseSP(f.getChannel(),0);
            int max=0;
            for(int i=0;i<db.ids.length;i++){
                if(i>0)assert db.ids[i]>db.ids[i-1];
                assert db.offsets[i]+db.sizes[i]<=f.getChannel().size();
                max=Math.max(max,db.raw[i]);
            }
            assert max<16000000;
            int n=0;
            for(String l:Files.readAllLines(Paths.get(args[1]))){
                String[] v=l.split("\t");int x=Integer.parseInt(v[1]),y=Integer.parseInt(v[2]);
                byte[] cell=db.cell(14,x>>13,y>>13);assert cell!=null:l;
                ByteBuffer b=ByteBuffer.wrap(cell);boolean found=false;
                while(b.hasRemaining()){
                    int k=b.get()&255,len=b.get()&255,m=b.get()&255;
                    byte[] name=new byte[len];b.get(name);
                    if(k>=10&&v[0].equals(new String(name,"UTF-8")))found=true;
                    b.position(b.position()+m*8);
                }
                assert found:l;n++;
                if(Arrays.asList("São Paulo","Campinas","Ribeirão Preto","Santos","Presidente Prudente","Registro","Bauru").contains(v[0]))System.out.println(l+" OK");
            }
            System.out.println(n+" localidades OK, blocos "+db.ids.length+", máximo "+max);
        }
    }
}
