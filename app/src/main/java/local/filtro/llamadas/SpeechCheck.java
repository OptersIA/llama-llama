package local.filtro.llamadas;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.SystemClock;
import android.speech.RecognitionService;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.SpeechRecognizer;
import android.util.Log;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Finds a recognizer on this phone that really reads the audio the app hands it. The phone's voice says
 * a sentence into a pipe, never out loud, so a recognizer that ignored the pipe and opened the
 * microphone cannot pass.
 */
final class SpeechCheck {
    static final String SENTENCE="Hola, soy Laura Pérez y llamo por la entrega de un paquete.";
    private static final List<String> KEYWORDS=List.of("hola","laura","perez","llamo","entrega","paquete");
    static final int NEEDED=4;
    record Attempt(String mode,String language){}
    /** {@code mode} is empty when nothing worked. */
    record Result(String mode,String language,String heard,String detail){
        boolean passed(){return !mode.isEmpty();}
        boolean onDevice(){return SpeechText.ON_DEVICE.equals(mode);}
    }

    private final Context app;
    private final Consumer<String> progress;
    private final Consumer<Result> done;
    private final ArrayDeque<Attempt> attempts=new ArrayDeque<>();
    private final StringBuilder detail=new StringBuilder();
    private SpeechText speech;
    private SpeechRecognizer support;
    private byte[] pcm;
    private volatile boolean closed;
    private volatile int turn;

