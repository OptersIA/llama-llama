package local.filtro.llamadas;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.RemoteException;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import io.github.muntashirakon.adb.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/**
 * Starts {@link Helper} through the phone's own wireless debugging, so nothing else has to be installed.
 * Everything here blocks: call it from a worker thread.
 */
final class AdbLink {
    static final String PAIR="_adb-tls-pairing._tcp",CONNECT="_adb-tls-connect._tcp";
    static final String NEEDS_WIRELESS="Enciende la Depuración inalámbrica y vuelve a intentarlo";
    static final String NOT_FOUND="No encontré la Depuración inalámbrica. Revisa que tengas Wi-Fi y que siga encendida";
    static final String NOT_PAIRED="Tu teléfono ya no reconoce a la app. Hay que vincularla otra vez";
    static final String NO_WIFI="Conéctate a una red Wi-Fi y toca Reconectar";
    /** Android would ask about this Wi-Fi, and that question only comes up when the owner asks for it. */
    static final String NEEDS_YOU="Hay que reconectar con tu teléfono";
    static final String NOT_ALLOWED="Faltó tu permiso para esta red. Toca Reconectar para verlo otra vez";
    static final String BLOCKED="El Bloqueador automático de Samsung está encendido y corta la conexión. Toca Reconectar y te digo cómo apagarlo";
    private static final String CUT="Se cortó la conexión con tu teléfono. Inténtalo otra vez";
    private static final String HOST="127.0.0.1",LOG="/data/local/tmp/filtro-llamadas.log";
    private static final long ANSWER_MS=60_000,SURVIVAL_MS=8_000;
    /** When the owner last came back to the app. */
    private static volatile long back;
    private AdbLink(){}

