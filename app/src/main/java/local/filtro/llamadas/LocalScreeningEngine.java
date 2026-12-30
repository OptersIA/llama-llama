package local.filtro.llamadas;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The simple filter: plays the greeting, turns what the caller answers into text, once, and leaves the
 * decision to the owner. No AI, no key and no conversation.
 */
class LocalScreeningEngine implements VoiceEngine, SpeechText.Listener {
    /** The far end needs a moment before it hears anything; without this the first word is lost. */
    private static final int LEAD_IN_MS=1200, VOICED_MS=1000, ENDLESS_MS=25_000;
    /** How people pick up a conversation, not who they are or what they want. */
    private static final Set<String> SMALL_TALK=Set.of(("bueno buenos buenas buen dia dias tarde tardes noche noches hola alo si no que tal como esta "
            +"disculpe disculpa perdon oiga oye mande quien con tengo gusto escucha escucho oigo bien alguien ahi ok gracias").split(" "));
    private final Config config;
    private final Events events;
    private final CallSettings settings;
    private final Transcript transcript=new Transcript();
    private final WaitPlan plan=new WaitPlan();
    private final SilenceMonitor.CallerVoice callerVoice=new SilenceMonitor.CallerVoice();
    private SpeechText speech;
    private boolean greetPending,textless;
    /** The caller has had their turn: nothing they say from here on is taken. */
    private volatile boolean heard;
    private volatile boolean closed;
    private volatile long greetingEnds=Long.MAX_VALUE;
    private volatile int voicedMs;
    private final Runnable timeout=()->fail("La voz del saludo no estuvo lista a tiempo");

    LocalScreeningEngine(Config config,Events events,CallSettings settings){
        this.config=config;this.events=events;this.settings=settings;
    }
    long now(){return android.os.SystemClock.elapsedRealtime();}
    byte[] phrase(String text){return Phrases.cached(config.app,text);}

    @Override public void open(int ms,String ignoredKey){
        LineAccess.main.postDelayed(timeout,events.preview()?20_000:ms);
        String greeting=settings.greeting();
        Phrases.prepare(config.app,List.of(greeting),why->{
            if(closed)return;
            LineAccess.main.removeCallbacks(timeout);
            if(!why.isEmpty()){fail(why);return;}
            events.ready();
            if(!closed && !events.preview())Phrases.prepare(config.app,Phrases.all(greeting),later->{});
        });
        if(!events.preview())speech=new SpeechText(config.app,settings.selection().model(),settings.selection().voice(),this);
    }
    private void fail(String why){if(!closed){close();events.failed(why);}}

    @Override public void greet(){
        if(speech!=null)speech.start();
        greetPending=true;
    }
    /** The greeting waits for the call audio, so none of it is lost while the line opens. */
    @Override public void awaitCallAudio(boolean waiting){
        if(waiting || !greetPending || closed)return;
        greetPending=false;
        String greeting=settings.greeting();
        byte[] words=phrase(greeting);
        if(words==null){fail("Falta el audio del saludo");return;}
        byte[] pcm=new byte[LEAD_IN_MS*48+words.length];
        System.arraycopy(words,0,pcm,LEAD_IN_MS*48,words.length);
        greetingEnds=now()+pcm.length/48;
        transcript.filter(greeting);
        play(pcm);publish();
    }
    private void play(byte[] pcm){
        try{events.play(pcm);}
        catch(Exception e){fail("No se pudo reproducir el saludo");}
    }
    private void say(String text){
        byte[] pcm=phrase(text);
        if(pcm==null)return;
        transcript.filter(text);play(pcm);publish();
    }
    private void publish(){if(!closed)events.captions(transcript.captions(),transcript.callerWords());}

