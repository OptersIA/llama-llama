package local.filtro.llamadas;

/** Decides which fixed phrase comes next. The filter listens until HOLD and never again. Main thread only. */
final class WaitPlan {
    enum Step { NONE, NUDGE, HOLD, GOODBYE, HANG_UP }
    /** What came from the caller: nothing, a voice without words, only a greeting, maybe a name or a reason, or speech without a pause. */
    enum Said { NOTHING, VOICE, GREETING, ANSWER, ENDLESS }
    static final long NUDGE_MS=4500, HOLD_MS=2500, OWNER_MS=25_000, AFTER_GOODBYE_MS=700;
    private static final int MAX_NUDGES=2;
    private int nudges;
    private boolean askedAgain,held,goodbye;

    /** @param quietMs since the caller or the filter last made a sound; only the filter counts after HOLD */
    Step next(long quietMs,Said said){
        if(goodbye)return quietMs>=AFTER_GOODBYE_MS?Step.HANG_UP:Step.NONE;
        if(held){
            if(quietMs<OWNER_MS)return Step.NONE;
            goodbye=true;return Step.GOODBYE;
        }
        // "¿Bueno? Buenas tardes" gets the question once more; after that, whatever was said will do.
        boolean unclear=said==Said.VOICE || said==Said.GREETING,settled=unclear && (askedAgain || nudges==MAX_NUDGES);
        boolean soon=said==Said.ANSWER || (said==Said.GREETING && !settled);
        if(said!=Said.ENDLESS && quietMs<(soon?HOLD_MS:NUDGE_MS))return Step.NONE;
        if(settled || said==Said.ANSWER || said==Said.ENDLESS){held=true;return Step.HOLD;}
        if(nudges==MAX_NUDGES)return Step.HANG_UP;
        nudges++;askedAgain=unclear;return Step.NUDGE;
    }
    /** Seconds the owner has left to decide, or 0 when it is not their turn. */
    int secondsLeft(long quietMs){
        return held && !goodbye?(int)Math.max(1,(OWNER_MS-Math.max(0,quietMs)+999)/1000):0;
    }
}
