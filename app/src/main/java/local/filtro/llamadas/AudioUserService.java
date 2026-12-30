package local.filtro.llamadas;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.*;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AudioUserService extends ILineAudio.Stub {
    static final int RATE = 24000;
    /** Rate of the track that plays into the call; the one confirmed on this phone. Twice {@link #RATE}. */
    static final int CALL_RATE = 48000;
    /** Every failed {@link #capability()} starts with this; LineAccess checks it. */
    static final String UNAVAILABLE = "Sin audio de llamadas · ";
    private final Context shell;
    private final AudioManager audio;
    private Session current;

    public AudioUserService(Context context) throws Exception {
        int uid=android.os.Process.myUid();
        Context pkg=context.createPackageContext("com.android.shell",0);
        if(uid!=android.os.Process.SHELL_UID || pkg.getApplicationInfo().uid!=uid)
            throw new IllegalStateException("el ayudante no tiene la identidad del shell");
        AttributionSource identity=new AttributionSource.Builder(uid).setPackageName(pkg.getPackageName()).build();
        shell=new ContextWrapper(pkg){
            @Override public AttributionSource getAttributionSource(){return identity;}
            @Override public String getOpPackageName(){return identity.getPackageName();}
        };
        String process;
        try{process=AttributionSource.myAttributionSource().getPackageName();}catch(RuntimeException e){process=e.toString();}
        Log.i("ReceptionistAudio","process attribution="+process
                +", package context="+pkg.getAttributionSource().getPackageName()+", builders="+uid+"/"+identity.getPackageName());
        audio = shell.getSystemService(AudioManager.class);
    }

    @Override public String grantCallAccess() {
        try {
            Process command = new ProcessBuilder("/system/bin/cmd", "appops", "set", "--uid",
                    "local.filtro.llamadas", "MANAGE_ONGOING_CALLS", "allow").redirectErrorStream(true).start();
            if (!command.waitFor(4, TimeUnit.SECONDS)) { command.destroy(); return "Android tardó demasiado en dar el permiso de llamadas"; }
            return command.exitValue() == 0 ? "" : refusal();
        } catch (IOException | InterruptedException e) { return "No se pudo pedir el permiso de llamadas"; }
    }
    /** What to say when this phone does not let the shell give permissions. Some makers have an option of their own for it. */
    static String refusal() {
        return isXiaomiFamily() ? "Android no dio el permiso de llamadas (revisa Depuración USB – Ajustes de seguridad)"
                : isOppoFamily() ? "Tu teléfono no dejó dar el permiso de llamadas. Enciende «Disable system optimization» en las opciones de desarrollador y regresa a la app"
                : "Tu teléfono no dejó dar el permiso de llamadas";
    }

    static boolean runCmd(String... args) {
        try {
            Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
            if (!p.waitFor(4, TimeUnit.SECONDS)) { p.destroy(); return false; }
            return p.exitValue() == 0;
        } catch (IOException | InterruptedException e) { return false; }
    }

    static boolean isXiaomiFamily() {
        String brand = android.os.Build.BRAND == null ? "" : android.os.Build.BRAND.toLowerCase(java.util.Locale.ROOT);
        String mfg = android.os.Build.MANUFACTURER == null ? "" : android.os.Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
        return brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") || mfg.contains("xiaomi");
    }
    /** ColorOS, OxygenOS and realme UI are one system: the shell gives no permissions until an option of theirs is on. */
    static boolean isOppoFamily() {
        String maker = (android.os.Build.BRAND + " " + android.os.Build.MANUFACTURER).toLowerCase(java.util.Locale.ROOT);
        return maker.contains("oneplus") || maker.contains("oppo") || maker.contains("realme");
    }

    @Override public String setupSystemPermissions() {
        boolean callOk = runCmd("/system/bin/cmd", "appops", "set", "--uid", "local.filtro.llamadas", "MANAGE_ONGOING_CALLS", "allow");
        boolean overlayUid = runCmd("/system/bin/cmd", "appops", "set", "--uid", "local.filtro.llamadas", "SYSTEM_ALERT_WINDOW", "allow");
        boolean overlayPkg = runCmd("/system/bin/cmd", "appops", "set", "local.filtro.llamadas", "SYSTEM_ALERT_WINDOW", "allow");
        boolean bg = runCmd("/system/bin/cmd", "appops", "set", "local.filtro.llamadas", "RUN_IN_BACKGROUND", "allow");
        boolean anyBg = runCmd("/system/bin/cmd", "appops", "set", "local.filtro.llamadas", "RUN_ANY_IN_BACKGROUND", "allow");
        boolean dozeApp = runCmd("/system/bin/dumpsys", "deviceidle", "whitelist", "+local.filtro.llamadas");
        boolean active = runCmd("/system/bin/am", "set-standby-bucket", "local.filtro.llamadas", "active");
        // Same as when linking, for a phone that refused it then.
        runCmd("/system/bin/cmd", "package", "grant", "local.filtro.llamadas", "android.permission.WRITE_SECURE_SETTINGS");
        boolean miuiOk = true;
        if (isXiaomiFamily()) {
            for (String op : new String[]{"10008", "10017", "10020", "10021", "10033"}) {
                miuiOk &= runCmd("/system/bin/cmd", "appops", "set", "local.filtro.llamadas", "MIUIOP(" + op + ")", "allow");
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Control de llamadas ").append(callOk ? "✓" : "✗")
          .append(" · Ventana flotante ").append((overlayUid || overlayPkg) ? "✓" : "✗")
          .append(" · Segundo plano ").append((dozeApp && bg && anyBg && active) ? "✓" : "incompleto");
        if (isXiaomiFamily()) sb.append(" · Inicio automático y pantalla bloqueada ").append(miuiOk ? "✓" : "incompleto");
        return sb.toString();
    }

    @Override public String startListening() {
        return runCmd("/system/bin/cmd", "activity", "start-foreground-service", "-n",
                "local.filtro.llamadas/.ListenService") ? "" : "Android no dejó iniciar el servicio";
    }

    @Override public int wirelessAllowed() {
        return allowed(said("/system/bin/dumpsys", "adb"), said("/system/bin/cmd", "wifi", "status"));
    }
    /** Android keeps the networks it no longer asks about next to the keys it accepts; since 17, by name as well. */
    static int allowed(String adb, String wifi) {
        Matcher point = Pattern.compile("\\bBSSID: ([0-9a-fA-F:]{17})").matcher(wifi);
        Matcher name = Pattern.compile("(?m)^Wifi is connected to (\".+\")\\s*$").matcher(wifi);
        int from = adb.indexOf("keystore="), to = adb.indexOf("adb_wifi=", Math.max(from, 0));
        if (from < 0 || !point.find() || "02:00:00:00:00:00".equals(point.group(1))) return 0;
        String kept = adb.substring(from, to < 0 ? adb.length() : to);
        return kept.contains(point.group(1)) || name.find() && (kept.contains(name.group(1))
                || kept.contains(name.group(1).replace("\"", "&quot;"))) ? 1 : 2;
    }
    /** Everything a command prints; empty when it cannot run. */
    private static String said(String... args) {
        try {
            Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
            Thread guard = new Thread(() -> {
                try { if (!p.waitFor(4, TimeUnit.SECONDS)) p.destroy(); } catch (InterruptedException ignored) {}
            }, "command-guard");
            guard.setDaemon(true); guard.start();
            return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) { return ""; }
    }

    @Override public String deviceDiagnostics() {
        String soc = android.os.Build.VERSION.SDK_INT >= 31 && android.os.Build.SOC_MODEL != null
                ? android.os.Build.SOC_MODEL : android.os.Build.HARDWARE;
        AudioDeviceInfo telephony = phoneOutput();
        String route = telephony == null ? "no aparece" : "lista";
        int mode = audio.getMode();
        boolean inCallOrRing = hasActiveSession() || mode == AudioManager.MODE_RINGTONE
                || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
        String cap = inCallOrRing ? "hay una llamada, no se probó" : capability();
        return "Teléfono: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + "\nSistema: Android " + android.os.Build.VERSION.RELEASE + " (SDK " + android.os.Build.VERSION.SDK_INT + ")"
                + "\nProcesador: " + soc
                + "\nSalida hacia la llamada: " + route
                + "\nPrueba de audio: " + cap;
    }

    private synchronized boolean hasActiveSession() {
        return current != null;
    }

    private AudioDeviceInfo phoneOutput() {
        for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
            if (device.getType() == AudioDeviceInfo.TYPE_TELEPHONY) return device;
        return null;
    }
    @Override public synchronized String capability() {
        long identity = Binder.clearCallingIdentity();
        try {
            int mode = audio.getMode();
            boolean busyAudio = current != null || mode == AudioManager.MODE_RINGTONE
                    || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION;
            if(busyAudio){
                if(current==null && phoneOutput()==null)return UNAVAILABLE+"no hay salida hacia la llamada";
                return "Audio de llamadas listo";
            }
            if(current==null){
                Pair pair=streams();
                try{
                    if(pair.input.getState()!=AudioRecord.STATE_INITIALIZED || pair.output.getState()!=AudioTrack.STATE_INITIALIZED)
                        throw new IllegalStateException("audio sin iniciar");
                    Log.i("ReceptionistAudio","probe initialized recordSession="+pair.input.getAudioSessionId()
                            +" trackSession="+pair.output.getAudioSessionId()+" output=TYPE_TELEPHONY");
                }finally{pair.input.release();pair.output.release();}
            }
            return "Audio de llamadas listo";
        } catch(RuntimeException e){
            Log.w("ReceptionistAudio","probe",e);
            return UNAVAILABLE+diagnosis(e);
        } finally { Binder.restoreCallingIdentity(identity); }
    }
    static AudioFormat format(int rate,int mask) {
        return new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate).setChannelMask(mask).build();
    }
    private record Pair(AudioRecord input, AudioTrack output) {}
    private static String diagnosis(Throwable e){
        return e.getClass().getSimpleName()+(e.getMessage()==null?"":" · "+e.getMessage());
    }
    @android.annotation.SuppressLint("MissingPermission") // Runs as the shell, which holds it.
    private AudioRecord record(int source) {
        int size = AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        return new AudioRecord.Builder().setContext(shell).setAudioSource(source)
                .setAudioFormat(format(RATE,AudioFormat.CHANNEL_IN_MONO)).setBufferSizeInBytes(Math.max(3840,size*2)).build();
    }
    private Pair streams() {
        AudioFormat out = format(CALL_RATE,AudioFormat.CHANNEL_OUT_MONO);
        AudioDeviceInfo device = phoneOutput();
        if (device == null) throw new IllegalStateException("no hay salida hacia la llamada");
        AudioRecord input = record(MediaRecorder.AudioSource.VOICE_DOWNLINK);
        AudioTrack track = null;
        try {
            int outputSize = AudioTrack.getMinBufferSize(CALL_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder().setContext(shell).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(out).setBufferSizeInBytes(Math.max(7680,outputSize)).build();
            if (!track.setPreferredDevice(device)) throw new IllegalStateException("Android no dejó usar la salida hacia la llamada");
            return new Pair(input,track);
        } catch (RuntimeException e) { input.release(); if(track!=null) track.release(); throw e; }
    }

    @Override public synchronized ParcelFileDescriptor start(String id, ParcelFileDescriptor recording) {
        long identity = Binder.clearCallingIdentity();
        try {
            if (current != null) throw new IllegalStateException("otra llamada está usando el audio");
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            Pair pair = null;
            try {
                pair = streams();
                current = new Session(id,pair,pipe[1],recording,()->record(MediaRecorder.AudioSource.VOICE_CALL));
                recording=null; // The session now owns the recording descriptor.
                current.begin();
                return pipe[0];
            } catch (IOException | RuntimeException e) {
                if (current != null) { current.close(); current=null; }
                else { if(pair!=null){pair.input.release();pair.output.release();} pipe[1].close(); }
                pipe[0].close();
                Log.w("ReceptionistAudio","start",e);
                throw new IllegalStateException("El audio de la llamada no arrancó · "+diagnosis(e));
            }
        } catch(IOException e) {throw new IllegalStateException("No se pudo abrir el audio de la llamada");}
        finally {
            try{if(recording!=null)recording.close();}
            catch(IOException e){Log.w("ReceptionistAudio","close recording descriptor",e);}
            finally{Binder.restoreCallingIdentity(identity);}
        }
    }
    @Override public synchronized void play(String id,byte[] pcm) {
        if(current!=null && current.id.equals(id)) current.enqueue(pcm);
    }
    @Override public synchronized int pendingMs(String id) {
        return current!=null && current.id.equals(id) ? current.pending() : 0;
    }
    @Override public synchronized void clear(String id) {
        if(current!=null && current.id.equals(id)) current.clear();
    }
    @Override public void stop(String id) {
        Session old=null;
        synchronized(this){
            if(current!=null && current.id.equals(id)){old=current;current=null;}
        }
        if(old!=null)old.close();
    }
    @Override public void destroy() {stopAll();System.exit(0);}
    void stopAll() {
        Session old;
        synchronized(this){old=current;current=null;}
        if(old!=null)old.close();
    }
    boolean busy() {return hasActiveSession();}

    static final class UplinkRoute {
        static final int UNROUTED=-1;
        private long deadline=-1;
        private boolean confirmed;
        boolean canWrite(int type,long now){
            if(type==UNROUTED && !confirmed && deadline<0)deadline=now+400;
            if(type==AudioDeviceInfo.TYPE_TELEPHONY){confirmed=true;deadline=-1;return true;}
            // Some phones never report where the track goes although the caller hears it.
            if(type==UNROUTED && !confirmed)return now>=deadline;
            throw new IllegalStateException("el sonido no iba hacia la llamada");
        }
    }
    /** PCM16 mono at twice the rate. Each packet continues from the last sample of the one before. */
    static final class Doubler {
        private int previous;
        byte[] convert(byte[] pcm){
            byte[] out=new byte[pcm.length*2];
            for(int i=0,j=0;i+1<pcm.length;i+=2,j+=4){
                int sample=(short)((pcm[i]&255)|(pcm[i+1]<<8)),middle=(previous+sample)/2;
                out[j]=(byte)middle;out[j+1]=(byte)(middle>>8);out[j+2]=(byte)sample;out[j+3]=(byte)(sample>>8);
                previous=sample;
            }
            return out;
        }
    }
    private static final class Session {
        final String id;
        final AudioTrack output;
        /** VOICE_DOWNLINK, or VOICE_CALL once the first one turned out to deliver nothing. */
        private AudioRecord input;
        private java.util.function.Supplier<AudioRecord> otherInput;
        final ParcelFileDescriptor.AutoCloseOutputStream pipe;
        final StereoWave wave;
        final ArrayDeque<byte[]> queue = new ArrayDeque<>();
        final Pcm16Framer outputFrames=new Pcm16Framer();
        volatile boolean running = true;
        int offset;
        private final Doubler upsampler=new Doubler();
        long totalFrames;
        Thread reader, writer;
        private UplinkRoute route=new UplinkRoute();
        private final AudioRouting.OnRoutingChangedListener routeChanged=router->checkRouteChange();
        Session(String id,Pair pair,ParcelFileDescriptor end,ParcelFileDescriptor file,
                java.util.function.Supplier<AudioRecord> otherInput) throws IOException {
            this.id=id; input=pair.input; output=pair.output; this.otherInput=otherInput; pipe=new ParcelFileDescriptor.AutoCloseOutputStream(end);
            wave=file==null?null:new StereoWave(file,RATE);
        }
        void begin() {
            output.addOnRoutingChangedListener(routeChanged,new android.os.Handler(android.os.Looper.getMainLooper()));
            input.startRecording(); output.play();
            if(input.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("no se pudo escuchar a quien llama");
            Log.i("ReceptionistAudio","call streams started recordSession="+input.getAudioSessionId()
                    +" trackSession="+output.getAudioSessionId());
            reader = new Thread(this::capture,"call-downlink");
            writer = new Thread(this::playback,"call-uplink");
            reader.start(); writer.start();
        }
        void capture() {
            byte[] data=new byte[1920];
            int silent=0;
            try {
                while(running) {
                    AudioRecord from;
                    synchronized(this){from=input;}
                    int n=from.read(data,0,data.length);
                    if(n<=0){
                        if(!running || !switchInput())break;
                        continue;
                    }
                    // A real line always carries some noise. Three seconds of exact zeros mean that this
                    // phone delivers nothing through this source.
                    if(otherInput!=null){
                        silent=allZero(data,n)?silent+n:Integer.MIN_VALUE/2;
                        if(silent>=RATE*2*3 && switchInput())continue;
                    }
                    if(wave!=null)wave.captured(data,n);
                    pipe.write(data,0,n);
                }
            } catch(IOException | IllegalStateException e) { /* Pipe closure ends this call's capture. */ }
            finally { stopWorkers(); }
        }
        static boolean allZero(byte[] pcm,int count){
            for(int i=0;i<count;i++)if(pcm[i]!=0)return false;
            return true;
        }
        /** The old source is released first: two open at once can silence each other. */
        private synchronized boolean switchInput(){
            if(!running || otherInput==null)return false;
            var other=otherInput;otherInput=null;
            try{input.stop();}catch(IllegalStateException ignored){}
            input.release();
            try{
                input=other.get();input.startRecording();
                Log.i("ReceptionistAudio","switched call capture to VOICE_CALL state="+input.getRecordingState());
                return input.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING;
            }catch(RuntimeException e){Log.w("ReceptionistAudio","switch capture",e);return false;}
        }
        synchronized void enqueue(byte[] pcm) {
            if(!running)throw new IllegalStateException("se cortó el audio de la llamada");
            byte[] samples=outputFrames.complete(pcm);
            if(samples.length==0)return;
            byte[] doubled=upsampler.convert(samples);
            queue.add(doubled);totalFrames+=doubled.length/2;notifyAll();
            if(wave!=null)wave.played(samples,0,samples.length);
        }
        synchronized int pending() {
            return (int)Math.max(0,(totalFrames-Integer.toUnsignedLong(output.getPlaybackHeadPosition()))*1000/CALL_RATE);
        }
        synchronized void clear() {
            outputFrames.discardQueuedSample();queue.clear();offset=0;
            if(running){output.pause();output.flush();route=new UplinkRoute();output.play();}
            totalFrames=Integer.toUnsignedLong(output.getPlaybackHeadPosition());
            if(wave!=null)wave.clearVoice();
        }
        private int routeType(){
            AudioDeviceInfo device=output.getRoutedDevice();
            return device==null?UplinkRoute.UNROUTED:device.getType();
        }
        private synchronized void checkRouteChange(){
            if(!running || !route.confirmed)return;
            try{route.canWrite(routeType(),SystemClock.elapsedRealtime());}
            catch(IllegalStateException failure){abortOutput(failure);}
        }
        private synchronized void abortOutput(IllegalStateException failure){
            if(!running)return;
            Log.w("ReceptionistAudio","call uplink stopped",failure);
            try{output.pause();output.flush();}
            finally{stopWorkers();}
        }
        void playback() {
            boolean reported=false;
            byte[] silence=new byte[CALL_RATE/100*2];
            try {
                while(running) {
                    int n;
                    synchronized(this) {
                        while(running && queue.isEmpty())wait();
                        if(!running)return;
                        int type=routeType();
                        if(!route.canWrite(type,SystemClock.elapsedRealtime())){
                            int padded=output.write(silence,0,silence.length,AudioTrack.WRITE_NON_BLOCKING);
                            if(padded<0)throw new IllegalStateException("falló la salida hacia la llamada ("+padded+")");
                            totalFrames+=padded/2;
                            wait(10);
                            continue;
                        }
                        byte[] packet=queue.element();
                        n=output.write(packet,offset,Math.min(3840,packet.length-offset),AudioTrack.WRITE_NON_BLOCKING);
                        if(n<0)break;
                        if(!reported && n>0){
                            Log.i("ReceptionistAudio","call uplink accepted PCM route="+type);
                            reported=true;
                        }
                        offset+=n;
                        if(offset==packet.length){queue.remove();offset=0;}
                    }
                    if(n==0)SystemClock.sleep(8);
                }
            } catch(IllegalStateException failure){abortOutput(failure);}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
            finally { stopWorkers(); }
        }
        void stopWorkers() {
            synchronized(this){running=false;notifyAll();}
            try{pipe.close();}catch(IOException ignored){}
        }
        void close() {
            stopWorkers();
            output.removeOnRoutingChangedListener(routeChanged);
            try{input.stop();}catch(IllegalStateException ignored){}
            if(writer!=null)writer.interrupt();
            try{
                if(reader!=null)reader.join(400);
                if(writer!=null)writer.join(400);
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            input.release();output.release();
            if(wave!=null)try{wave.close();}catch(IOException ignored){}
        }
    }
}
