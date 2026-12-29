package local.filtro.llamadas;
import android.content.*;
public final class PhoneAction extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent) {
        PhoneService p=PhoneService.current;
        if(p!=null)p.action(intent.getAction(),intent.getStringExtra("id"));
    }
}
