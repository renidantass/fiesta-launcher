package br.com.painel.auto;
import java.io.*;
import java.nio.*;
import java.nio.channels.*;
import java.util.*;
import java.util.zip.*;

final class BaseSP {
    final FileChannel file;
    final long base;
    final int[] ids,offsets,sizes,raw;
    static final int WORLD=1<<27;
    BaseSP(FileChannel f,long offset)throws IOException{
        file=f;base=offset;
        ByteBuffer header=read(0,8);
        if(header.getInt()!=0x53503031)throw new IOException("SP");
        int n=header.getInt();
        if(n<=0||n>200000)throw new IOException("Índice");
        ids=new int[n];offsets=new int[n];sizes=new int[n];raw=new int[n];
        ByteBuffer b=read(8,n*16);
        for(int i=0;i<n;i++){
            ids[i]=b.getInt();offsets[i]=b.getInt();sizes[i]=b.getInt();raw[i]=b.getInt();
        }
    }
    ByteBuffer read(int pos,int size)throws IOException{
        ByteBuffer b=ByteBuffer.allocate(size);
        while(b.hasRemaining())if(file.read(b,base+pos+b.position())<=0)throw new EOFException();
        b.rewind();return b;
    }
    final java.util.LinkedHashMap<Integer,byte[]> cache=new java.util.LinkedHashMap<>(16,0.75f,true);
    long cacheBytes;
    byte[] cell(int z,int x,int y)throws IOException{
        int id=(z<<27)|(x<<14)|y;
        synchronized(cache){byte[] pronta=cache.get(id);if(pronta!=null)return pronta;}
        int i=Arrays.binarySearch(ids,id);
        if(i<0)return null;
        if(raw[i]>16000000||sizes[i]>16000000)throw new IOException("Área muito grande");
        byte[] data=new byte[raw[i]];
        try(DataInputStream in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(read(offsets[i],sizes[i]).array())))){
            in.readFully(data);
        }
        synchronized(cache){
            cache.put(id,data);cacheBytes+=data.length;
            java.util.Iterator<java.util.Map.Entry<Integer,byte[]>> it=cache.entrySet().iterator();
            while(cacheBytes>8_000_000&&it.hasNext()){cacheBytes-=it.next().getValue().length;it.remove();}
        }
        return data;
    }
}
