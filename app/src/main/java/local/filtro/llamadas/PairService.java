package local.filtro.llamadas;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

/** The notification where the six digits are typed, over the phone's own Settings, and the pairing itself. */
public final class PairService extends Service {
    private static final String CHANNEL="filtro-vincular",CODE="codigo";
    private static final int ID=61;
    private boolean working;

    static void ask(Context c){show(c,"Escribe aquí los 6 números que ves en pantalla",true);}
    static void cancel(Context c){c.getSystemService(NotificationManager.class).cancel(ID);}
    private static void show(Context c,String text,boolean reply){c.getSystemService(NotificationManager.class).notify(ID,build(c,text,reply));}
    private static Notification build(Context c,String text,boolean reply){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Vincular con tu teléfono",NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null,null);channel.setShowBadge(false);
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Notification.Builder b=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_phone).setColor(Screen.BRAND)
                .setContentTitle("Vincular Llama llama").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(true).setOngoing(reply).setAutoCancel(!reply)
                .setContentIntent(PendingIntent.getActivity(c,4,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE));
        if(reply){
            // Mutable: Android writes the typed digits into it.
            PendingIntent send=PendingIntent.getForegroundService(c,0,new Intent(c,PairService.class),
                    PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null,"Escribir código",send)
                    .addRemoteInput(new RemoteInput.Builder(CODE).setLabel("6 números").build()).build());
        }
        return b.build();
    }
    /** The six digits, however they were spaced; empty when they are not six. */
    static String digits(CharSequence typed){
        String only=typed==null?"":typed.toString().replaceAll("[\\s-]","");
        return only.matches("[0-9]{6}")?only:"";
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        android.os.Bundle typed=intent==null?null:RemoteInput.getResultsFromIntent(intent);
        String code=digits(typed==null?null:typed.getCharSequence(CODE));
        String first=working || !code.isEmpty()?"Vinculando…":"Son 6 números. Escríbelos otra vez";
        try{startForeground(ID,build(this,first,!working && code.isEmpty()),ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);}
        catch(RuntimeException refused){Log.w("Filtro","pairing in the background",refused);show(this,first,code.isEmpty());}
        if(working)return START_NOT_STICKY;
        if(code.isEmpty()){finish(first,true);return START_NOT_STICKY;}
        working=true;
        LineAccess.init(this);
        Context app=getApplicationContext();
        new Thread(()->{
            String problem;
            boolean paired=false;
            try{
                AdbLink.pair(app,code);paired=true;
                show(app,"Código correcto. Conectando…",false);
                problem=AdbLink.restore(app,true);
            }catch(Exception | LinkageError e){
                Log.w("Filtro","pair",e);
                problem=e instanceof java.io.IOException && e.getMessage()!=null?e.getMessage():"No se pudo vincular. Inténtalo otra vez";
            }
            String said=problem;
            boolean askAgain=!paired;
            LineAccess.main.post(()->{
                working=false;
                if(!askAgain)LineAccess.restored(said);
                if(said.isEmpty()){
                    // The rest of what the shell can allow: floating window, background and autostart.
                    LineAccess.oneTapSetup(app,done->{});
                    finish("Listo. Toca aquí para terminar",false);
                }else finish(said,askAgain);
            });
        },"pair").start();
        return START_NOT_STICKY;
    }
    private void finish(String text,boolean reply){
        stopForeground(STOP_FOREGROUND_DETACH);show(this,text,reply);stopSelf();
    }
    @Override public void onTimeout(int startId){finish("Tardó demasiado. Abre un código nuevo y escríbelo aquí",true);}
}
