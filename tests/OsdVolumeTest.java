package br.com.painel.auto;

import android.media.AudioManager;
import android.view.KeyEvent;

public class OsdVolumeTest {
    public static void main(String[] args){
        for(int i=-1;i<=1024;i++){
            boolean volume=i==24||i==25||i==164;
            assert OsdVolume.tecla(i)==volume;
            if(!volume)assert OsdVolume.ajuste(i)==AudioManager.ADJUST_SAME;
            assert !OsdVolume.interesse(i); // Sem serviço conectado, a central trata as teclas.
        }
        assert OsdVolume.ajuste(KeyEvent.KEYCODE_VOLUME_UP)==AudioManager.ADJUST_RAISE;
        assert OsdVolume.ajuste(KeyEvent.KEYCODE_VOLUME_DOWN)==AudioManager.ADJUST_LOWER;
        assert OsdVolume.ajuste(KeyEvent.KEYCODE_VOLUME_MUTE)==AudioManager.ADJUST_TOGGLE_MUTE;
        assert OsdVolume.fracao(5,30,false)==1f/6f;
        assert OsdVolume.fracao(30,30,false)==1f;
        assert OsdVolume.fracao(40,30,false)==1f;
        assert OsdVolume.fracao(4,30,true)==0f;
        assert OsdVolume.fracao(-1,30,false)==0f;
        assert OsdVolume.fracao(5,0,false)==0f;
        System.out.println("Teclas, mudo e escala de volume OK");
    }
}