    /** Used only by "Escuchar" in settings. */
    @Override public void speak(String ignored){
        byte[] pcm=phrase(settings.greeting());
        if(pcm==null){fail("Falta el audio del saludo");return;}
        play(pcm);
        if(!closed)events.audioDone();
    }
    @Override public boolean guide(String text){return false;}
    @Override public boolean ownerDecides(){return true;}
    WaitPlan.Said said(){
        if(voicedMs>=ENDLESS_MS)return WaitPlan.Said.ENDLESS;
        if(introduces(transcript.callerWords()))return WaitPlan.Said.ANSWER;
        int words=transcript.callerWordCount();
        // A "¿Bueno?" said over the greeting is not an answer to it.
        if(voicedMs<VOICED_MS && (voicedMs==0 || words<2))return WaitPlan.Said.NOTHING;
        return textless?WaitPlan.Said.ANSWER:words==0?WaitPlan.Said.VOICE:WaitPlan.Said.GREETING;
    }
    /** At least two words of their own: neither small talk nor an echo of ours. */
    boolean introduces(String words){
        Set<String> ours=ourWords();
        return Arrays.stream(plain(words).split(" ")).filter(word->!word.isEmpty() && !SMALL_TALK.contains(word) && !ours.contains(word)).count()>=2;
    }
    private Set<String> ourWords;
    private Set<String> ourWords(){
        if(ourWords==null){
            ourWords=new HashSet<>();
            for(String phrase:Phrases.all(settings.greeting()))ourWords.addAll(List.of(plain(phrase).split(" ")));
        }
        return ourWords;
    }
    @Override public Quiet quiet(long quietMs){
        switch(plan.next(quietMs,said())){
            case NUDGE -> say(Phrases.NUDGE);
            case HOLD -> {
                heard=true;transcript.over();
                if(speech!=null)speech.finish();
                say(Phrases.HOLD);
                if(!closed)events.introduced();
            }
            case GOODBYE -> {say(Phrases.GOODBYE);return Quiet.GOODBYE;}
            case HANG_UP -> {return heard?Quiet.HANG_UP_NOTED:Quiet.HANG_UP_UNANSWERED;}
            case NONE -> {}
        }
        return Quiet.NOTHING;
    }
    @Override public int secondsLeft(long quietMs){return plan.secondsLeft(quietMs);}
    @Override public void input(byte[] pcm,int count){
        if(closed || heard)return;
        long time=now();
        if(callerVoice.feed(time,pcm,count) && time>greetingEnds)voicedMs+=count/48;
        SpeechText target=speech;
        if(target!=null)target.feed(pcm,count);
    }
    /** Our own phrases can come back as an echo in the call audio; those are not the caller's words. */
    boolean echo(String words){
        String[] heard=plain(words).split(" ");
        if(heard.length<4)return false;
        Set<String> ours=ourWords();
        int same=0;
        for(String word:heard)if(ours.contains(word))same++;
        return same*5>=heard.length*4;
    }
    private static String plain(String words){
        return java.text.Normalizer.normalize(words,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","")
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+"," ").strip();
    }
    @Override public void partial(String words){
        if(closed)return;
        if(echo(words)){transcript.partial("");publish();return;}
        transcript.partial(words);active();publish();
    }
    /** Words that arrive after the caller's turn were said before: they do not give the owner more time. */
    private void active(){if(!heard)events.transcriptActivity(true);}
    @Override public void words(String words){
        if(closed)return;
        if(echo(words)){transcript.partial("");publish();return;}
        transcript.caller(words);active();publish();
    }
    @Override public void finished(){if(!closed){transcript.settle();publish();}}
    /** The call goes on without text: the owner can still answer it. */
    @Override public void stopped(String why){
        if(closed)return;
        textless=true;
        if(heard && transcript.callerWordCount()>0){finished();return;}
        transcript.notice("No se pudo pasar la voz a texto. "+why+".");publish();
    }
    @Override public void close(){
        if(closed)return;
        closed=true;
        LineAccess.main.removeCallbacks(timeout);
        if(speech!=null)speech.close();
    }
}
