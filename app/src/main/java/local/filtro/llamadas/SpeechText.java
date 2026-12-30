package local.filtro.llamadas;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Speech to text for audio the app already has, never the microphone: the recognizer reads a pipe.
 * Recognizers end a session on their own after a pause, so sessions are chained and the audio that
 * arrives between two of them waits in {@link #queue}. Main thread, except {@link #feed}.
 */
final class SpeechText {
    static final String ON_DEVICE="device", DEFAULT="default", SERVICE="service:";
    interface Listener {
        void partial(String words);
        void words(String words);
        /** It failed: no more text will arrive. */
        void stopped(String why);
        /** All the audio before {@link SpeechText#finish} is text by now. */
        default void finished(){}
    }
    private static final int RATE=16000, MAX_QUEUED=1500, MAX_FAILURES=8, FINISH_MS=4000;
    private static final byte[] LAST={};
    private final Context context;
    private final String mode,language;
    private final Listener listener;
    private final PcmResampler resampler=new PcmResampler(24000,RATE);
    private final LinkedBlockingQueue<byte[]> queue=new LinkedBlockingQueue<>(MAX_QUEUED);
    private final Object pipeLock=new Object();
    private ParcelFileDescriptor readEnd;
    private ParcelFileDescriptor.AutoCloseOutputStream writeEnd;
    private SpeechRecognizer recognizer;
    private volatile boolean closed;
    /** No more audio is taken; and later, the recognizer has been given all of it. */
    private volatile boolean sealed,drained;
    private boolean started;
    private int session,failures;
    private long sessionStart;
    private String pending="";
    private final Runnable begin=this::begin,finished=this::finished;

    SpeechText(Context context,String mode,String language,Listener listener){
        this.context=context;this.mode=mode;this.language=language;this.listener=listener;
    }
    static Intent intent(String language){
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
    }
    static SpeechRecognizer create(Context context,String mode){
        if(ON_DEVICE.equals(mode))return SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        if(mode.startsWith(SERVICE))
            return SpeechRecognizer.createSpeechRecognizer(context,ComponentName.unflattenFromString(mode.substring(SERVICE.length())));
        return SpeechRecognizer.createSpeechRecognizer(context);
    }
    void start(){
        if(started || closed)return;
        started=true;
        Thread writer=new Thread(this::write,"speech-pipe");
        writer.setDaemon(true);writer.start();
        begin();
    }
    /** Any thread. */
    synchronized void feed(byte[] pcm24k,int count){
        if(closed || sealed)return;
        byte[] converted=resampler.convert(pcm24k,count);
        if(converted.length==0)return;
        while(!queue.offer(converted))queue.poll();
    }
    /** Takes no more audio, waits for the words of what it already has and then closes by itself. */
    void finish(){
        synchronized(this){
            if(closed || sealed)return;
            sealed=true;
            while(!queue.offer(LAST))queue.poll();
        }
        LineAccess.main.postDelayed(finished,FINISH_MS); // Not every recognizer answers to the end of the audio.
    }
    private void finished(){
        if(closed)return;
        String kept=pending;pending="";
        close();
        if(!kept.isEmpty())listener.words(kept);
        listener.finished();
    }
    private void write(){
        try{
            while(!closed){
                byte[] packet=queue.take();
                if(packet==LAST){drained=true;closeWriteEnd();return;}
                while(!closed){
                    ParcelFileDescriptor.AutoCloseOutputStream out;
                    synchronized(pipeLock){
                        while(writeEnd==null && !closed)pipeLock.wait();
                        out=writeEnd;
                    }
                    if(out==null)return;
                    try{out.write(packet);break;}
                    catch(IOException sessionEnded){
                        // Keep the packet for the next session.
                        synchronized(pipeLock){if(writeEnd==out)writeEnd=null;}
                    }
                }
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
    private void begin(){
        if(closed)return;
        if(drained){finished();return;}
        final int mine=++session;
        try{
            if(recognizer==null)recognizer=create(context,mode);
            ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
            readEnd=pipe[0];
            recognizer.setRecognitionListener(new Results(mine));
            sessionStart=SystemClock.elapsedRealtime();
            recognizer.startListening(intent(language)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE,readEnd)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT,1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,RATE)
                    .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,RecognizerIntent.EXTRA_AUDIO_SOURCE));
            synchronized(pipeLock){writeEnd=new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]);pipeLock.notifyAll();}
            if(drained)closeWriteEnd(); // The audio ended while this session was starting.
        }catch(IOException | RuntimeException e){
            Log.w("Filtro","speech start",e);
            stop("El reconocedor de voz no arrancó");
        }
    }
    /** Any thread. The recognizer reads the end of the file and gives its last words. */
    private void closeWriteEnd(){
        ParcelFileDescriptor.AutoCloseOutputStream out;
        synchronized(pipeLock){out=writeEnd;writeEnd=null;pipeLock.notifyAll();}
        try{if(out!=null)out.close();}catch(IOException ignored){}
    }
    private void closePipe(){
        closeWriteEnd();
        try{if(readEnd!=null)readEnd.close();}catch(IOException ignored){}
        readEnd=null;
    }
    private void end(int which,int error){
        if(closed || which!=session)return;
        session++; // Late callbacks of this session are ignored.
        closePipe();
        if(!pending.isEmpty()){String kept=pending;pending="";failures=0;listener.words(kept);}
        if(closed)return;
        if(drained){finished();return;}
        boolean silence=error==0 || error==SpeechRecognizer.ERROR_NO_MATCH || error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
        boolean tooFast=SystemClock.elapsedRealtime()-sessionStart<500;
        if(!silence)Log.w("Filtro","speech error "+error+" mode="+mode);
        if(error==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE){
            stop("Falta el idioma español en el reconocedor de voz");return;
        }
        if(!silence || tooFast){
            if(++failures>=MAX_FAILURES){stop("El reconocedor de voz falló (código "+error+")");return;}
            if(!silence && recognizer!=null){recognizer.destroy();recognizer=null;}
            LineAccess.main.postDelayed(begin,150L*failures);
        }else{failures=0;LineAccess.main.post(begin);}
    }
    private void stop(String why){
        if(closed)return;
        close();listener.stopped(why);
    }
    void close(){
        if(closed)return;
        closed=true;
        LineAccess.main.removeCallbacks(begin);LineAccess.main.removeCallbacks(finished);
        closePipe();queue.clear();queue.offer(new byte[0]); // Wakes the writer so it can leave.
        if(recognizer!=null){
            try{recognizer.destroy();}catch(RuntimeException e){Log.w("Filtro","speech close",e);}
            recognizer=null;
        }
    }
    private static String first(Bundle results){
        ArrayList<String> list=results==null?null:results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list==null || list.isEmpty() || list.get(0)==null?"":list.get(0).strip();
    }
    private final class Results implements RecognitionListener {
        final int mine;
        Results(int mine){this.mine=mine;}
        private boolean active(){return !closed && mine==session;}
        private void accept(Bundle results){
            String words=first(results);
            pending="";
            if(!words.isEmpty()){failures=0;listener.words(words);}
        }
        @Override public void onPartialResults(Bundle results){
            if(!active())return;
            String words=first(results);
            if(words.isEmpty())return;
            pending=words;failures=0;listener.partial(words);
        }
        @Override public void onSegmentResults(Bundle results){if(active())accept(results);}
        @Override public void onEndOfSegmentedSession(){end(mine,0);}
        @Override public void onResults(Bundle results){if(active()){accept(results);end(mine,0);}}
        @Override public void onError(int error){end(mine,error);}
        @Override public void onReadyForSpeech(Bundle params){}
        @Override public void onBeginningOfSpeech(){}
        @Override public void onRmsChanged(float level){}
        @Override public void onBufferReceived(byte[] buffer){}
        @Override public void onEndOfSpeech(){}
        @Override public void onEvent(int type,Bundle params){}
    }
}
