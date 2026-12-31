package local.filtro.llamadas;

import android.app.AppOpsManager;
import android.content.*;
import android.os.*;
import java.util.ArrayList;

final class LineAccess {
    interface Listener { void changed(); }
    static final Handler main=new Handler(Looper.getMainLooper());
    private static final ArrayList<Listener> listeners=new ArrayList<>();
    static volatile ILineAudio line;
    static String status="Buscando el audio de llamadas";
    /** Why the helper that answered could not be used; {@link AdbLink} waits on it from its own thread. */
    static volatile String attachError="";
    private static boolean initialized,knocking,restoring,missing;
    private static IBinder attached;
    private static IBinder.DeathRecipient death;
    private static final BindingState state=new BindingState();
    private static final long SETTLE_MS=5_000;
    private static final java.util.concurrent.ExecutorService ipcWorker=worker("line-ipc"),linkWorker=worker("line-link");
    private static java.util.concurrent.ExecutorService worker(String name){
        return java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,name);t.setDaemon(true);return t;});
    }
    static final class BindingState {
        long generation;
        private IBinder binder;
        long advance(IBinder current){binder=current;return ++generation;}
        boolean current(long ticket,IBinder expected){return generation==ticket && binder==expected;}
    }
    static boolean alive(){
        return currentBinder()!=null;
    }
    static ILineAudio currentBinder(){
        ILineAudio snapshot=line;
        try{return snapshot!=null && snapshot.asBinder().isBinderAlive()?snapshot:null;}
        catch(RuntimeException e){return null;}
    }
    private static Context app;
    static void watch(Listener listener){listeners.add(listener);}
    static void unwatch(Listener listener){listeners.remove(listener);}
    static void refresh(){for(Listener l:new ArrayList<>(listeners))l.changed();}
    @SuppressWarnings("deprecation") // The three-argument unsafeCheckOpNoThrow also supports Android 14. 
    static boolean telecomAllowed() {
        return app.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow("android:manage_ongoing_calls",
                android.os.Process.myUid(),app.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static void init(Context context) {
        if(initialized)return;
        initialized=true;app=context.getApplicationContext();
        status=idleStatus();
        NewVersionJob.schedule(app); // Whatever starts the app comes through here, a call included.
    }
    private static String idleStatus(){
        return new Config(app).linked()?"Buscando el audio de llamadas":"Tu teléfono todavía no reconoce a la app";
    }
    /** Asks the running helper for the line. Never touches wireless debugging, so it is safe while a call rings. */
    static void connect(){connect(()->{});}
    static void connect(Runnable nobody){
        if(line!=null || attached!=null || knocking)return;
        knocking=true;
        linkWorker.execute(()->{
            boolean there=AdbLink.knock();
            main.post(()->{
                knocking=false;missing=line==null && attached==null && !there;
                if(!missing)return;
                if(!restoring){status=!new Config(app).linked()?idleStatus():AutoBlocker.on(app)?AdbLink.BLOCKED:AdbLink.NEEDS_YOU;refresh();}
                nobody.run();
            });
        });
    }
    /** Whether the helper is gone: it went down, or nobody answered the last time it was looked for. */
    static boolean missing(){return missing;}
    /** For when the user has the app open: looks for the helper and starts it again if Android will not ask anything. */
    static void resume(){
        connect(()->{if(new Config(app).linked() && AdbLink.quietly(app))restore(false,why->{});});
    }
    private static final String RECONNECTING="Reconectando con tu teléfono…";
    /** Starts the helper through wireless debugging. The answer is empty when the line is ready. */
    static void restore(boolean mayAsk,java.util.function.Consumer<String> done){
        if(restoring)return;
        restoring=true;status=mayAsk && AdbLink.willAsk(app)?"Marca «Permitir siempre en esta red» y toca «Permitir»":RECONNECTING;refresh();
        linkWorker.execute(()->{
            String problem=AdbLink.restore(app,mayAsk);
            main.post(()->{restored(problem);done.accept(problem);});
        });
    }
    /** The owner is looking at the app, maybe after answering Android. */
    static void ownerBack(){
        AdbLink.ownerBack();
        if(restoring){status=RECONNECTING;refresh();}
    }
    static void restored(String problem){
        restoring=false;
        if(line==null && !problem.isEmpty())status=problem;
        if(AdbLink.NOT_PAIRED.equals(problem))new Config(app).linked(false);
        refresh();
    }
    static boolean restoring(){return restoring;}
    /** The helper runs, but this phone did not let it give the call permission. */
    static boolean refused(){return line==null && AudioUserService.refusal().equals(status);}
    /** It has just answered, and is being asked for that permission. */
    static boolean connecting(){return line==null && attached!=null;}
    /** Ends the helper and stops bringing it back. */
    static void disconnect(){
        new Config(app).linked(false);
        RelinkJob.cancel(app);
        ILineAudio old=line;
        lost("Desconectada de tu teléfono");
        if(old!=null)ipcWorker.execute(()->{try{old.destroy();}catch(RemoteException | RuntimeException ended){}});
    }
    private static void lost(String why){
        line=null;unlinkDeath();state.advance(null);attached=null;
        status=why;refresh();
    }
    private static void died(){lost("Se desconectó el audio de llamadas");missing=true;}
    private static void unlinkDeath(){
        if(death==null)return;
        try{state.binder.unlinkToDeath(death,0);}
        catch(java.util.NoSuchElementException ignored){}
        death=null;
    }
    /** The helper hands over its line here, on the main thread. */
    static void attach(IBinder binder){
        if(attached==binder && (line!=null || death!=null))return;
        if(attached!=null)lost("Conectando el audio de llamadas");
        if(!binder.isBinderAlive())return;
        attached=binder;attachError="";missing=false;
        long ticket=state.advance(binder);
        ILineAudio helper=ILineAudio.Stub.asInterface(binder);
        death=()->main.post(()->{
            if(!state.current(ticket,binder))return;
            died();
            if(new Config(app).linked())RelinkJob.schedule(app);
        });
        try{binder.linkToDeath(death,0);}catch(RemoteException dead){death=null;died();return;}
        status="Conectando el audio de llamadas";refresh();
        new Thread(()->{
            String result;
            boolean usable=false,had=true;
            try{
                had=telecomAllowed();
                String error=had?"":helper.grantCallAccess();
                boolean busyCall=PhoneService.hasActiveCall();
                result=error.isEmpty()?(busyCall?"Audio de llamadas listo":helper.capability()):error;
                usable=error.isEmpty() && telecomAllowed() && !result.startsWith(AudioUserService.UNAVAILABLE);
            }catch(RemoteException | RuntimeException e){result="No se pudo conectar el audio de llamadas";}
            final String message=result;
            final boolean allowed=usable;
            // The phone refused everything while linking, and allows it only now.
            final boolean late=!had && !AdbLink.canSwitch(app);
            main.post(()->{
                if(!state.current(ticket,binder))return;
                if(!allowed || !binder.isBinderAlive()){lost(message);attachError=message;return;}
                line=helper;status=message;
                if(late)PairService.cancel(app); // What it said no longer holds.
                RelinkJob.done(app);refresh();settle(helper,late?0:SETTLE_MS);
            });
        },"line-permission").start();
    }
    /** Nothing here is urgent: a call that needs the helper goes first. */
    private static void settle(ILineAudio helper,long wait){
        main.postDelayed(()->{
            if(line!=helper)return;
            if(PhoneService.hasActiveCall())settle(helper,SETTLE_MS);
            else new Thread(()->AdbLink.settle(app,helper),"line-settle").start();
        },wait);
    }
    static void oneTapSetup(Context context,java.util.function.Consumer<String> done){
        new Thread(()->{
            String msg;
            ILineAudio snapshot=currentBinder();
            if(snapshot!=null){
                try{msg="Permisos: "+snapshot.setupSystemPermissions();new Config(context).unfinished(false);}
                catch(RemoteException | RuntimeException e){msg="No se pudieron dar los permisos; inténtalo otra vez";}
            }else{
                msg="Primero vincula la app con tu teléfono";
            }
            final String out=msg;
            main.post(()->{refresh();done.accept(out);});
        },"one-tap-setup").start();
    }
    static void runDiagnostics(java.util.function.Consumer<String> done){
        String missing=new Config(app).linked()?"Conexión: "+status:"Vincula la app con tu teléfono para revisar el audio de llamadas.";
        new Thread(()->{
            String info;
            ILineAudio snapshot=currentBinder();
            if(snapshot!=null){
                try{info=snapshot.deviceDiagnostics();}
                catch(RemoteException | RuntimeException e){info="No se pudo leer el diagnóstico";}
            }else{
                String soc=android.os.Build.VERSION.SDK_INT>=31 && android.os.Build.SOC_MODEL!=null
                        ?android.os.Build.SOC_MODEL:android.os.Build.HARDWARE;
                info="Teléfono: "+android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL
                        +"\nSistema: Android "+android.os.Build.VERSION.RELEASE+" (SDK "+android.os.Build.VERSION.SDK_INT+")"
                        +"\nProcesador: "+soc+"\n"+missing;
            }
            final String out=info+AutoBlocker.told(app);
            main.post(()->done.accept(out));
        },"line-diagnostics").start();
    }
    /** Asks the shell helper to start {@link ListenService}; recognition is retried until it is up. */
    static void startListening(){
        ILineAudio snapshot=currentBinder();
        if(snapshot==null)return;
        ipcWorker.execute(()->{
            try{
                String error=snapshot.startListening();
                if(!error.isEmpty())android.util.Log.w("ReceptionistAudio",error);
            }catch(RemoteException | RuntimeException e){android.util.Log.w("ReceptionistAudio","listen service",e);}
        });
    }
    private LineAccess(){}
}
