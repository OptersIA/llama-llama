package local.filtro.llamadas;

import android.app.*;
import android.app.job.*;
import android.content.*;

/** Looks for a new version once a day, also for an owner who never opens the app, and tells about each one once and without a sound. */
public final class NewVersionJob extends JobService {
    private static final int ID=8,NOTICE=78,TRIES=3;
    private static final long DAY=24*60*60_000L,MARGIN=3*60*60_000L,AGAIN=10*60_000L;
    private static final String CHANNEL="version-nueva",TOLD="latestTold",FAILED="latestFailed";
    /** Extra for {@link MainActivity}: the owner touched the notice. */
    static final String TOUCHED="newVersion";

    static void schedule(Context app){
        JobScheduler jobs=app.getSystemService(JobScheduler.class);
        if(jobs.getPendingJob(ID)==null)jobs.schedule(new JobInfo.Builder(ID,new ComponentName(app,NewVersionJob.class))
                .setPeriodic(DAY,MARGIN).setBackoffCriteria(AGAIN,JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }
    @Override public boolean onStartJob(JobParameters job){
        // Twelve hours: after a day when it ran late, the next one comes soon. Posted: with the app open, its own screen says it first.
        if(NewVersion.look(this,12,answered->LineAccess.main.post(()->{tell(this);jobFinished(job,again(answered));})))return true;
        tell(this);return again(true);
    }
    @Override public boolean onStopJob(JobParameters job){return again(false);}
    /** Without an answer it tries twice more, ten and thirty minutes later, and leaves it for the next day. */
    private boolean again(boolean answered){
        SharedPreferences prefs=new Config(this).prefs;
        int failed=answered?0:(prefs.getInt(FAILED,0)+1)%TRIES;
        prefs.edit().putInt(FAILED,failed).apply();
        return failed>0;
    }

    private static void tell(Context app){
        NotificationManager nm=app.getSystemService(NotificationManager.class);
        SharedPreferences prefs=new Config(app).prefs;
        NewVersion.Release latest=NewVersion.offered(app);
        if(latest==null){nm.cancel(NOTICE);return;} // Installed by now, or withdrawn.
        if(latest.name().equals(prefs.getString(TOLD,"")) || !nm.areNotificationsEnabled())return;
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Versión nueva",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);nm.createNotificationChannel(channel);
        nm.notify(NOTICE,new Notification.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_phone)
                .setContentTitle("Hay versión nueva").setContentText("Toca para descargar la "+latest.name())
                .setContentIntent(PendingIntent.getActivity(app,5,new Intent(app,MainActivity.class).putExtra(TOUCHED,true)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).setLocalOnly(true).build());
        prefs.edit().putString(TOLD,latest.name()).apply();
    }
    /** The owner has it on the app's own screen: no notice is needed any more. */
    static void seen(Context app,NewVersion.Release latest){
        new Config(app).prefs.edit().putString(TOLD,latest.name()).apply();
        app.getSystemService(NotificationManager.class).cancel(NOTICE);
    }
}
