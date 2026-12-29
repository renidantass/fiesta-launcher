package br.com.painel.auto;

import android.car.Car;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import static android.car.VehiclePropertyIds.*;
import java.util.*;

final class Carro implements CarPropertyManager.CarPropertyEventCallback, Runnable {
    Car car;
    CarPropertyManager manager;
    final Painel p;
    final Set<Integer> doors=new TreeSet<>();
    String temp="",fan="";
    Carro(Painel host){p=host;}
    static Runnable connect(Painel p){
        Carro c=new Carro(p);
        try{
            c.car=Car.createCar(p);
            if(c.car==null)return c;
            c.manager=(CarPropertyManager)c.car.getCarManager(Car.PROPERTY_SERVICE);
            for(int id:new int[]{DOOR_POS,HVAC_TEMPERATURE_SET,HVAC_FAN_SPEED,ENGINE_RPM}){
                try{
                    if(c.manager.registerCallback(c,id,id==ENGINE_RPM?5f:0f)){
                        if(id==DOOR_POS)p.hasDoors=true;
                    }
                }catch(RuntimeException ignored){}
            }
        }catch(RuntimeException ignored){}
        return c;
    }
    public void run(){
        try{if(manager!=null)manager.unregisterCallback(this);}
        finally{if(car!=null)car.disconnect();}
    }
    public void onErrorEvent(int id,int area){if(id==ENGINE_RPM&&p.contaGiros!=null)p.contaGiros.atualizar(-1);if(id==DOOR_POS){doors.remove(area);refresh();}}
    void refresh(){
        int mask=0;
        for(int area:doors){
            switch(area){
                case 1:mask|=1;break;
                case 4:mask|=2;break;
                case 16:mask|=4;break;
                case 64:mask|=8;break;
                case 536870912:mask|=AvisoPorta.MALA;break;
                default:mask|=AvisoPorta.GENERICA;
            }
        }
        p.portasApi=mask;p.showDoors();
    }
    public void onChangeEvent(CarPropertyValue v){
        int id=v.getPropertyId(),area=v.getAreaId();
        if(v.getStatus()!=0||!(v.getValue() instanceof Number)){onErrorEvent(id,area);return;}
        Number value=(Number)v.getValue();
        if(id==ENGINE_RPM){
            float rpm=value.floatValue();
            if(p.contaGiros!=null)p.contaGiros.atualizar(rpm>=0&&rpm<10000?Math.round(rpm):-1);
            return;
        }
        if(id==DOOR_POS){
            if(value.intValue()>0)doors.add(area);else doors.remove(area);
            refresh();
        }else{
            if(id==HVAC_TEMPERATURE_SET)temp=String.format(Locale.getDefault(),"%.1f °C",value.floatValue());
            if(id==HVAC_FAN_SPEED)fan=String.valueOf(value.intValue());
            p.tempApi=temp;p.fanApi=fan;p.refreshAir();
        }
    }
}
