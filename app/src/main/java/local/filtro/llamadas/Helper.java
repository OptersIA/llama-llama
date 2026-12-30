package local.filtro.llamadas;

import android.content.AttributionSource;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.*;
import android.util.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * The part of the app that runs as the phone's shell, the only one Android lets hear and speak into a call.
 * {@link AdbLink} starts it from the app's own package with app_process. It hands {@link AudioUserService} to the app
 * through {@link LinkProvider}, does so again whenever the app knocks, and ends when the app is removed.
 */
public final class Helper {
    static final int PORT=28519;
    static final String PACKAGE="local.filtro.llamadas",METHOD="line";
    private static final long CHECK_MS=15_000;
    private static Context system;
    private static AudioUserService line;
    private static byte[] signer;
    private static long installed;
    private static int missing;
    private static volatile IBinder client;
    private static IBinder.DeathRecipient clientDeath;
    private Helper(){}

    public static void main(String[] args){
        try{
            if(android.os.Process.myUid()!=android.os.Process.SHELL_UID)throw new IllegalStateException("not the shell");
            if(Looper.getMainLooper()==null)Looper.prepareMainLooper();
            awaitFramework();
            system=systemContext();
            PackageInfo info=info();
            signer=signature(info);installed=info.lastUpdateTime;
            ServerSocket door=door();
            line=new AudioUserService(system);
            watchFramework();
            // A worker that fails must not take the line down with it; the main thread does.
            Thread main=Thread.currentThread();
            Thread.setDefaultUncaughtExceptionHandler((thread,error)->{say("uncaught on "+thread.getName(),error);if(thread==main)System.exit(1);});
            daemon("knock",()->answer(door));
            daemon("care",Helper::care);
            say("ready",null);
            daemon("greet",Helper::greet);
            Looper.loop();
        }catch(Throwable t){say("ended",t);}
        System.exit(1);
    }
    private static void daemon(String name,Runnable work){Thread t=new Thread(work,name);t.setDaemon(true);t.start();}
    private static void say(String what,Throwable error){
        System.out.println(what+(error==null?"":": "+Log.getStackTraceString(error)));System.out.flush();
        Log.i("FiltroAyudante",what,error);
    }

