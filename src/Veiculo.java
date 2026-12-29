package br.com.painel.auto;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

final class Veiculo {
    static final int BIND=72,CONFIG=73;
    final Painel p;
    AppWidgetHost host;
    AppWidgetManager manager;
    String error="";
    int pending=-1;
    ComponentName chosen;
    int step;
    Veiculo(Painel activity,Bundle saved){
        p=activity;
        try{
            manager=AppWidgetManager.getInstance(p);
            if(manager!=null)host=new AppWidgetHost(p,410);
        }catch(RuntimeException e){error=e.getClass().getSimpleName();}
        if(saved!=null){
            pending=saved.getInt("widgetPending",-1);
            step=saved.getInt("widgetStep",0);
            chosen=saved.getParcelable("widgetProvider");
        }else if(host!=null)try{
            for(int id:host.getAppWidgetIds())if(id!=current())discard(id);
        }catch(RuntimeException ignored){}
    }
    int current(){return p.prefs().getInt("vehicleWidget",-1);}
    void save(Bundle b){
        b.putInt("widgetPending",pending);b.putInt("widgetStep",step);b.putParcelable("widgetProvider",chosen);
    }
    void listen(boolean start){
        if(host==null||!start&&manager==null)return;
        try{if(start)host.startListening();else host.stopListening();}
        catch(RuntimeException e){error=e.getClass().getSimpleName();}
    }
    void discard(int id){
        if(id>0&&host!=null)try{host.deleteAppWidgetId(id);}catch(RuntimeException ignored){}
    }
    void cancel(String reason){
        if(pending!=current())discard(pending);
        pending=-1;chosen=null;step=0;
        Toast.makeText(p,reason,Toast.LENGTH_LONG).show();
    }
    static boolean vendor(String pkg){return pkg.startsWith("com.clw.")||pkg.startsWith("com.imotor.");}
    String title(AppWidgetProviderInfo data){
        CharSequence label=data.loadLabel(p.pm);
        return label==null?"Widget":label.toString();
    }
    List<AppWidgetProviderInfo> disponiveis(){
        List<AppWidgetProviderInfo> list=new ArrayList<>();
        if(host!=null)try{
            for(AppWidgetProviderInfo item:manager.getInstalledProviders()){
                if(item.provider!=null&&vendor(item.provider.getPackageName())&&
                    android.os.Process.myUserHandle().equals(item.getProfile()))list.add(item);
            }
        }catch(RuntimeException e){error=e.getClass().getSimpleName();}
        return list;
    }
    void menu(){
        List<AppWidgetProviderInfo> list=disponiveis();
        if(list.isEmpty()&&current()<1){
            Toast.makeText(p,"Nenhum widget disponível",Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<String> actions=new ArrayList<>();
        for(AppWidgetProviderInfo item:list)actions.add(title(item));
        if(current()>0)actions.add("Remover widget e restaurar atalhos");
        new AlertDialog.Builder(p).setTitle("Widgets do veículo")
            .setItems(actions.toArray(new String[0]),(d,index)->{
                if(index<list.size())bind(list.get(index));
                else{int old=current();p.prefs().edit().remove("vehicleWidget").apply();discard(old);p.home();}
            }).setNegativeButton("Cancelar",null).show();
    }
    void bind(AppWidgetProviderInfo item){
        if(host==null||pending>0)return;
        try{
            pending=host.allocateAppWidgetId();chosen=item.provider;
            if(pending<=0){cancel("A central não reservou o widget");return;}
            if(manager.bindAppWidgetIdIfAllowed(pending,chosen))configure();
            else{
                step=BIND;
                p.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pending)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,chosen),BIND);
            }
        }catch(RuntimeException e){cancel("Não foi possível vincular este widget");}
    }
    AppWidgetProviderInfo verified(){
        AppWidgetProviderInfo data=manager.getAppWidgetInfo(pending);
        return data!=null&&data.provider.equals(chosen)&&vendor(chosen.getPackageName())?data:null;
    }
    void configure(){
        AppWidgetProviderInfo data=verified();
        if(data==null){cancel("Widget indisponível");return;}
        if(data.configure==null){commit();return;}
        step=CONFIG;
        host.startAppWidgetConfigureActivityForResult(p,pending,0,CONFIG,null);
    }
    void result(int request,int result){
        if(pending<1||request!=step)return;
        if(result!=Activity.RESULT_OK){cancel("Vinculação cancelada");return;}
        try{if(request==BIND)configure();else commit();}
        catch(RuntimeException e){cancel("A configuração não foi concluída");}
    }
    void commit(){
        if(verified()==null){cancel("Widget não confirmado");return;}
        int old=current();p.prefs().edit().putInt("vehicleWidget",pending).apply();
        pending=-1;step=0;chosen=null;
        discard(old);p.home();
    }
    boolean render(){
        int id=current();
        if(host==null||id<1)return false;
        try{
            AppWidgetProviderInfo data=manager.getAppWidgetInfo(id);
            if(data==null||!vendor(data.provider.getPackageName()))return false;
            AppWidgetHostView view=host.createView(p,id,data);
            float density=p.getResources().getDisplayMetrics().density;
            int w=Math.round(p.u(528)/density),h=Math.round(p.u(356)/density);
            view.updateAppWidgetSize(null,w,h,w,h);
            p.place(view,736,250,528,356,p.tile);
            return true;
        }catch(RuntimeException e){error=e.getClass().getSimpleName();return false;}
    }
}
