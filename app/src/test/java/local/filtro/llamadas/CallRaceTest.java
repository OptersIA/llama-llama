package local.filtro.llamadas;

import android.os.IBinder;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;

public class CallRaceTest {
    @Test public void retryAndFinalCheckIgnoreRemovedOrReplacedCall(){
        int[] state={android.telecom.Call.STATE_ACTIVE},requests={0},alerts={0};
        var attempt=new PhoneService.DisconnectRetry(()->state[0],()->requests[0]++,()->alerts[0]++);
        attempt.retry.run();assertEquals(1,requests[0]);
        state[0]=android.telecom.Call.STATE_DISCONNECTED;
        attempt.retry.run();attempt.verify.run();
        assertEquals(1,requests[0]);assertEquals(0,alerts[0]);
    }
    @Test public void finalDeadlineRestoresMicEvenWhenDisconnectingSkipsTheRetry(){
        for(int state:new int[]{android.telecom.Call.STATE_ACTIVE,android.telecom.Call.STATE_DISCONNECTING}){
            var outcome=new PhoneService.CallOutcome();outcome.sent=true;outcome.requestedReason=PhoneService.ENDED_BY_FILTER;
            var mic=new PhoneService.MicState();mic.acquire(false);
            int[] requests={0};
            var attempt=new PhoneService.DisconnectRetry(()->state,()->requests[0]++,()->{
                assertEquals("No se pudo colgar. Cuelga tú o toma la llamada",outcome.hangupFailed());
                assertFalse(mic.release());
            });
            attempt.retry.run();assertTrue(outcome.sent);assertTrue(mic.owned);
            assertEquals(state==android.telecom.Call.STATE_ACTIVE?1:0,requests[0]);
            attempt.verify.run();assertFalse(outcome.sent);assertEquals(PhoneService.ENDED_BY_FILTER,outcome.requestedReason);assertFalse(mic.owned);
            assertTrue(PhoneService.actionAllowed("take",state,outcome.sent));
        }
    }
    @Test public void handbackShowsRestoredMicAndOwnerCanMuteAgainWhileActive(){
        for(boolean original:new boolean[]{false,true}){
            var mic=new PhoneService.MicState();mic.acquire(original);
            assertTrue(mic.muted);mic.release();
            assertEquals(original,mic.muted);assertFalse(mic.owned);
            assertTrue(mic.canToggle(false,true,android.telecom.Call.STATE_ACTIVE));
            assertEquals(!original,mic.toggle());assertEquals(!original,mic.muted);
            assertFalse(mic.canToggle(false,true,android.telecom.Call.STATE_DISCONNECTING));
        }
    }
    @Test public void lateLocalEndAfterHandbackClearsAlertAndKeepsEmptySilenceResultQuiet(){
        var outcome=new PhoneService.CallOutcome();outcome.sent=true;outcome.requestedReason=SilenceMonitor.END_REASON;
        outcome.hangupFailed();
        String state=outcome.endReason(android.telecom.DisconnectCause.LOCAL);
        assertEquals(SilenceMonitor.END_REASON,state);
        assertFalse(ResultNotice.eligible(true,false,"",false));
        assertTrue(ResultNotice.eligible(true,false,"",true));
        var cleared=new java.util.ArrayList<Integer>();
        ResultNotice.clearServiceNotices(cleared::add);
        assertEquals(java.util.List.of(701,702),cleared);
        outcome.reset();assertEquals("Terminaste la llamada",outcome.endReason(android.telecom.DisconnectCause.LOCAL));
    }
    @Test public void handbackInterventionOrRemoteDisconnectOverridesOriginalSilenceReason(){
        for(boolean toggle:new boolean[]{false,true}){
            var outcome=new PhoneService.CallOutcome();
            var mic=new PhoneService.MicState();mic.acquire(false);
            outcome.sent=true;outcome.requestedReason=SilenceMonitor.END_REASON;
            outcome.hangupFailed();mic.release();
            if(toggle)assertTrue(outcome.toggleMic(mic)); // muting an already restored, open microphone
            String remote=outcome.endReason(android.telecom.DisconnectCause.REMOTE);
            assertEquals("Quien llamaba colgó",remote);
            String local=outcome.endReason(android.telecom.DisconnectCause.LOCAL);
            assertEquals(toggle?"Terminaste la llamada":SilenceMonitor.END_REASON,local);
            outcome.reset();assertFalse(outcome.ownerIntervened);
        }
    }
    @Test public void ownerCanTakeDuringDisconnectingBeforeDeadline(){
        int state=android.telecom.Call.STATE_DISCONNECTING;
        assertTrue(PhoneService.actionAllowed("take",state,true));
        assertTrue(PhoneService.actionAllowed("take",state,false));
        assertFalse(PhoneService.actionAllowed("answer",state,false));
        assertFalse(PhoneService.actionAllowed("take",android.telecom.Call.STATE_DISCONNECTED,true));
    }
    @Test public void synchronousGuideCaptionCanReleaseItsSessionBeforeGuideReturns(){
        var monitor=new SilenceMonitor();var current=new SilenceMonitor[]{monitor};
        var selection=new VoiceEngine.Selection(Config.GEMINI,"test","Kore");
        var engine=new GeminiLiveEngine(null,new VoiceEngine.Events(){
            public void ready(){} public void failed(String why){fail(why);}
            public void captions(String words,String lastCaller){current[0]=null;}
        },"desconocido",selection){@Override boolean send(org.json.JSONObject event){return true;}};
        assertTrue(engine.guide("pregunta a qué hora llega"));
        assertFalse(PhoneService.sameGuideSession(engine,null,monitor,current[0]));
        assertFalse(PhoneService.sameGuideSession(engine,engine,monitor,current[0]));
    }
    @Test public void localHangupRequiresAnUnqualifiedOwnerCommand(){
        for(String command:new String[]{"Cuelga"," ¡cuélgale! ","termina la llamada"})assertTrue(PhoneService.immediateHangup(command));
        for(String guide:new String[]{"dile que no y cuelga","pregunta de qué empresa","no cuelgues"})assertFalse(PhoneService.immediateHangup(guide));
    }
    @Test public void staleOpenMicSnapshotBeforeMuteAckIsNotAnOwnerAction(){
        var mic=new PhoneService.MicState();
        var outcome=new PhoneService.CallOutcome();
        mic.acquire(false);
        outcome.observeMute(mic,false,false);
        assertTrue(mic.awaitingAck);
        assertTrue(mic.muted);
        assertFalse(mic.actual);
        assertFalse(outcome.ownerIntervened);
        outcome.observeMute(mic,true,false);
        assertTrue(mic.actual);
        assertFalse(mic.awaitingAck);
        assertFalse(outcome.ownerIntervened);
    }
    @Test public void nativeUnmuteDuringFilteringCountsAsAnOwnerAction(){
        var mic=new PhoneService.MicState();
        var outcome=new PhoneService.CallOutcome();
        mic.acquire(false);
        outcome.observeMute(mic,true,false);
        assertFalse(outcome.ownerIntervened);
        outcome.observeMute(mic,false,false);
        assertFalse(mic.muted);
        assertFalse(mic.requested);
        assertTrue(outcome.ownerIntervened);
        outcome.observeMute(mic,true,false);
        assertTrue(mic.requested);
        assertTrue(outcome.ownerIntervened);
    }
    @Test public void handbackRestoreEchoAndNativeMuteHaveDifferentLocalEndReasons(){
        var mic=new PhoneService.MicState();
        var outcome=new PhoneService.CallOutcome();
        mic.acquire(false);
        outcome.observeMute(mic,true,false);
        outcome.sent=true;
        outcome.requestedReason=SilenceMonitor.END_REASON;
        outcome.hangupFailed();
        assertFalse(mic.release());
        outcome.observeMute(mic,true,true);
        assertTrue(mic.awaitingAck);
        assertFalse(mic.muted);
        assertFalse(outcome.ownerIntervened);
        outcome.observeMute(mic,false,true);
        assertFalse(mic.awaitingAck);
        assertFalse(outcome.ownerIntervened);
        int local=android.telecom.DisconnectCause.LOCAL;
        assertEquals(SilenceMonitor.END_REASON,outcome.endReason(local));

        outcome.observeMute(mic,true,true);
        assertTrue(mic.muted);
        assertTrue(outcome.ownerIntervened);
        assertEquals("Terminaste la llamada",outcome.endReason(local));
    }
    @Test public void micStartsMutedCanToggleAndRestoresOriginalOnTakeover(){
        for(boolean original:new boolean[]{false,true}){
            var mic=new PhoneService.MicState();
            mic.acquire(original);assertTrue(mic.owned);assertTrue(mic.muted);
            assertFalse(mic.toggle());assertTrue(mic.toggle());assertFalse(mic.toggle());
            assertEquals(original,mic.release());assertFalse(mic.owned);
        }
    }
    @Test public void guideCancelsOnlyUnsentFinishAndKeepsItsRecordedInformation(){
        var outcome=new PhoneService.CallOutcome();
        outcome.recordTool("end","Entrega","En la puerta",false,true,android.telecom.Call.STATE_ACTIVE,new PhoneService.StreamLoss(),()->{});
        assertTrue(outcome.resumeAfterGuide());assertNull(outcome.pending);
        assertEquals("En la puerta",outcome.notes.note);
        outcome.pending="next";outcome.sent=true;
        assertFalse(outcome.resumeAfterGuide());assertEquals("next",outcome.pending);
    }
    private static CallLine brokenOutput(Exception failure,int[] attempts)throws Exception{
        var binder=(ILineAudio)Proxy.newProxyInstance(CallRaceTest.class.getClassLoader(),new Class[]{ILineAudio.class},
                (proxy,method,args)->{attempts[0]++;throw failure;});
        var line=new CallLine(binder,"call",null,false);
        // Exercise the live CallLine binder methods without opening Android audio devices.
        var open=CallLine.class.getDeclaredField("open");
        open.setAccessible(true);open.setBoolean(line,true);
        return line;
    }
    @Test public void playFailureFollowedByRemoteHangupAt100msDoesNotAlert()throws Exception{
        var loss=new PhoneService.StreamLoss();
        int[] attempts={0};
        var line=brokenOutput(new IllegalStateException("enqueue stopped"),attempts);
        Runnable closed=()->loss.start("Se cortó",0);
        loss.play(line,new byte[2],closed);
        assertTrue(loss.pending());
        loss.play(line,new byte[2],()->fail("duplicate play failure"));
        assertEquals(0,loss.interrupt(line,()->fail("duplicate interrupt failure")));
        assertEquals(1,attempts[0]);
        assertNull(loss.confirm(100,android.telecom.Call.STATE_DISCONNECTED,false));
        loss.cancel();
        assertNull(loss.confirm(600,android.telecom.Call.STATE_ACTIVE,false));
    }
    @Test public void binderFailureFromPlayOrInterruptAlertsOnlyAfter600msActive()throws Exception{
        for(boolean interrupt:new boolean[]{false,true}){
            var loss=new PhoneService.StreamLoss();
            int[] attempts={0};
            var line=brokenOutput(new android.os.RemoteException("line closed"),attempts);
            Runnable closed=()->loss.start("Se cortó",25);
            if(interrupt)assertEquals(0,loss.interrupt(line,closed));
            else loss.play(line,new byte[2],closed);
            assertEquals(1,attempts[0]);
            assertNull(loss.confirm(624,android.telecom.Call.STATE_ACTIVE,false));
            assertEquals("Se cortó",loss.confirm(625,android.telecom.Call.STATE_ACTIVE,false));
        }
    }
    @Test public void finishDuringEofGracePreservesDeliveryForResultNotification(){
        var loss=new PhoneService.StreamLoss();
        var outcome=new PhoneService.CallOutcome();
        loss.start("EOF",0);
        assertNull(loss.confirm(100,android.telecom.Call.STATE_ACTIVE,false));
        var saved=new java.util.ArrayList<Records.Recent>();
        Runnable persist=()->saved.add(new Records.Recent("call",0,outcome.notes.category,outcome.notes.note,
                "En llamada","",outcome.notes.needsCallback));
        assertFalse(outcome.recordTool("finish","Entrega","Paquete en la puerta",false,true,android.telecom.Call.STATE_ACTIVE,loss,persist));
        assertEquals("finish",outcome.pending);
        assertTrue(loss.pending());assertFalse(outcome.sent);
        loss.cancel(); // Telecom delivered DISCONNECTED before the grace timer.
        assertNull(loss.confirm(600,android.telecom.Call.STATE_DISCONNECTED,outcome.sent));
        assertEquals(1,saved.size());
        Records.Recent row=saved.get(0);
        assertTrue(ResultNotice.eligible(true,false,outcome.notes.category));
        assertEquals("Entrega",row.label());assertEquals("Paquete en la puerta",row.summary());
        assertEquals(row.summary(),outcome.notes.note);
    }
    @Test public void disconnectingFinishUpdatesNotesWithoutRequestingAnotherHangup(){
        var outcome=new PhoneService.CallOutcome();
        var saved=new java.util.ArrayList<String>();
        assertFalse(outcome.recordTool("late","Conocido","Llámame",true,true,android.telecom.Call.STATE_DISCONNECTING,new PhoneService.StreamLoss(),
                ()->saved.add(outcome.notes.note)));
        assertNull(outcome.pending);assertTrue(outcome.notes.needsCallback);
        assertEquals(java.util.List.of("Llámame"),saved);
    }
    @Test public void remoteDisconnectWithin100msOfEofDoesNotRaiseAnAudioFault(){
        var loss=new PhoneService.StreamLoss();
        loss.start("EOF",0);
        assertNull(loss.confirm(100,android.telecom.Call.STATE_DISCONNECTED,false));
        loss.cancel();
        assertFalse(loss.pending());
        assertNull(loss.confirm(610,android.telecom.Call.STATE_ACTIVE,false));
    }
    @Test public void persistentActiveStreamLossReportsOnceAfterGracePeriod(){
        var loss=new PhoneService.StreamLoss();
        loss.start("Se cortó",10);
        assertNull(loss.confirm(609,android.telecom.Call.STATE_ACTIVE,false));
        assertEquals("Se cortó",loss.confirm(611,android.telecom.Call.STATE_ACTIVE,false));
        assertNull(loss.confirm(612,android.telecom.Call.STATE_ACTIVE,false));
    }
    @Test public void lateNumberPresentationAndRepeatedNumbersInvalidateOldDecisions(){
        var hidden=new ContactsHelper.Identity(null,2);
        var visible=new ContactsHelper.Identity("13800138000",1);
        var old=new ContactsHelper.Lookup(hidden);old.result=ContactsHelper.Match.STRANGER;
        assertTrue(old.permits(hidden,true,true));
        assertFalse(old.permits(visible,true,true));
        assertFalse(old.permits(new ContactsHelper.Identity(null,1),true,true));
        var again=new ContactsHelper.Lookup(hidden);
        assertFalse(old.current(again,hidden));
        assertFalse(again.permits(hidden,true,true)); // New lookup is still unresolved.
    }
    @Test public void modelHandshakeCannotUseDeadRemovedOrReplacementAudioService(){
        Object original=new Object();
        assertTrue(PhoneService.sameLiveLine(original,original,true));
        assertFalse(PhoneService.sameLiveLine(original,original,false));
        assertFalse(PhoneService.sameLiveLine(original,null,false));
        assertFalse(PhoneService.sameLiveLine(original,new Object(),true));
        var decision=new ContactsHelper.Lookup(new ContactsHelper.Identity(null,2));
        decision.result=ContactsHelper.Match.STRANGER;
        assertFalse(decision.permits(decision.identity,true,false));
    }
    @Test public void changedIdentityRetainsOnlyAnExplicitManualRequest(){
        var initial=new ContactsHelper.Lookup(new ContactsHelper.Identity(null,2));
        var first=initial.replacement(new ContactsHelper.Identity("23456789",1),true);
        var latest=first.replacement(new ContactsHelper.Identity("23456789",1,"sip"),false);
        assertTrue(latest.manualPending);assertFalse(latest.resolved);
        assertFalse(first.current(latest,latest.identity));
        assertFalse(initial.replacement(first.identity,false).manualPending);
    }
    @Test public void audioLossIsNormalOnlyAfterDisconnectStarts(){
        assertTrue(PhoneService.alreadyDisconnecting(true,android.telecom.Call.STATE_ACTIVE));
        assertTrue(PhoneService.alreadyDisconnecting(false,android.telecom.Call.STATE_DISCONNECTING));
        assertTrue(PhoneService.alreadyDisconnecting(false,android.telecom.Call.STATE_DISCONNECTED));
        assertFalse(PhoneService.alreadyDisconnecting(false,android.telecom.Call.STATE_ACTIVE));
    }
    private IBinder binder(){
        return (IBinder)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{IBinder.class},
                (proxy,method,args)->method.getName().equals("isBinderAlive")?true:null);
    }
    @Test public void staleProbeCannotPublishSuccessOrFailureOverNewBinding(){
        var state=new LineAccess.BindingState();IBinder first=binder(),second=binder();
        long old=state.advance(first);
        state.advance(null);assertFalse(state.current(old,first));
        long now=state.advance(second);
        assertFalse(state.current(old,first));assertFalse(state.current(now,first));assertTrue(state.current(now,second));
        state.advance(first);assertFalse(state.current(old,first));
    }
    @Test public void sentDisconnectCannotBeCancelled(){
        var end=new PhoneService.CallOutcome();end.pending="one";
        assertFalse(end.cancel("two"));assertFalse(end.sent);assertTrue(end.cancel("one"));
        end.pending="two";end.sent=true;assertFalse(end.cancel("two"));
        end.reset();assertFalse(end.sent);assertNull(end.pending);
    }
}