    @android.annotation.SuppressLint({"PrivateApi","DiscouragedPrivateApi"}) // A bare app_process has no other way to a Context.
    private static Context systemContext() throws ReflectiveOperationException {
        Class<?> type=Class.forName("android.app.ActivityThread");
        Object thread=type.getMethod("systemMain").invoke(null);
        return (Context)type.getMethod("getSystemContext").invoke(thread);
    }
    /** The one before may need a moment to let the port go. */
    private static ServerSocket door() throws IOException {
        for(int i=0;;i++){
            ServerSocket socket=new ServerSocket();
            try{socket.setReuseAddress(true);socket.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}),PORT),4);return socket;}
            catch(IOException busy){socket.close();if(i>=40)throw busy;SystemClock.sleep(250);}
        }
    }
    /** A knock carries nothing and gets nothing back: the line only ever goes to this app's own provider. */
    private static void answer(ServerSocket door){
        while(true){
            try{door.accept().close();}
            catch(IOException e){say("knock",e);SystemClock.sleep(1000);continue;}
            try{announce();}catch(Throwable t){say("announce",t);}
            SystemClock.sleep(200);
        }
    }

    /** Right after an update the phone may not let the app start. It gets some more tries; then the line waits for its knock. */
    private static void greet(){
        for(int i=0;client==null;i++){
            try{announce();return;}
            catch(Throwable t){
                say("announce",t);
                if(i==5){
                    if(!(t instanceof IllegalStateException))System.exit(1); // Not about the app: it would never work.
                    return;
                }
            }
            SystemClock.sleep(60_000);
        }
    }

    private static PackageInfo info() throws PackageManager.NameNotFoundException {
        return system.getPackageManager().getPackageInfo(PACKAGE,PackageManager.GET_SIGNING_CERTIFICATES);
    }
    private static byte[] signature(PackageInfo info){return info.signingInfo.getApkContentsSigners()[0].toByteArray();}

    /** True while the app this helper came from is still the one installed. Ends or renews this process otherwise. */
    private static synchronized boolean current(){
        PackageInfo info;
        try{info=info();missing=0;}
        catch(PackageManager.NameNotFoundException e){
            // Twice in a row: an update may take it away for an instant.
            if(++missing>=2){say("app removed",null);System.exit(0);}
            return false;
        }
        if(!Arrays.equals(signer,signature(info))){say("another app took the name",null);System.exit(0);}
        if(info.lastUpdateTime!=installed && !line.busy()){renew(info.applicationInfo.sourceDir,0);return false;}
        return true;
    }
    /** Starts a fresh helper from the package installed now, without needing wireless debugging, and ends this one. */
    private static void renew(String apk,int waitSeconds){
        say("renewing from "+apk,null);
        try{
            java.lang.Process p=new ProcessBuilder("/system/bin/sh","-c","("+(waitSeconds>0?"sleep "+waitSeconds+"; ":"")+AdbLink.command(apk)+" sleep 1) &").start();
            p.waitFor(3,TimeUnit.SECONDS);
        }catch(IOException | InterruptedException e){say("renew",e);}
        System.exit(0);
    }
    /** When Android's own services restart, everything this process holds from them is dead. */
    @android.annotation.SuppressLint({"PrivateApi","DiscouragedPrivateApi"})
    private static void watchFramework() throws ReflectiveOperationException,RemoteException,PackageManager.NameNotFoundException {
        String apk=info().applicationInfo.sourceDir;
        IBinder activity=(IBinder)Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"activity");
        activity.linkToDeath(()->renew(apk,5),0);
    }
    /** After such a restart they take a while to come back, longer on a busy phone. */
    @android.annotation.SuppressLint({"PrivateApi","DiscouragedPrivateApi"})
    private static void awaitFramework() throws ReflectiveOperationException {
        java.lang.reflect.Method check=Class.forName("android.os.ServiceManager").getMethod("checkService",String.class);
        for(String name:new String[]{"package","activity","audio","media.audio_policy"})
            for(int i=0;check.invoke(null,name)==null;i++){
                if(i>=600)throw new IllegalStateException("no "+name+" service");
                SystemClock.sleep(500);
            }
    }

    private static void care(){
        while(true){
            try{
                current();
                // The phone may switch USB debugging off by itself; without it, losing the Wi-Fi would end this process.
                if("0".equals(output("/system/bin/cmd","settings","get","global","adb_enabled")))
                    AudioUserService.runCmd("/system/bin/cmd","settings","put","global","adb_enabled","1");
            }catch(Throwable t){say("care",t);}
            SystemClock.sleep(CHECK_MS);
        }
    }
    private static String output(String... command) throws IOException,InterruptedException {
        java.lang.Process p=new ProcessBuilder(command).redirectErrorStream(true).start();
        if(!p.waitFor(4,TimeUnit.SECONDS)){p.destroy();return "";}
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String said=reader.readLine();return said==null?"":said.trim();
        }
    }

    /** Hands the line to the app. Goes straight to its provider, which checks that the shell is calling. */
    @android.annotation.SuppressLint({"PrivateApi","DiscouragedPrivateApi"})
    private static synchronized void announce() throws Exception {
        if(!current())return;
        Object manager=Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        String authority=PACKAGE+".enlace";
        Binder token=new Binder();
        Object holder=manager.getClass().getMethod("getContentProviderExternal",String.class,int.class,IBinder.class,String.class)
                .invoke(manager,authority,0,token,"filtro");
        if(holder==null)throw new IllegalStateException("no provider");
        try{
            Object provider=holder.getClass().getField("provider").get(holder);
            if(provider==null)throw new IllegalStateException("provider not ready");
            Bundle extras=new Bundle();extras.putBinder("line",line.asBinder());
            AttributionSource me=new AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
            Bundle reply=(Bundle)Class.forName("android.content.IContentProvider")
                    .getMethod("call",AttributionSource.class,String.class,String.class,String.class,Bundle.class)
                    .invoke(provider,me,authority,METHOD,null,extras);
            follow(reply==null?null:reply.getBinder("client"));
        }finally{
            manager.getClass().getMethod("removeContentProviderExternalAsUser",String.class,IBinder.class,int.class).invoke(manager,authority,token,0);
        }
    }
    /** If the app dies in the middle of a call, its audio must not stay open. */
    private static void follow(IBinder app){
        if(app==null || app==client)return;
        if(client!=null)try{client.unlinkToDeath(clientDeath,0);}catch(RuntimeException ignored){}
        client=app;clientDeath=()->{say("app gone",null);line.stopAll();};
        try{app.linkToDeath(clientDeath,0);}catch(RemoteException gone){line.stopAll();client=null;}
    }
}
