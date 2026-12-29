package local.filtro.llamadas;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalScreeningTest {
    private static final byte[] VOICE=new byte[4800];
    private final List<Integer> played=new ArrayList<>();
    private final List<String> failures=new ArrayList<>();
    private String captions="",caller="";
    private long clock=1000;
    private boolean missing;
    private int introductions;
    private final LocalScreeningEngine engine=new LocalScreeningEngine(null,new VoiceEngine.Events(){
        public void ready(){}
        public void failed(String why){failures.add(why);}
        public void play(byte[] pcm){played.add(pcm.length);}
        public void captions(String text,String last){captions=text;caller=last;}
        public void introduced(){introductions++;}
    },new VoiceEngine.CallSettings(new VoiceEngine.Selection(Config.LOCAL,"device","es-MX"),"","",Config.DEFAULT_GREETING,"")){
        @Override long now(){return clock;}
        @Override byte[] phrase(String text){return missing?null:VOICE;}
    };
    @Test public void greetingWaitsForTheCallAudioAndIsSaidOnce(){
        engine.greet();engine.awaitCallAudio(true);
        assertTrue(played.isEmpty());
        engine.awaitCallAudio(false);engine.awaitCallAudio(false);
        assertEquals(List.of(1200*48+VOICE.length),played);
        assertEquals("Filtro　"+Config.DEFAULT_GREETING,captions);
        assertTrue(engine.ownerDecides());assertFalse(engine.guide("algo"));
    }
    @Test public void missingGreetingHandsTheCallBack(){
        missing=true;engine.greet();engine.awaitCallAudio(false);
        assertEquals(1,failures.size());assertTrue(played.isEmpty());
    }
    @Test public void callerWordsAppearAsTheyAreSaidAndTheOwnerKeepsDeciding(){
        engine.greet();engine.awaitCallAudio(false);
        engine.partial("soy Juan");
        assertTrue(captions.endsWith("Quien llama　soy Juan"));
        engine.partial("soy Juan Ruiz");engine.words("Soy Juan Ruiz");engine.partial("del taller");
        assertTrue(captions.endsWith("Quien llama　Soy Juan Ruiz del taller"));
        assertEquals("Soy Juan Ruiz del taller",caller);
        assertEquals(0,introductions); // Still speaking.
        assertEquals(VoiceEngine.Quiet.NOTHING,engine.quiet(WaitPlan.HOLD_MS));
        assertEquals(2,played.size()); // Asked to hold, not hung up.
        assertEquals(1,introductions);
        assertEquals(VoiceEngine.Quiet.NOTHING,engine.quiet(20_000));
        engine.quiet(WaitPlan.OWNER_MS);assertEquals(3,played.size());
        assertEquals(VoiceEngine.Quiet.HANG_UP_NOTED,engine.quiet(WaitPlan.AFTER_GOODBYE_MS));
        assertEquals(1,introductions);
    }
    @Test public void silentCallerIsAskedTwiceAndThenTheCallEnds(){
        engine.greet();engine.awaitCallAudio(false);
        assertEquals(VoiceEngine.Quiet.NOTHING,engine.quiet(-500));
        for(int i=2;i<=3;i++){engine.quiet(WaitPlan.NUDGE_MS);assertEquals(i,played.size());}
        assertEquals(VoiceEngine.Quiet.HANG_UP_UNANSWERED,engine.quiet(WaitPlan.NUDGE_MS));
        assertEquals(0,introductions); // Nobody is told about a robot that waits for a voice.
    }
    @Test public void aVoiceWithoutTextStillCountsAsAnAnswer(){
        engine.greet();engine.awaitCallAudio(false);
        clock+=60_000;
        assertFalse(engine.replied());
        ByteBuffer loud=ByteBuffer.allocate(1920).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<960;i++)loud.putShort((short)(2000*Math.sin(i/10.0)));
        for(int i=0;i<40;i++){engine.input(loud.array(),1920);clock+=40;}
        assertTrue(engine.replied());
    }
    @Test public void echoOfTheGreetingIsNotTheCaller(){
        engine.greet();engine.awaitCallAudio(false);
        engine.words("gracias por intentar comunicarte conmigo por favor dime cual es tu nombre");
        assertEquals("",caller);
        engine.words("Hola, soy Ana");assertEquals("Hola, soy Ana",caller);
    }
    @Test public void lostRecognizerIsReportedWithoutEndingTheCall(){
        engine.greet();engine.awaitCallAudio(false);engine.partial("soy Eva");
        engine.stopped("Motivo");
        assertTrue(captions.contains("soy Eva"));assertTrue(captions.contains("No se pudo pasar la voz a texto"));
        assertTrue(failures.isEmpty());
        engine.close();String before=captions;engine.words("tarde");assertEquals(before,captions);
    }
    @Test public void captionsSplitIntoTheRightBubbles(){
        engine.greet();engine.awaitCallAudio(false);engine.words("Hola buenas tardes");
        var turns=Screen.turns(captions);
        assertEquals(List.of(VoiceEngine.AGENT,VoiceEngine.CALLER),turns.stream().map(Screen.Turn::role).toList());
    }
    private static byte[] wav(int rate,int channels,int frames,int value,boolean openSize){
        ByteBuffer b=ByteBuffer.allocate(44+10+frames*channels*2).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(0).putInt(0x45564157).putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)channels)
                .putInt(rate).putInt(rate*channels*2).putShort((short)(channels*2)).putShort((short)16);
        b.putInt(0x5453494c).putInt(1).putShort((short)7); // An odd chunk before the audio.
        b.putInt(0x61746164).putInt(openSize?-1:frames*channels*2);
        for(int i=0;i<frames*channels;i++)b.putShort((short)(i%2==0?value:-value));
        return b.array();
    }
    @Test public void wavFromAnyVoiceBecomes24kMonoAtACallLevel(){
        byte[] same=WavPcm.read(wav(24000,1,2400,3000,false));
        assertEquals(4800,same.length);
        assertEquals(WavPcm.PEAK,ByteBuffer.wrap(same).order(ByteOrder.LITTLE_ENDIAN).getShort(0));
        assertEquals(4800,WavPcm.read(wav(16000,1,1600,3000,true)).length,40);
        assertEquals(4800,WavPcm.read(wav(48000,2,4800,3000,false)).length,40);
        assertThrows(IllegalArgumentException.class,()->WavPcm.read(new byte[60]));
    }
    @Test public void speechCheckNeedsTheRealSentence(){
        assertEquals(6,SpeechCheck.score("hola soy Laura Perez y llamo por la entrega de un paquete"));
        assertTrue(SpeechCheck.score("Hola, soy Laura Pérez y llamo por la")>=SpeechCheck.NEEDED);
        assertTrue(SpeechCheck.score("hola qué tal, llamo luego")<SpeechCheck.NEEDED);
        assertEquals("es-US",SpeechCheck.spanish(List.of("en-US","es-ES","es-US")));
        assertEquals("es-AR",SpeechCheck.spanish(List.of("en-US","es-AR")));
        assertEquals("",SpeechCheck.spanish(List.of("en-US")));
    }
    @Test public void doubledAudioKeepsEverySampleAcrossPackets(){
        var doubler=new AudioUserService.Doubler();
        byte[] first=doubler.convert(new byte[]{100,0,(byte)200,0}),second=doubler.convert(new byte[]{100,0});
        assertArrayEquals(new byte[]{50,0,100,0,(byte)150,0,(byte)200,0},first);
        assertArrayEquals(new byte[]{(byte)150,0,100,0},second);
    }
}
