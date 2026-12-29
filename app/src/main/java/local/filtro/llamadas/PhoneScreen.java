package local.filtro.llamadas;

import android.app.Activity;
import android.os.Bundle;
import android.telecom.TelecomManager;

/** Shows nothing of its own: brings the phone app's call screen forward. */
public final class PhoneScreen extends Activity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        try{getSystemService(TelecomManager.class).showInCallScreen(false);}
        catch(SecurityException refused){android.util.Log.w("Filtro","call screen",refused);}
        finish();
    }
}
