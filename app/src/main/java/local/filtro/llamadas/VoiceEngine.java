package local.filtro.llamadas;

interface VoiceEngine {
    /** Speaker names used in every caption line: "role　words". */
    String CALLER="Quien llama", AGENT="Filtro", OWNER="Tú";
    String CANNOT_GUIDE="Ahora no se puede enviar. Inténtalo cuando la IA esté hablando con la persona.";

    record Selection(String provider,String model,String voice){}
    record CallSettings(Selection selection,String encryptedKey,String rules,String greeting,String callerContext){}
    /** What to do with a caller who has gone quiet; only for engines where the owner decides. */
    enum Quiet { NOTHING, GOODBYE, HANG_UP_UNANSWERED, HANG_UP_NOTED }
    interface Events {
        void ready();
        void failed(String message);
        default void play(byte[] pcm)throws Exception {}
        default void play(byte[] pcm,String silenceCommand)throws Exception {play(pcm);}
        default boolean preview(){return false;}
        default String previewTarget(){return "";}
        default void commandRejected(String reason){}
        default void guideAccepted(String text){}
        default void guideRejected(String reason,String text){commandRejected(reason);}
        default void silenceReceipt(String id,boolean accepted){}
        default void audioDone(){}
        /** Whoever calls has had their turn and only the owner's decision is missing; once per call. */
        default void introduced(){}
        default void newOutputStream(){}
        default int interrupt()throws Exception {return 0;}
        default void captions(String text,String lastCaller){}
        default void transcriptActivity(boolean caller){}
        default void transcriptActivity(boolean caller,String silenceCommand){transcriptActivity(caller);}
        default boolean tool(String id,String category,String note,boolean finish,Boolean callback){return true;}
        default boolean cancelTool(String id){return false;}
    }
    default void open(int connectTimeoutMs){open(connectTimeoutMs,"");}
    void open(int connectTimeoutMs,String temporaryKey);
    void greet();
    default void updateCallerContext(String context){}
    default void awaitCallAudio(boolean waiting){}
    void speak(String instruction);
    boolean guide(String text);
    /** True when no AI talks for the owner: only fixed phrases are played and the owner always decides. */
    default boolean ownerDecides(){return false;}
    default Quiet quiet(long quietMs){return Quiet.NOTHING;}
    /** Seconds the owner has left to decide before the filter hangs up, or 0. */
    default int secondsLeft(long quietMs){return 0;}
    default boolean promptSilence(int attempt){return false;}
    default String silenceCommand(){return "";}
    default boolean awaitingGuideAck(){return false;}
    default boolean silencePausedForGuide(){return awaitingGuideAck();}
    default String guideFailure(){return CANNOT_GUIDE;}
    void input(byte[] pcm24k,int count);
    default void input(byte[] pcm24k,int count,boolean live){input(pcm24k,count);}
    default boolean finishingSpeech(){return false;}
    void close();

    static VoiceEngine create(Config config,Events events,CallSettings settings){
        if(!Config.GEMINI.equals(settings.selection().provider()))return new LocalScreeningEngine(config,events,settings);
        SocketVoiceEngine engine=new GeminiLiveEngine(config,events,settings.callerContext(),settings.selection());
        engine.callSettings=settings;
        return engine;
    }
}
