package local.filtro.llamadas;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

/** Brings the helper back by itself when it is gone, as after a restart of the phone, on the first Wi-Fi where Android does not ask. */
public final class RelinkJob extends JobService {
    private static final int ID=7,NOTICE=77,TRIES=3;
    private static final String CHANNEL="filtro-pausa",COUNT="relinkTries",TOLD="relinkTold";

    static void schedule(Context app){
        app.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(ID,new ComponentName(app,RelinkJob.class))
                .setRequiredNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED).build())
                .setBackoffCriteria(30_000,JobInfo.BACKOFF_POLICY_LINEAR).setPersisted(true).build());
    }
    /** A call has gone by without the filter. Nobody sees the helper go while Android has the app closed: only now is it missed. */
    static void missed(Context app){
        Config config=new Config(app);
        if(!config.linked() || !config.auto())return;
        // After three failures it is up to the owner. Until then it starts now: a try left over from another time may be hours away.
        if(config.prefs.getInt(COUNT,0)<TRIES && !LineAccess.restoring())schedule(app);
        if(!KnownWifi.connected(app))paused(app); // Without one the job does not even start.
    }
    static void cancel(Context app){
        app.getSystemService(JobScheduler.class).cancel(ID);done(app);
    }
    /** The line is back: nothing left to retry or to tell. */
    static void done(Context app){
        new Config(app).prefs.edit().remove(COUNT).remove(TOLD).apply();
        app.getSystemService(NotificationManager.class).cancel(NOTICE);
    }
    @Override public boolean onStartJob(JobParameters job){
        LineAccess.init(this);
        Config config=new Config(this);
        if(!config.linked() || LineAccess.line!=null || LineAccess.restoring())return false;
        LineAccess.restore(false,problem->{
            // It may also have answered a moment too late for this try.
            if(problem.isEmpty() || LineAccess.line!=null || LineAccess.connecting()){jobFinished(job,LineAccess.connecting());return;}
            if(AdbLink.NEEDS_YOU.equals(problem) || AdbLink.NO_WIFI.equals(problem)){
                // Not here, but maybe on the next Wi-Fi. Looking again costs nothing and shows nothing.
                if(config.auto())paused(this);
                jobFinished(job,config.linked());return;
            }
            int tries=config.prefs.getInt(COUNT,0)+1;
            config.prefs.edit().putInt(COUNT,tries).apply();
            boolean again=tries<TRIES && config.linked();
            if(!again && config.auto())paused(this);
            jobFinished(job,again);
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters job){return true;}

    /** Once each time the filter stops, no matter how many tries follow. */
    static void paused(Context app){
        Config config=new Config(app);
        if(config.prefs.getBoolean(TOLD,false))return;
        config.prefs.edit().putBoolean(TOLD,true).apply();
        NotificationManager nm=app.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Filtro en pausa",NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(NOTICE,new Notification.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_phone)
                .setContentTitle("El filtro está en pausa").setContentText("Ábreme con Wi-Fi para reconectar. Tus llamadas suenan normal.")
                .setContentIntent(PendingIntent.getActivity(app,3,new Intent(app,MainActivity.class),PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build());
    }

    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent){
            if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
            Context app=c.getApplicationContext();
            Config config=new Config(app);
            if(!config.linked())return;
            config.prefs.edit().remove(COUNT).remove(TOLD).apply();
            schedule(app);
            if(!config.auto())return;
            // Since Android 15 this also comes without a restart, when the app is opened after a forced stop: the helper may still be there.
            PendingResult busy=goAsync();
            new Thread(()->{
                boolean there=AdbLink.knock();
                LineAccess.main.post(()->{if(!there)paused(app);busy.finish();});
            },"boot-look").start();
        }
    }
}
