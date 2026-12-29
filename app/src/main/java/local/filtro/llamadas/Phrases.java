package local.filtro.llamadas;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** The fixed phrases, spoken by the phone's own voice and kept as PCM so a call never waits for them. */
final class Phrases {
    static final String NUDGE="¿Hola? Por favor, dime tu nombre y el motivo de tu llamada.";
    static final String HOLD="Gracias. Espera un momento en la línea, por favor.";
    static final String GOODBYE="Por ahora no puedo contestar. Tu mensaje quedó anotado. Hasta luego.";
    static List<String> all(String greeting){return List.of(greeting,NUDGE,HOLD,GOODBYE);}

    private static final Map<String,byte[]> memory=new ConcurrentHashMap<>();
    private static final long TIMEOUT_MS=20_000;

    static byte[] cached(Context c,String text){
        byte[] pcm=memory.get(text);
        if(pcm!=null)return pcm;
        File file=file(c,text);
        if(!file.isFile())return null;
        try{
            pcm=Files.readAllBytes(file.toPath());
            if(pcm.length<4800)return null;
            memory.put(text,pcm);return pcm;
        }catch(IOException e){return null;}
    }
    private static File file(Context c,String text){
        try{
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return new File(c.getFilesDir(),"frase-"+String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,hash)).substring(0,24)+".pcm");
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    /** Main thread. Speaks whatever is not cached yet; {@code done} gets "" or the reason it failed. */
    static void prepare(Context context,List<String> texts,Consumer<String> done){
        Context app=context.getApplicationContext();
        ArrayDeque<String> missing=new ArrayDeque<>();
        for(String text:texts)if(cached(app,text)==null)missing.add(text);
        if(missing.isEmpty()){LineAccess.main.post(()->done.accept(""));return;}
        new Phrases(app,missing,done).open();
    }

    private final Context app;
    private final ArrayDeque<String> missing;
    private final Consumer<String> done;
    private final Runnable timeout=()->finish("La voz del teléfono no respondió");
    private TextToSpeech speech;
    private boolean finished;
    private Phrases(Context app,ArrayDeque<String> missing,Consumer<String> done){
        this.app=app;this.missing=missing;this.done=done;
    }
    private void open(){
        LineAccess.main.postDelayed(timeout,TIMEOUT_MS);
        speech=new TextToSpeech(app,status->LineAccess.main.post(()->opened(status)));
    }
    private void opened(int status){
        if(finished)return;
        if(status!=TextToSpeech.SUCCESS){finish("El teléfono no tiene una voz instalada (Ajustes → Texto a voz)");return;}
        if(!chooseSpanish()){finish("Falta la voz en español (Ajustes → Texto a voz → Instalar datos de voz)");return;}
        speech.setSpeechRate(0.95f);
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            @Override public void onStart(String id){}
            @Override public void onDone(String id){LineAccess.main.post(()->written());}
            @Override public void onError(String id){onError(id,TextToSpeech.ERROR);}
            @Override public void onError(String id,int code){
                LineAccess.main.post(()->finish("La voz del teléfono falló (código "+code+")"));
            }
        });
        next();
    }
    private boolean chooseSpanish(){
        for(String tag:new String[]{"es-MX","es-US","es-ES","es"}){
            Locale locale=Locale.forLanguageTag(tag);
            if(speech.setLanguage(locale)<TextToSpeech.LANG_AVAILABLE)continue;
            // Prefer a voice that works without internet; the default for the language may be a network one.
            Voice now=speech.getVoice();
            if(now!=null && now.isNetworkConnectionRequired() && speech.getVoices()!=null){
                for(Voice v:speech.getVoices()){
                    if(!v.isNetworkConnectionRequired() && v.getLocale().getLanguage().equals("es")
                            && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)){speech.setVoice(v);break;}
                }
            }
            return true;
        }
        return false;
    }
    /** Deletes the audio of greetings that are no longer used. */
    static void keepOnly(Context c,List<String> texts){
        List<File> used=texts.stream().map(text->file(c,text)).toList();
        File[] files=c.getFilesDir().listFiles((dir,name)->name.startsWith("frase-"));
        if(files!=null)for(File f:files)if(!used.contains(f))f.delete();
        memory.keySet().retainAll(texts);
    }
    private static int drafts;
    private final int draftNumber=++drafts;
    private File draft(){return new File(app.getCacheDir(),"frase"+draftNumber+".wav");}
    private void next(){
        if(finished)return;
        if(missing.isEmpty()){finish("");return;}
        if(speech.synthesizeToFile(missing.element(),null,draft(),"frase")!=TextToSpeech.SUCCESS)
            finish("La voz del teléfono no pudo leer el saludo");
    }
    private void written(){
        if(finished)return;
        try{
            byte[] pcm=WavPcm.read(Files.readAllBytes(draft().toPath()));
            if(pcm.length<4800)throw new IOException("audio vacío");
            String text=missing.remove();
            File target=file(app,text),part=new File(target.getPath()+".tmp");
            Files.write(part.toPath(),pcm);
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
            memory.put(text,pcm);
            next();
        }catch(IOException | RuntimeException e){
            Log.w("Filtro","phrase",e);
            finish("No se pudo preparar el audio del saludo");
        }
    }
    private void finish(String why){
        if(finished)return;
        finished=true;
        LineAccess.main.removeCallbacks(timeout);
        if(speech!=null)speech.shutdown();
        draft().delete();
        done.accept(why);
    }
}
