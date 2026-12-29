package local.filtro.llamadas;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;

/** All that this app makes heard or felt because of a call. */
final class Bell {
    static final int NOTICE=704;
    private static final long TAP_MS=180;
    private static final String CHANNEL="filtro-timbre";
    private static boolean ringing;
    private Bell(){}

    /** One short tap: whoever calls has said who they are. False when the phone is in silent mode. */
    static boolean tap(Context c){return feel(c,VibrationEffect.createOneShot(TAP_MS,VibrationEffect.DEFAULT_AMPLITUDE),VibrationAttributes.USAGE_COMMUNICATION_REQUEST);}
    /** The owner never heard this call and now has to take it. */
    static void shake(Context c){feel(c,VibrationEffect.createWaveform(new long[]{0,500,250,500,250,500},-1),VibrationAttributes.USAGE_RINGTONE);}
    private static boolean feel(Context c,VibrationEffect effect,int usage){
        if(c.getSystemService(AudioManager.class).getRingerMode()==AudioManager.RINGER_MODE_SILENT)return false;
        c.getSystemService(VibratorManager.class).getDefaultVibrator().vibrate(effect,VibrationAttributes.createForUsage(usage));
        return true;
    }

    private static NotificationManager manager(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Llamadas que no pude filtrar",NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Suena como tu teléfono cuando callé una llamada y luego no pude contestarla");
        channel.setSound(Settings.System.DEFAULT_RINGTONE_URI,new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        channel.enableVibration(true);channel.setVibrationPattern(new long[]{0,1000,1000});
        nm.createNotificationChannel(channel);
        return nm;
    }
    /** Without a way to make the phone ring after all, no call may be kept quiet. */
    static boolean works(Context c){
        NotificationManager nm=manager(c);
        NotificationChannel own=nm.getNotificationChannel(CHANNEL);
        return nm.areNotificationsEnabled() && own!=null && own.getImportance()>=NotificationManager.IMPORTANCE_DEFAULT;
    }
    static boolean ringing(){return ringing;}
    /**
     * Rings until {@link #stop}. It is a notice and not a player: Android 17 mutes what an app plays from the
     * background, and this way the volume, the vibration and "No molestar" are those of any other call.
     * @param answer and decline what the buttons do, or null when this app cannot act on the call. Since Android 16
     *               only a notice with those buttons uses the volume of calls; any other uses that of notices.
     */
    static void ring(Context c,String who,String why,PendingIntent answer,PendingIntent decline){
        NotificationManager nm=manager(c);
        ringing=true;
        if(answer!=null && decline!=null){
            try{
                nm.notify(NOTICE,insistent(notice(c,who,why).setFullScreenIntent(phoneScreen(c),true)
                        .setStyle(Notification.CallStyle.forIncomingCall(new Person.Builder().setName(who).setImportant(true).build(),decline,answer))));
                return;
            }catch(RuntimeException refused){android.util.Log.w("Filtro","call notice refused",refused);}
        }
        nm.notify(NOTICE,insistent(notice(c,who,why)));
    }
    static void ring(Context c,String who,String why){ring(c,who,why,null,null);}
    private static PendingIntent phoneScreen(Context c){
        return PendingIntent.getActivity(c,1,new Intent(c,PhoneScreen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),PendingIntent.FLAG_IMMUTABLE);
    }
    private static Notification.Builder notice(Context c,String who,String why){
        return new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_phone)
                .setContentTitle("Te llama "+who).setContentText("No pude filtrarla: "+why)
                .setCategory(Notification.CATEGORY_CALL) // While the phone rings, only calls may make a sound.
                .setContentIntent(phoneScreen(c))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true).setTimeoutAfter(60_000);
    }
    private static Notification insistent(Notification.Builder b){
        Notification notice=b.build();
        notice.flags|=Notification.FLAG_INSISTENT;
        return notice;
    }
    static void stop(Context c){
        if(!ringing)return;
        ringing=false;
        c.getSystemService(NotificationManager.class).cancel(NOTICE);
    }
}
