package local.filtro.llamadas;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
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
    private static final String HOST="127.0.0.1",LOG="/data/local/tmp/filtro-llamadas.log";
    private AdbLink(){}

    static boolean canSwitch(Context app){
        return app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean wirelessOn(Context app){return Settings.Global.getInt(app.getContentResolver(),"adb_wifi_enabled",0)==1;}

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
        new Config(app).linked(true);
    }

    /** Brings the helper up and waits for its line. Empty when the line is ready; otherwise what to tell the user. */
    static synchronized String restore(Context app){
        if(LineAccess.alive())return "";
        LineAccess.attachError="";
        if(knock() && waitForLine(6000))return "";
        if(!LineAccess.attachError.isEmpty())return LineAccess.attachError;
        boolean switched=false;
        if(!wirelessOn(app)){
            if(!canSwitch(app))return NEEDS_WIRELESS;
            try{
                Settings.Global.putInt(app.getContentResolver(),"adb_enabled",1);
                Settings.Global.putInt(app.getContentResolver(),"adb_wifi_enabled",1);
                switched=true;
            }catch(RuntimeException e){return NEEDS_WIRELESS;}
        }
        String problem=NOT_FOUND;
        for(int attempt=0;attempt<2;attempt++){
            int port=find(app,CONNECT,switched?20_000:10_000);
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
                problem="Se cortó la conexión con tu teléfono. Inténtalo otra vez";
                SystemClock.sleep(1500);
            }
        }
        // Not this Wi-Fi: leave the switch as it was.
        if(switched && NOT_FOUND.equals(problem))
            try{Settings.Global.putInt(app.getContentResolver(),"adb_wifi_enabled",0);}catch(RuntimeException ignored){}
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
        long until=SystemClock.elapsedRealtime()+ms;
        try{nsd.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,look);}
        catch(RuntimeException e){Log.w("Filtro","discovery",e);return 0;}
        try{
            while(true){
                NsdServiceInfo next=found.poll(Math.max(0,until-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
                if(next==null)return 0;
                SynchronousQueueResult answer=new SynchronousQueueResult();
                nsd.resolveService(next,answer);
                NsdServiceInfo info=answer.await(3000);
                if(info==null){if(SystemClock.elapsedRealtime()<until-500){SystemClock.sleep(300);found.add(next);}continue;}
                if(mine(info) && listening(info.getPort()))return info.getPort();
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();return 0;}
        finally{try{nsd.stopServiceDiscovery(look);}catch(RuntimeException ignored){}}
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
