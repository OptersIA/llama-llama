package local.filtro.llamadas;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class CallOverlayTest {
    @Test public void overlayExistsOnlyForARealCallWithPermission(){
        assertTrue(CallOverlay.shouldShow(true,true));
        assertFalse(CallOverlay.shouldShow(true,false));  // No call: never started, no demo mode any more.
        assertFalse(CallOverlay.shouldShow(false,true));
        assertFalse(CallOverlay.shouldShow(false,false));
    }

    @Test public void farewellIsForStrangersAndHiddenNumbersOnly(){
        assertTrue(PhoneService.deservesFarewell(ContactsHelper.Match.STRANGER,false,false));
        assertTrue(PhoneService.deservesFarewell(ContactsHelper.Match.UNAVAILABLE,true,false));
        assertFalse(PhoneService.deservesFarewell(ContactsHelper.Match.CONTACT,false,false));
        assertFalse(PhoneService.deservesFarewell(ContactsHelper.Match.UNAVAILABLE,false,false)); // Could be a contact.
        assertFalse(PhoneService.deservesFarewell(ContactsHelper.Match.STRANGER,false,true));
    }
    @Test public void farewellMarkShowsOnlyNextToWhatTheCallerSaid(){
        assertTrue(new Records.Recent("a",1,"","Dijo: «Hola»",PhoneService.FAREWELL,"",false).farewell());
        var silent=new Records.Recent("a",1,"","",PhoneService.FAREWELL,"",false);
        assertFalse(silent.farewell());assertEquals(PhoneService.FAREWELL,silent.summary());
        assertFalse(new Records.Recent("a",1,"","Dijo: «Hola»",PhoneService.REJECTED,"",false).farewell());
    }

    @Test public void hangingUpInThePhoneAppCountsAsRejecting(){
        assertTrue(PhoneService.ownerHungUp(android.telecom.DisconnectCause.REJECTED,false));
        assertTrue(PhoneService.ownerHungUp(android.telecom.DisconnectCause.LOCAL,false));
        assertFalse(PhoneService.ownerHungUp(android.telecom.DisconnectCause.LOCAL,true)); // The filter hung up.
        assertFalse(PhoneService.ownerHungUp(android.telecom.DisconnectCause.REMOTE,false));
        assertFalse(PhoneService.ownerHungUp(android.telecom.DisconnectCause.MISSED,false));
    }
    @Test public void theFilterHangingUpAlsoSaysFarewell(){
        assertTrue(PhoneService.filterHungUp(true,SilenceMonitor.END_REASON));
        assertTrue(PhoneService.filterHungUp(true,PhoneService.NOTED_REASON));
        assertTrue(PhoneService.filterHungUp(true,PhoneService.ENDED_BY_FILTER));
        assertFalse(PhoneService.filterHungUp(true,"Quien llamaba colgó"));
        assertFalse(PhoneService.filterHungUp(true,PhoneService.TAKEN));
        assertFalse(PhoneService.filterHungUp(false,SilenceMonitor.END_REASON));
    }
    @Test public void contactsNeverGetTheCardUnlessFilteredByHand(){
        assertFalse(PhoneService.wantsCard(false,true,ContactsHelper.Match.CONTACT));
        assertFalse(PhoneService.wantsCard(false,false,ContactsHelper.Match.UNAVAILABLE)); // Still looking.
        assertTrue(PhoneService.wantsCard(false,true,ContactsHelper.Match.STRANGER));
        assertTrue(PhoneService.wantsCard(false,true,ContactsHelper.Match.UNAVAILABLE));
        assertTrue(PhoneService.wantsCard(true,true,ContactsHelper.Match.CONTACT));
    }

    @Test public void detachedReplacedOrUnboundCallActionsAreRejected(){
        assertTrue(CallOverlay.acceptsCallAction(true,true,"a","a"));
        assertFalse(CallOverlay.acceptsCallAction(false,true,"a","a"));
        assertFalse(CallOverlay.acceptsCallAction(true,false,"a","a"));
        assertFalse(CallOverlay.acceptsCallAction(true,true,"a","b"));
        assertFalse(CallOverlay.acceptsCallAction(true,true,"",""));
    }

    @Test public void splitButtonsOnlyWhileRingingUntilTheReceptionistHandlesTheCall(){
        assertTrue(CallOverlay.splitStage(true,false));
        assertFalse(CallOverlay.splitStage(true,true));   // "Filtrar llamada" or automatic: full console.
        assertFalse(CallOverlay.splitStage(false,true));
        assertFalse(CallOverlay.splitStage(false,false));
    }

    @Test public void defaultPositionSitsMidScreenBelowTheIncomingBanner(){
        assertEquals(816,CallOverlay.defaultOverlayY(2400,605));  // 34% of a tall phone.
        assertEquals(605,CallOverlay.defaultOverlayY(1200,605));  // Never above the 220dp floor.
        int y=CallOverlay.clampY(CallOverlay.defaultOverlayY(2400,605),2400,1400,99,429);
        assertEquals(571,y); // A tall stage-two card is lifted so the hang-up area stays clear.
    }



    @Test public void homeActionCannotCrossCallsEvenWhenRenderPrecedesPostedClick(){
        var active=new java.util.concurrent.atomic.AtomicReference<>("call-a");
        var executed=new java.util.ArrayList<String>();
        var tap=new TapBinding<>(active::get,(String expected)->{
            if(PhoneService.matchesCall(expected,active.get()))executed.add(expected);
        });
        tap.down();tap.up();active.set("call-b");tap.click();
        assertTrue(executed.isEmpty());
        tap.down();tap.up();tap.click();
        assertEquals(java.util.List.of("call-b"),executed);
        assertFalse(PhoneService.matchesCall("",""));
        assertTrue(PhoneService.alreadyDisconnecting(false,android.telecom.Call.STATE_DISCONNECTING));
        assertTrue(PhoneService.alreadyDisconnecting(false,android.telecom.Call.STATE_DISCONNECTED));
    }

    @Test public void reusedCaptionBubblesFollowTheWidthCapOfTheirRole(){
        assertTrue(Screen.Ui.hasMaxWidth(VoiceEngine.CALLER));
        assertTrue(Screen.Ui.hasMaxWidth(VoiceEngine.AGENT));
        assertFalse(Screen.Ui.hasMaxWidth(VoiceEngine.OWNER));
        assertFalse(Screen.Ui.hasMaxWidth(""));
    }

    @Test public void measuredCardGrowthAndRotationRespectBottomClearance(){
        assertEquals(36,CallOverlay.clampY(-8,800,220,36,156));
        assertEquals(400,CallOverlay.clampY(400,800,220,36,156));
        assertEquals(244,CallOverlay.clampY(400,800,400,36,156));
        assertEquals(400,CallOverlay.clampY(400,800,54,36,96));
        assertEquals(36,CallOverlay.clampY(400,400,208,36,156));
        assertEquals(0,CallOverlay.clampY(400,160,80,36,96));
    }

    @Test public void overlayPositionUsesMidScreenKeyUntilSavedAndSurvivesNewConfig(){
        Map<String,Integer> stored=new HashMap<>(),staged=new HashMap<>();
        ClassLoader loader=getClass().getClassLoader();
        var editor=(SharedPreferences.Editor)Proxy.newProxyInstance(loader,new Class[]{SharedPreferences.Editor.class},
                (proxy,method,args)->switch(method.getName()){
                    case "putInt" -> {staged.put((String)args[0],(Integer)args[1]);yield proxy;}
                    case "apply" -> {stored.putAll(staged);staged.clear();yield null;}
                    default -> throw new AssertionError(method);
                });
        var prefs=(SharedPreferences)Proxy.newProxyInstance(loader,new Class[]{SharedPreferences.class},
                (proxy,method,args)->switch(method.getName()){
                    case "getInt" -> stored.getOrDefault((String)args[0],(Integer)args[1]);
                    case "getBoolean" -> true; // Config's model migration already ran.
                    case "getString" -> args[1];
                    case "edit" -> editor;
                    default -> throw new AssertionError(method);
                });
        Context app=new ContextWrapper(null){
            @Override public Context getApplicationContext(){return this;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
        };
        stored.put("overlayY",68); // A 0.7.0 top-of-screen position is ignored after the upgrade.
        Config first=new Config(app);
        assertEquals(816,first.overlayY(816));
        first.saveOverlayY(246);
        assertEquals(Integer.valueOf(246),stored.get("overlayYMid"));
        assertEquals(246,new Config(app).overlayY(100));
    }
}
