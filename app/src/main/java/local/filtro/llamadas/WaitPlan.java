package local.filtro.llamadas;

/** Decides which fixed phrase comes next while the owner makes up their mind. Main thread only. */
final class WaitPlan {
    enum Step { NONE, NUDGE, HOLD, GOODBYE, HANG_UP }
    static final long NUDGE_MS=4500, HOLD_MS=2500, OWNER_MS=25_000, AFTER_GOODBYE_MS=700;
    private static final int MAX_NUDGES=2;
    private int nudges;
    private boolean held,goodbye;

    /** @param quietMs since the caller or the filter last made a sound
     *  @param replied whether the caller has said something that could be a name or a reason */
    Step next(long quietMs,boolean replied){
        if(goodbye)return quietMs>=AFTER_GOODBYE_MS?Step.HANG_UP:Step.NONE;
        if(!replied){
            if(quietMs<NUDGE_MS)return Step.NONE;
            if(nudges==MAX_NUDGES)return Step.HANG_UP;
            nudges++;return Step.NUDGE;
        }
        if(!held){
            if(quietMs<HOLD_MS)return Step.NONE;
            held=true;return Step.HOLD;
        }
        if(quietMs<OWNER_MS)return Step.NONE;
        goodbye=true;return Step.GOODBYE;
    }
}
