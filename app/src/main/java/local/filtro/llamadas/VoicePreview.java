package local.filtro.llamadas;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import org.json.JSONObject;

final class VoicePreview implements VoiceEngine.Events {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayDeque<byte[]> queue=new ArrayDeque<>();
    private final Consumer<String> result;
    private final String instruction,target;
    private final VoiceEngine engine;
    private static final int MAX_PCM_BYTES=24000*2*40;
    private long accepted;
    private volatile long playedBytes;
    private volatile boolean generated,closed;
    private final Runnable timeout=()->finish("La prueba tardó demasiado");

    /** Plays the greeting out loud on this phone, never into a call. */
    VoicePreview(Config config,String greeting,VoiceEngine.Selection selection,Consumer<String> result){
        this.target=greeting;this.instruction="Di solo esta frase: "+JSONObject.quote(greeting);this.result=result;
        engine=VoiceEngine.create(config,this,new VoiceEngine.CallSettings(selection,"",config.rules(),greeting,"prueba de voz"));
    }
    void start(String temporaryKey){
        new Thread(this::playback,"voice-preview").start();
        main.postDelayed(timeout,45_000);
        engine.open(12_000,temporaryKey);
    }
    public boolean preview(){return true;}
    public String previewTarget(){return target;}
    public void ready(){if(!closed)engine.speak(instruction);}
    public void failed(String why){finish(why);}
    public void play(byte[] pcm){
        if(closed || generated || pcm.length==0)return;
        if(!fits(accepted-playedBytes,pcm.length)){finish("El saludo es demasiado largo");return;}
        synchronized(queue){accepted+=pcm.length;queue.add(pcm);queue.notifyAll();}
    }
    static boolean fits(long unplayed,int incoming){return incoming<=MAX_PCM_BYTES-unplayed;}
    public void audioDone(){
        if(closed || generated)return;
        generated=true;engine.close();
        synchronized(queue){queue.notifyAll();}
    }
    private AudioTrack newTrack(){
        AudioFormat format=new AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
        int min=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(format)
                .setBufferSizeInBytes(Math.max(4800,min)).setTransferMode(AudioTrack.MODE_STREAM).build();
    }
    private void playback(){
        AudioTrack track=null;
        try{
            while(!closed){
                byte[] chunk;
                synchronized(queue){
                    while(!closed && queue.isEmpty() && !generated && playedBytes==accepted)queue.wait();
                    if(closed)return;
                    chunk=queue.poll();
                    if(chunk==null && generated && playedBytes>=accepted){
                        if(track==null)report("No llegó audio");
                        else{
                            Log.i("ReceptionistPreview","played PCM frames="+playedBytes/2+" rate=24000");
                            report("Así sonará tu saludo");
                        }
                        return;
                    }
                }
                if(chunk!=null){
                    if(track==null){track=newTrack();track.setStartThresholdInFrames(1);track.play();}
                    for(int offset=0;offset<chunk.length && !closed;){
                        int n=track.write(chunk,offset,Math.min(1920,chunk.length-offset),AudioTrack.WRITE_NON_BLOCKING);
                        if(n<0){report("No se pudo reproducir ("+n+")");return;}
                        offset+=n;
                        playedBytes=2*Integer.toUnsignedLong(track.getPlaybackHeadPosition());
                        if(n==0)Thread.sleep(8);
                    }
                }else Thread.sleep(8);
                if(track!=null)playedBytes=2*Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(RuntimeException e){report("No se pudo reproducir · "+e.getClass().getSimpleName());}
        finally{
            if(track!=null){
                try{if(track.getPlayState()==AudioTrack.PLAYSTATE_PLAYING){track.pause();track.flush();}}
                finally{track.release();}
            }
        }
    }
    private void report(String status){main.post(()->finish(status));}
    private void finish(String status){if(!closed){close();result.accept(status);}}
    void close(){
        if(closed)return;
        closed=true;main.removeCallbacks(timeout);
        if(!generated)engine.close();
        synchronized(queue){queue.clear();queue.notifyAll();}
    }
}
