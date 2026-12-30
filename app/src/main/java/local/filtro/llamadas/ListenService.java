package local.filtro.llamadas;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

/**
 * Android only lets an app use speech recognition from the background while it runs a service of type
 * "microphone", even though the audio here comes from the call and not from the microphone. It runs
 * only while a call is being filtered.
 */
public final class ListenService extends Service {
    private static final int ID=703;
    private static final String CHANNEL="filtro-activo";
    private static ListenService running;
    /** The text is complete and only the owner's decision is missing. Main thread. */
    static void heard(){
        if(running!=null)running.getSystemService(NotificationManager.class).notify(ID,running.notice("Esperando tu decisión"));
    }
    private Notification notice(String what){
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_phone).setContentTitle(what).setOngoing(true).build();
    }
    /** Never stops it before it has shown itself: Android closes the whole app for that. Main thread. */
    static void stop(){if(running!=null)running.stopSelf();}
    @Override public void onDestroy(){if(running==this)running=null;super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL,"Filtro en marcha",NotificationManager.IMPORTANCE_LOW));
        Notification notice=notice("Pasando la llamada a texto");
        try{startForeground(ID,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);}
        catch(RuntimeException refused){
            Log.w("Filtro","microphone service refused",refused);
            // A started foreground service has to show itself once, or Android closes the whole app.
            try{startForeground(ID,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);}
            catch(RuntimeException e){Log.w("Filtro","short service refused",e);}
            stopSelf();return START_NOT_STICKY;
        }
        running=this;
        // The call may already be over by the time the shell's request arrives.
        PhoneService phone=PhoneService.current;
        if(phone==null || !phone.wantsListening())stopSelf();
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId){stopSelf();}
}
