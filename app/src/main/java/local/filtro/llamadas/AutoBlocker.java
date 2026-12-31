package local.filtro.llamadas;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

/**
 * Samsung's «Bloqueador automático». While it is on the phone turns debugging off, and the helper goes with it.
 * Samsung documents neither its page nor where it keeps its state: a phone that does not tell is asked, never guessed.
 */
final class AutoBlocker {
    /** {@code BACK_SOON}: off, but set to turn itself on again, which One UI does after half an hour. */
    enum State{OFF,BACK_SOON,ON,NO_TELLING}
    /** What the phone was answering when the owner said that it is off: that answer is worth nothing here. */
    private static volatile State denied;
    private AutoBlocker(){}

    static State state(Context c){
        State now=read(c);
        return now==denied?State.OFF:now;
    }
    static boolean on(Context c){return state(c)==State.ON;}
    static void saidOff(Context c){denied=read(c);}

    private static State read(Context c){
        return "samsung".equalsIgnoreCase(Build.MANUFACTURER)
                ?read(kept(c,"rampart_main_switch_enabled"),kept(c,"rampart_auto_enabled_switch_enabled")):State.OFF;
    }
    static State read(String blocker,String returns){
        return "1".equals(blocker)?State.ON:!"0".equals(blocker)?State.NO_TELLING:"1".equals(returns)?State.BACK_SOON:State.OFF;
    }
    private static String kept(Context c,String name){
        try{return Settings.Secure.getString(c.getContentResolver(),name);}
        catch(RuntimeException notForApps){return null;}
    }
    /** Its own page. Where it does not open, it is under "Seguridad y privacidad". */
    static Intent page(){return new Intent().setClassName("com.samsung.android.rampart","com.samsung.android.rampart.ui.MainSettingActivity");}
    /** For the diagnosis: empty on every other phone. */
    static String told(Context c){
        return "samsung".equalsIgnoreCase(Build.MANUFACTURER)?"\nBloqueador automático: "+switch(read(c)){
            case ON->"encendido";case BACK_SOON->"apagado, pero se enciende solo";case OFF->"apagado";default->"no se pudo leer";}:"";
    }
}