    static boolean canSwitch(Context app){
        return app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean wirelessOn(Context app){return on(app,"adb_wifi_enabled");}
    static boolean on(Context app,String debugging){return Settings.Global.getInt(app.getContentResolver(),debugging,0)==1;}
    private static void wireless(Context app,boolean on){Settings.Global.putInt(app.getContentResolver(),"adb_wifi_enabled",on?1:0);}
    /** Whether reconnecting now makes Android ask about this Wi-Fi. */
    static boolean willAsk(Context app){return !wirelessOn(app) && canSwitch(app) && KnownWifi.connected(app) && !KnownWifi.allowed(app);}
    /** Whether the helper can be brought back without a question from Android. */
    static boolean quietly(Context app){return !AutoBlocker.on(app) && (wirelessOn(app) || canSwitch(app) && KnownWifi.allowed(app));}
    /** Android's question covers the app: once the owner is back, the answer shows at once or not at all. */
    static void ownerBack(){back=SystemClock.elapsedRealtime();}

    /** Asks a running helper to hand over its line again. False when none is running. */
    static boolean knock(){
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(HOST,Helper.PORT),1500);
            return true;
        }catch(IOException e){return false;}
    }

    static void pair(Context app,String code) throws Exception {
        int port=find(app,PAIR,12_000);
        if(port<=0)throw new IOException("No vi el código en pantalla. Déjalo abierto y escríbelo otra vez");
        AdbIdentity id=AdbIdentity.load(app.getFilesDir());
        try(PairingConnectionCtx pairing=new PairingConnectionCtx(HOST,port,code.getBytes(StandardCharsets.UTF_8),id.key(),id.certificate(),"Llama llama")){
            pairing.start();
        }catch(IOException e){
            Log.w("Filtro","pairing",e);
            throw new IOException("Ese código no funcionó. Abre uno nuevo y escríbelo aquí");
        }
        Config config=new Config(app);
        config.linked(true);config.unfinished(true);config.borrowed(true);
    }

    /**
     * Brings the helper up and waits for its line. Empty when the line is ready; otherwise what to tell the user.
     * With {@code mayAsk} the owner is looking and Android may ask about this Wi-Fi; without it, nothing comes up.
     */
    static synchronized String restore(Context app,boolean mayAsk){
        if(LineAccess.alive())return "";
        LineAccess.attachError="";
        if(knock() && waitForLine(6000))return "";
        if(!LineAccess.attachError.isEmpty())return LineAccess.attachError;
        Config config=new Config(app);
        boolean can=canSwitch(app);
        String problem=NOT_FOUND;
        if(wirelessOn(app))problem=reach(app,10_000);
        else if(!can){config.borrowed(true);return NEEDS_WIRELESS;}
        if(can && NOT_FOUND.equals(problem))problem=lend(app,config,mayAsk);
        if(problem.isEmpty())rest(app,config,mayAsk);
        return problem;
    }
    /** Turns wireless debugging on just to bring the helper up. */
    private static String lend(Context app,Config config,boolean mayAsk){
        boolean here=KnownWifi.connected(app),known=here && KnownWifi.allowed(app);
        if(!here || !known && !mayAsk){
            // Of no use now, and left on it would ask as soon as the phone finds a new Wi-Fi.
            if(config.borrowed() && wirelessOn(app))giveBack(app,config);
            return here?NEEDS_YOU:NO_WIFI;
        }
        try{
            // On, and nobody there: that is how Android 17 leaves it on a Wi-Fi that is not allowed. Only turning it on asks again.
            if(wirelessOn(app)){wireless(app,false);SystemClock.sleep(1000);}
            Settings.Global.putInt(app.getContentResolver(),"adb_enabled",1);
            config.borrowed(true);wireless(app,true);
        }catch(RuntimeException e){return NEEDS_WIRELESS;}
        String problem=reach(app,known?20_000:ANSWER_MS);
        if(problem.isEmpty())KnownWifi.remember(app,true); // Until settle() hears it from Android itself.
        else{
            // Up to Android 15 it only stays on where it is allowed: the phone was just slow to show up.
            boolean stays=Build.VERSION.SDK_INT<36 && wirelessOn(app);
            giveBack(app,config);
            if(NOT_FOUND.equals(problem) && stays)problem=CUT;
            else if(NOT_FOUND.equals(problem) && AutoBlocker.on(app))problem=BLOCKED; // Says nothing about this Wi-Fi.
            else if(NOT_FOUND.equals(problem)){
                KnownWifi.remember(app,false);problem=mayAsk?NOT_ALLOWED:NEEDS_YOU;
                config.borrowed(true); // The question may still be there, and its answer turns it on again.
            }
        }
        return problem;
    }
    private static boolean giveBack(Context app,Config config){
        try{wireless(app,false);}catch(RuntimeException e){return false;}
        config.borrowed(false);return true;
    }
    /**
     * Turns wireless debugging back off, if it was on for this app. Left on, Android 17 asks about every new Wi-Fi by itself.
     * The helper lives on USB debugging; a phone where it goes down all the same gets to keep wireless debugging on.
     */
    private static void rest(Context app,Config config,boolean mayAsk){
        ILineAudio helper=LineAccess.currentBinder();
        if(helper==null || !config.borrowed() || !wirelessOn(app) || !on(app,"adb_enabled") || !canSwitch(app) || config.wirelessDeaths()>1)return;
        if(!giveBack(app,config))return;
        long since=SystemClock.elapsedRealtime();
        Thread watch=new Thread(()->{
            // This very helper: another one may already have taken its place.
            while(helper.asBinder().isBinderAlive()){
                if(SystemClock.elapsedRealtime()-since>SURVIVAL_MS){if(config.wirelessDeaths()>0)config.wirelessDeaths(0);return;}
                SystemClock.sleep(200);
            }
            // Much later means that Android had this process asleep: whatever happened since says nothing.
            if(SystemClock.elapsedRealtime()-since>2*SURVIVAL_MS || !config.linked())return;
            Log.w("Filtro","the helper went down with wireless debugging");
            config.wirelessDeaths(config.wirelessDeaths()+1);
            String problem=restore(app,mayAsk);
            LineAccess.main.post(()->LineAccess.restored(problem));
        },"link-watch");
        watch.setDaemon(true);watch.start();
    }
    /** Once the line is up: whether Android still asks about this Wi-Fi, and wireless debugging back off if it was left on. */
    static void settle(Context app,ILineAudio helper){
        Config config=new Config(app);
        try{
            if(config.unfinished() || !canSwitch(app)){
                // Refused while linking, by a phone that may have allowed it since: everything it left out then.
                helper.setupSystemPermissions();config.unfinished(false);LineAccess.main.post(LineAccess::refresh);
                if(canSwitch(app) && !on(app,"adb_enabled")){
                    // It may restart the service and take the helper along: better to learn it while wireless debugging can still bring it back.
                    Settings.Global.putInt(app.getContentResolver(),"adb_enabled",1);SystemClock.sleep(3000);
                }
            }
            int said=helper.wirelessAllowed();
            Log.i("Filtro","this Wi-Fi: "+(said==1?"allowed":said==2?"asks":"no telling"));
            if(said!=0)KnownWifi.remember(app,said==1);
        }catch(RemoteException | RuntimeException e){return;}
        synchronized(AdbLink.class){rest(app,config,false);}
    }

    private static String reach(Context app,long ms){
        String problem=NOT_FOUND;
        for(int attempt=0;attempt<2;attempt++){
            int port=find(app,CONNECT,ms);
            if(port<=0)break;
            try{
                launch(app,port);
                if(waitForLine(20_000))return "";
                problem=LineAccess.attachError.isEmpty()?"El ayudante no arrancó. Inténtalo otra vez":LineAccess.attachError;
                break;
            }catch(AdbPairingRequiredException e){return NOT_PAIRED;}
            catch(Exception e){
                // Turning USB debugging on may restart the service and cut this connection: look for it again.
                Log.w("Filtro","link attempt "+attempt,e);
                problem=CUT;
                SystemClock.sleep(1500);
            }
        }
        return problem;
    }

    private static void launch(Context app,int port) throws Exception {
        AdbIdentity id=AdbIdentity.load(app.getFilesDir());
        try(AdbConnection adb=new AdbConnection.Builder(HOST,port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(id.key()).setCertificate(id.certificate()).setDeviceName("Llama llama").build()){
            if(!adb.connect(10,TimeUnit.SECONDS,false))throw new IOException("adb did not answer");
            // USB debugging keeps the debugging service, and the helper with it, alive once the Wi-Fi goes.
            run(adb,"[ \"$(settings get global adb_enabled)\" = 1 ] || settings put global adb_enabled 1; "
                    +"pm grant "+app.getPackageName()+" android.permission.WRITE_SECURE_SETTINGS; echo ok");
            run(adb,"pkill -f 'llamadas[.]Helper'; sleep 0.3; echo ok");
            String said=run(adb,command(app.getApplicationInfo().sourceDir)+" sleep 1; cat "+LOG);
            if(!said.isBlank())Log.i("Filtro","helper says: "+said);
        }
    }
    /** The shell line that starts the helper from this app's own package, detached from whoever runs it. */
    static String command(String apk){
        if(apk.indexOf('\'')>=0)throw new IllegalArgumentException(apk);
        return "CLASSPATH='"+apk+"' setsid nohup app_process / "+Helper.class.getName()+" </dev/null >"+LOG+" 2>&1 &";
    }
    private static String run(AdbConnection adb,String command) throws Exception {
        // A stream that never ends would hold this thread: closing the connection lets it go.
        Future<?> watchdog=TIMER.schedule(()->{try{adb.close();}catch(IOException ignored){}},15,TimeUnit.SECONDS);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(AdbStream stream=adb.open("exec:"+command)){
            byte[] buffer=new byte[4096];
            try{
                for(int n;(n=stream.read(buffer,0,buffer.length))>=0;)out.write(buffer,0,n);
            }catch(IOException end){if(!stream.isClosed() || !adb.isConnected())throw end;}
        }finally{watchdog.cancel(false);}
        return out.toString("UTF-8");
    }
    private static final ScheduledExecutorService TIMER=Executors.newSingleThreadScheduledExecutor(r->{
        Thread t=new Thread(r,"link-timer");t.setDaemon(true);return t;
    });

    private static boolean waitForLine(long ms){
        long until=SystemClock.elapsedRealtime()+ms;
        while(SystemClock.elapsedRealtime()<until){
            if(LineAccess.alive())return true;
            if(!LineAccess.attachError.isEmpty())return false;
            SystemClock.sleep(150);
        }
        return false;
    }

    /** The port this phone announces for a debugging service, or 0. Other phones on the Wi-Fi are ignored. */
    @SuppressWarnings("deprecation") // resolveService: one at a time is all this needs.
    static int find(Context app,String type,long ms){
        NsdManager nsd=app.getSystemService(NsdManager.class);
        BlockingQueue<NsdServiceInfo> found=new LinkedBlockingQueue<>();
        NsdManager.DiscoveryListener look=new NsdManager.DiscoveryListener(){
            public void onServiceFound(NsdServiceInfo info){found.add(info);}
            public void onServiceLost(NsdServiceInfo info){}
            public void onDiscoveryStarted(String t){}
            public void onDiscoveryStopped(String t){}
            public void onStartDiscoveryFailed(String t,int error){Log.w("Filtro","discovery "+error);}
            public void onStopDiscoveryFailed(String t,int error){}
        };
        long start=SystemClock.elapsedRealtime();
        try{nsd.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,look);}
        catch(RuntimeException e){Log.w("Filtro","discovery",e);return 0;}
        try{
            while(!late(app,start,ms)){
                NsdServiceInfo next=found.poll(250,TimeUnit.MILLISECONDS);
                if(next==null)continue;
                SynchronousQueueResult answer=new SynchronousQueueResult();
                nsd.resolveService(next,answer);
                NsdServiceInfo info=answer.await(3000);
                if(info!=null && mine(info) && listening(info.getPort()))return info.getPort();
                // Android starts with what it kept from last time, and says nothing when the new port comes: ask until it does.
                SystemClock.sleep(300);found.add(next);
            }
            return 0;
        }catch(InterruptedException e){Thread.currentThread().interrupt();return 0;}
        finally{try{nsd.stopServiceDiscovery(look);}catch(RuntimeException ignored){}}
    }
    private static boolean late(Context app,long start,long ms){
        long now=SystemClock.elapsedRealtime(),answered=back;
        return now-start>ms || answered>start && now-answered>(wirelessOn(app)?10_000:1_500);
    }
    private static final class SynchronousQueueResult implements NsdManager.ResolveListener {
        private final CountDownLatch done=new CountDownLatch(1);
        private volatile NsdServiceInfo info;
        public void onResolveFailed(NsdServiceInfo i,int error){done.countDown();}
        public void onServiceResolved(NsdServiceInfo i){info=i;done.countDown();}
        NsdServiceInfo await(long ms) throws InterruptedException {return done.await(ms,TimeUnit.MILLISECONDS)?info:null;}
    }
    private static boolean mine(NsdServiceInfo info){
        for(InetAddress address:info.getHostAddresses()){
            try{if(NetworkInterface.getByInetAddress(address)!=null)return true;}catch(SocketException ignored){}
        }
        return false;
    }
    /** An old announcement may outlive its port. A port that can be taken has nobody behind it. */
    static boolean listening(int port){
        try(ServerSocket probe=new ServerSocket()){
            probe.bind(new InetSocketAddress(HOST,port),1);return false;
        }catch(IOException taken){return true;}
    }
}
