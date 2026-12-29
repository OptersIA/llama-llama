package local.filtro.llamadas;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.service.notification.StatusBarNotification;

final class ResultNotice {
    private static final String CHANNEL="call-results";

    static boolean eligible(boolean audioStarted,boolean test,String category){
        return audioStarted && !test && !"Spam".equals(category) && !"Cobranza".equals(category);
    }
    /** Who hangs up or stays quiet is only kept in the list. */
    static boolean eligible(boolean audioStarted,boolean test,String category,boolean heardCaller){
        return eligible(audioStarted,test,category) && (heardCaller || !category.isEmpty());
    }
    static void clearServiceNotices(java.util.function.IntConsumer cancel){
        cancel.accept(PhoneService.NOTICE);
        cancel.accept(PhoneService.ERROR_NOTICE);
    }
    static int notificationId(String recordId){return 1024+Math.floorMod(recordId.hashCode(),Integer.MAX_VALUE-1024);}
    static void cancel(Context context,String id){
        context.getSystemService(NotificationManager.class).cancel(id,notificationId(id));
    }
    static void publish(Context context,String id,boolean update){
        if(context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        Records.Recent row=Records.get(context).result(id);
        if(row==null || !eligible(true,false,row.category())){cancel(context,id);return;}
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        int key=notificationId(id);
        if(update){
            boolean present=false;
            for(StatusBarNotification posted:manager.getActiveNotifications()){
                if(id.equals(posted.getTag()) && key==posted.getId()){present=true;break;}
            }
            if(!present)return;
        }
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Llamadas filtradas",NotificationManager.IMPORTANCE_LOW));
        Intent details=new Intent(context,RecordActivity.class)
                .setData(Uri.fromParts("filtro",id,null)).putExtra("id",id);
        PendingIntent open=PendingIntent.getActivity(context,0,details,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notice=new Notification.Builder(context,CHANNEL)
                .setSmallIcon(R.drawable.ic_phone).setContentTitle(row.displayNumber()+(row.label().isEmpty()?"":" · "+row.label()))
                .setContentText(row.summary()).setStyle(new Notification.BigTextStyle().bigText(row.summary()))
                .setWhen(row.started()).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build();
        manager.notify(id,key,notice);
    }
}