    SpeechCheck(Context context,Consumer<String> progress,Consumer<Result> done){
        app=context.getApplicationContext();this.progress=progress;this.done=done;
    }
    static int score(String heard){
        String plain=" "+Normalizer.normalize(heard,Normalizer.Form.NFD).replaceAll("\\p{M}","")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ")+" ";
        int found=0;
        for(String word:KEYWORDS)if(plain.contains(" "+word+" "))found++;
        return found;
    }
    /** Mexican Spanish first, then the closest one the recognizer has. */
    static String spanish(Collection<String> languages){
        for(String wanted:new String[]{"es-MX","es-US","es-419","es-ES"})
            for(String have:languages)if(wanted.equalsIgnoreCase(have.replace('_','-')))return have;
        for(String have:languages)if(have.toLowerCase(Locale.ROOT).startsWith("es"))return have;
        return "";
    }
    void start(){
        progress.accept("Preparando la voz del teléfono…");
        Phrases.prepare(app,List.of(SENTENCE),why->{
            if(closed)return;
            if(!why.isEmpty()){finish(new Result("","","",why));return;}
            byte[] words=Phrases.cached(app,SENTENCE);
            if(words==null){finish(new Result("","","","Falta el audio de prueba"));return;}
            pcm=words;
            if(SpeechRecognizer.isOnDeviceRecognitionAvailable(app))askSupport();
            else{detail.append("Sin reconocedor propio del teléfono.\n");addOthers();next();}
        });
    }
    private void askSupport(){
        progress.accept("Buscando el español en el reconocedor del teléfono…");
        Runnable late=()->supported(List.of(),List.of());
        try{
            support=SpeechRecognizer.createOnDeviceSpeechRecognizer(app);
            support.checkRecognitionSupport(SpeechText.intent("es-MX"),LineAccess.main::post,new RecognitionSupportCallback(){
                @Override public void onSupportResult(RecognitionSupport s){
                    LineAccess.main.removeCallbacks(late);
                    supported(s.getInstalledOnDeviceLanguages(),s.getSupportedOnDeviceLanguages());
                }
                @Override public void onError(int error){LineAccess.main.removeCallbacks(late);late.run();}
            });
            LineAccess.main.postDelayed(late,5000);
        }catch(RuntimeException e){Log.w("Filtro","support",e);late.run();}
    }
    private boolean answered;
    private void supported(List<String> installed,List<String> downloadable){
        if(closed || answered)return;
        answered=true;
        String ready=spanish(installed),missing=spanish(downloadable);
        detail.append("Idiomas instalados: ").append(installed.isEmpty()?"sin datos":String.join(", ",installed)).append('\n');
        if(!ready.isEmpty())attempts.add(new Attempt(SpeechText.ON_DEVICE,ready));
        else{
            if(!missing.isEmpty() && support!=null){
                try{
                    support.triggerModelDownload(SpeechText.intent(missing));
                    detail.append("Se pidió descargar el español (").append(missing).append("). Si la prueba falla, repítela en unos minutos.\n");
                }catch(RuntimeException e){Log.w("Filtro","download",e);}
            }
            attempts.add(new Attempt(SpeechText.ON_DEVICE,missing.isEmpty()?"es-MX":missing));
        }
        // Destroying it at once could cancel the download request on its way to the service.
        SpeechRecognizer old=support;support=null;
        if(old!=null)LineAccess.main.postDelayed(old::destroy,2000);
        addOthers();next();
    }
    private void addOthers(){
        List<String> services=new ArrayList<>();
        for(ResolveInfo found:app.getPackageManager().queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE),0)){
            if(found.serviceInfo==null)continue;
            String name=new ComponentName(found.serviceInfo.packageName,found.serviceInfo.name).flattenToString();
            // Google's speech service works on the phone; try it before the ones that use the internet.
            if(found.serviceInfo.packageName.equals("com.google.android.tts"))services.add(0,name);
            else services.add(name);
        }
        for(String name:services)attempts.add(new Attempt(SpeechText.SERVICE+name,"es-MX"));
        if(services.isEmpty() && SpeechRecognizer.isRecognitionAvailable(app))attempts.add(new Attempt(SpeechText.DEFAULT,"es-MX"));
    }
    private void next(){
        if(closed)return;
        Attempt attempt=attempts.poll();
        if(attempt==null){finish(new Result("","","",detail.toString().strip()));return;}
        progress.accept("Probando "+name(attempt.mode())+"…");
        final int mine=++turn;
        Transcript heard=new Transcript();
        Runnable late=()->decide(mine,attempt,heard,"sin respuesta a tiempo");
        speech=new SpeechText(app,attempt.mode(),attempt.language(),new SpeechText.Listener(){
            private void check(){if(score(heard.callerWords())>=NEEDED){LineAccess.main.removeCallbacks(late);decide(mine,attempt,heard,"");}}
            public void partial(String words){heard.partial(words);check();}
            public void words(String words){heard.caller(words);check();}
            public void stopped(String why){LineAccess.main.removeCallbacks(late);decide(mine,attempt,heard,why);}
        });
        speech.start();
        SpeechText target=speech;
        Thread feeder=new Thread(()->{
            // At the pace of a real call: some recognizers drop audio that arrives all at once.
            byte[] packet=new byte[1920];
            long due=SystemClock.elapsedRealtime();
            for(int at=-24000;at<pcm.length+48000*4 && !closed && mine==turn;at+=packet.length){
                java.util.Arrays.fill(packet,(byte)0);
                if(at>=0 && at<pcm.length)System.arraycopy(pcm,at,packet,0,Math.min(packet.length,pcm.length-at));
                target.feed(packet,packet.length);
                due+=40;SystemClock.sleep(Math.max(0,due-SystemClock.elapsedRealtime()));
            }
        },"speech-check");
        feeder.setDaemon(true);feeder.start();
        LineAccess.main.postDelayed(late,pcm.length/48+9000);
    }
    private void decide(int mine,Attempt attempt,Transcript heard,String why){
        if(closed || mine!=turn)return;
        turn++;
        if(speech!=null){speech.close();speech=null;}
        String words=heard.callerWords();
        if(score(words)>=NEEDED){finish(new Result(attempt.mode(),attempt.language(),words,""));return;}
        detail.append(name(attempt.mode())).append(" (").append(attempt.language()).append("): ")
                .append(words.isEmpty()?(why.isEmpty()?"no entendió":why):"entendió «"+words+"»").append('\n');
        next();
    }
    static String name(String mode){
        if(SpeechText.ON_DEVICE.equals(mode))return "reconocedor del teléfono";
        if(mode.startsWith(SpeechText.SERVICE))return "reconocedor "+mode.substring(SpeechText.SERVICE.length()).replaceFirst("/.*","");
        return "reconocedor predeterminado";
    }
    private void finish(Result result){
        if(closed)return;
        close();done.accept(result);
    }
    void close(){
        if(closed)return;
        closed=true;turn++;
        if(speech!=null){speech.close();speech=null;}
        if(support!=null){support.destroy();support=null;}
    }
}
