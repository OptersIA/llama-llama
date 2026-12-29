package local.filtro.llamadas;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyUseTest {
    @Test public void recordingBecomesPlayableOnlyAfterDataSizeIsPatched()throws Exception{
        var path=java.nio.file.Files.createTempFile("phone-recording",".wav");
        try(var file=new java.io.RandomAccessFile(path.toFile(),"rw")){
            file.setLength(48);
            assertFalse(RecordActivity.finalizedAudio(path.toFile()));
            file.seek(40);file.write(new byte[]{4,0,0,0});
            assertTrue(RecordActivity.finalizedAudio(path.toFile()));
        }finally{java.nio.file.Files.delete(path);}
    }
    @Test public void lateAudioBindingClaimsEligibleCallExactlyOnce(){
        var lookup=new ContactsHelper.Lookup(new ContactsHelper.Identity("13800138000",1));
        assertFalse(lookup.claimAutomatic(false,true,true,true));
        assertFalse(lookup.claimAutomatic(true,false,true,true));
        assertFalse(lookup.claimAutomatic(true,true,false,true));
        lookup.result=ContactsHelper.Match.STRANGER;
        assertFalse(lookup.claimAutomatic(true,true,true,lookup.permits(lookup.identity,true,false)));
        assertFalse(lookup.claimAutomatic(true,true,true,lookup.permits(lookup.identity,false,true)));
        assertTrue(lookup.claimAutomatic(true,true,true,lookup.permits(lookup.identity,true,true)));
        assertFalse(lookup.claimAutomatic(true,true,true,true));
    }
    @Test public void formalInformativeCallsNotifyAndSpamTestsAndUnansweredCallsStayQuiet(){
        for(String silent:List.of("Spam","Cobranza"))assertFalse(ResultNotice.eligible(true,false,silent));
        for(String category:List.of("Entrega","Conocido","Otro","")){
            assertTrue(ResultNotice.eligible(true,false,category));
            assertFalse(ResultNotice.eligible(false,false,category));
            assertFalse(ResultNotice.eligible(true,true,category));
        }
        assertTrue(ResultNotice.notificationId("record")>PhoneService.ERROR_NOTICE);
    }
    @Test public void callbackIsStructuredAndShownOnceAlongsideNumber(){
        var row=new Records.Recent("id",1,"Conocido","Llamar mañana","fin","5512345678",true);
        assertEquals("Pide que le llames · Conocido",row.label());assertEquals("5512345678",row.displayNumber());
        var empty=new Records.Recent("id",1,"","","Quien llamaba colgó","",false);
        assertEquals("",empty.label());assertEquals("Quien llamaba colgó",empty.summary());assertEquals("Número oculto",empty.displayNumber());
    }
    @Test public void expiredLimitFiresOnceAndReleasedLimitCannotAffectNextCall(){
        AtomicInteger stops=new AtomicInteger();
        var previous=new PhoneService.TalkLimit(stops::incrementAndGet);
        previous.cancel();previous.run();assertEquals(0,stops.get());
        var active=new PhoneService.TalkLimit(stops::incrementAndGet);
        assertEquals(180_000,PhoneService.MAX_TALK_MS);
        active.run();active.run();assertEquals(1,stops.get());
    }
}
