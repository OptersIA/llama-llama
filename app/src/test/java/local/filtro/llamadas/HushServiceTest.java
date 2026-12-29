package local.filtro.llamadas;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

public class HushServiceTest {
    private static final ContactsHelper.Match STRANGER=ContactsHelper.Match.STRANGER;
    @Test public void onlyAStrangerTheFilterCanAnswerIsKeptQuiet(){
        assertEquals("",HushService.mustRing(STRANGER,false,true,true,true));
        assertEquals("es un contacto",HushService.mustRing(ContactsHelper.Match.CONTACT,false,true,true,true));
        assertEquals("no se sabe si es un contacto",HushService.mustRing(ContactsHelper.Match.UNAVAILABLE,false,true,true,true));
        assertEquals("no se sabe si es un contacto",HushService.mustRing(null,false,true,true,true));
        assertEquals("hay otra llamada",HushService.mustRing(STRANGER,true,true,true,true));
        assertEquals("falta preparar la voz",HushService.mustRing(STRANGER,false,false,true,true));
        // Without its own notices the app could not make the phone ring if the filter failed later.
        assertEquals("los avisos de la app están apagados",HushService.mustRing(STRANGER,false,true,false,true));
        assertEquals("falta vincular la app",HushService.mustRing(STRANGER,false,true,true,false));
    }
    @Test public void nothingIsKeptQuietUntilItIsChosen(){
        assertEquals(0,Config.ringDelay(0));
        assertEquals(5,Config.ringDelay(5));
        assertEquals(2,Config.ringDelay(1));assertEquals(2,Config.ringDelay(-3));assertEquals(15,Config.ringDelay(90));
    }
    @Test public void androidIsOnlyOfferedTheServiceAfterTheOwnerChoosesIt()throws Exception{
        String manifest=read("src/main/AndroidManifest.xml");
        int service=manifest.indexOf("android:name=\".HushService\"");
        String declared=manifest.substring(service,manifest.indexOf("</service>",service));
        assertTrue(declared.contains("android:enabled=\"false\""));
        assertTrue(declared.contains("android:permission=\"android.permission.BIND_SCREENING_SERVICE\""));
        assertTrue(declared.contains("android.telecom.CallScreeningService"));
    }
    private static String read(String path)throws Exception{
        return new String(Files.readAllBytes(Path.of(path)),java.nio.charset.StandardCharsets.UTF_8);
    }
    private static String body(String name,String signature)throws Exception{
        String code=read("src/main/java/local/filtro/llamadas/"+name+".java");
        int start=code.indexOf(signature);
        assertTrue(signature,start>=0);
        return code.substring(start,code.indexOf("\n    }",start));
    }
    private static void ordered(String code,String... steps){
        int end=0;
        for(String step:steps){
            int pos=code.indexOf(step,end);
            assertTrue("Missing or out of order: "+step,pos>=0);
            end=pos+step.length();
        }
    }
    /** What a quiet call may never do is get lost: every way out of the filter ends with the phone ringing or shaking. */
    @Test public void aQuietCallTheFilterCannotTakeRingsAfterAll()throws Exception{
        ordered(body("PhoneService","private final Runnable autoAnswer="),"begin(armed())","if(hushed)ringAfterAll(why)");
        ordered(body("PhoneService","private void failure(String why)"),"!answerSent && ringing()","ringAfterAll(why);return;",
                "mic.owned=false","release(","showNotice(true)","Bell.shake(this)");
        ordered(body("PhoneService","private void startLookup("),"postDelayed(unanswered,UNANSWERED_MS)","Match.STRANGER)ringAfterAll(","autoAnswer");
        ordered(body("PhoneService","private void answer()"),"answerSent=true","removeCallbacks(unanswered);Bell.stop(this);","target.answer(");
        ordered(body("PhoneService","private void release(String"),"removeCallbacks(unanswered)","Bell.stop(this)","if(target==null)");
        assertTrue(body("PhoneService","void onCallAdded(Call call)").contains("{ringUntracked(call);return;}"));
        assertTrue(body("PhoneService","void onCallAdded(Call call)").contains("super.onCallAdded(call);HushService.arrived();"));
        ordered(body("HushService","private void decide("),"postDelayed(lost,ARRIVAL_MS)","answer(q.call,quiet)");
        assertTrue(body("PhoneService","private void rejectCurrentCall()").contains("Bell.stop(this)"));
    }
    @Test public void aNoticeMayOnlySoundInACallWhenItIsACall()throws Exception{
        assertTrue(body("PhoneService","private void showNotice(boolean error)").contains("error?Notification.CATEGORY_CALL"));
        assertTrue(body("Bell","private static Notification.Builder notice(").contains("CATEGORY_CALL"));
        assertTrue(body("Bell","private static Notification insistent(").contains("FLAG_INSISTENT"));
        // Android refuses the notice with buttons unless it may ask for the whole screen; the plain one is what is left.
        ordered(body("Bell","static void ring(Context c,String who,String why,PendingIntent answer"),"ringing=true","setFullScreenIntent","forIncomingCall","return;","catch(RuntimeException","nm.notify(NOTICE,insistent(notice(");
        assertTrue(read("src/main/AndroidManifest.xml").contains("USE_FULL_SCREEN_INTENT"));
    }
}
