package local.filtro.llamadas;

import java.util.List;
import org.junit.Test;
import static local.filtro.llamadas.ContactsHelper.Match.*;
import static org.junit.Assert.*;

public class ContactsHelperTest {
    private static final List<String> SAME=List.of("5512345678","55 1234 5678","(55) 1234-5678","+52 55 1234 5678","+5215512345678",
            "525512345678","5215512345678","00525512345678","015512345678","0445512345678","0455512345678");
    @Test public void everyMexicanWayOfWritingANumberIsTheSameContact(){
        for(String caller:SAME)for(String saved:SAME){
            assertEquals("+525512345678",ContactsHelper.full(caller));
            assertEquals(caller+" / "+saved,CONTACT,ContactsHelper.row(caller,saved,null));
            assertTrue(ContactsHelper.candidates(caller).containsAll(List.of("5512345678","+525512345678","+5215512345678","0445512345678")));
        }
    }
    @Test public void anotherCompleteNumberIsAStranger(){
        assertEquals(STRANGER,ContactsHelper.row("+525512345678","5587654321","+525587654321"));
        assertEquals(STRANGER,ContactsHelper.row("5512345678","+14155550123",null));
    }
    @Test public void whenOnlyTheEndingMatchesTheOwnerDecides(){
        for(String partial:List.of("12345678","2345678","1234-5678"))
            assertEquals(partial,UNAVAILABLE,ContactsHelper.row("+525512345678",partial,null));
        // Same ten digits, saved as a number of another country.
        assertEquals(UNAVAILABLE,ContactsHelper.row("5512345678","+15512345678",null));
    }
    @Test public void foreignCallersNeedTheSameCountry(){
        assertEquals("+14155550123",ContactsHelper.full("0014155550123"));
        assertEquals(CONTACT,ContactsHelper.row("+14155550123","001 415 555 0123",null));
        assertEquals(CONTACT,ContactsHelper.row("+14155550123","4155550123","+14155550123"));
        assertEquals(UNAVAILABLE,ContactsHelper.row("+14155550123","4155550123",null));
    }
    @Test public void shortCodesMatchOnlyExactly(){
        assertEquals(CONTACT,ContactsHelper.row("30303","30303",null));
        assertEquals(UNAVAILABLE,ContactsHelper.row("30303","55130303",null));
        assertEquals(List.of("30303"),ContactsHelper.candidates("30303"));
        assertEquals(List.of(),ContactsHelper.candidates(" "));assertEquals(List.of(),ContactsHelper.candidates(null));
    }
    @Test public void hiddenNumbersAreExplained(){
        for(int hidden:List.of(2,3,4)){
            var id=new ContactsHelper.Identity("123",hidden);
            assertTrue(id.hidden());assertEquals("número oculto",id.callerContext(STRANGER));
        }
        assertEquals("número no guardado",new ContactsHelper.Identity("5512345678",1).callerContext(STRANGER));
    }
    @Test public void greetingNeedsWordsAndALimit(){
        assertTrue(Config.validGreeting(Config.DEFAULT_GREETING));
        for(String bad:new String[]{null,""," ","...","a".repeat(301)})assertFalse(Config.validGreeting(bad));
    }
    @Test public void toolCategoriesAreTheOnesTheRestOfTheAppKnows(){
        assertEquals(List.of("Entrega","Spam","Cobranza","Conocido","Otro"),SocketVoiceEngine.CATEGORIES);
    }
    @Test public void sameCallerOnDifferentPhoneAccountsRequiresNewLookup(){
        var first=new android.telecom.PhoneAccountHandle(null,"mainland");
        var second=new android.telecom.PhoneAccountHandle(null,"hongkong");
        var lookup=new ContactsHelper.Lookup(new ContactsHelper.Identity("23456789",1,"tel",first));
        lookup.result=ContactsHelper.Match.STRANGER;
        assertTrue(lookup.permits(lookup.identity,true,true));
        var other=new ContactsHelper.Identity("23456789",1,"tel",second);
        assertFalse(lookup.current(lookup,other));assertFalse(lookup.permits(other,true,true));
    }
    @Test public void sipIdentityCannotEnterPhoneLookupOrAutomaticPickup(){
        var sip=new ContactsHelper.Identity("23456789",1,"sip");
        assertEquals(ContactsHelper.Match.UNAVAILABLE,ContactsHelper.lookup(null,sip).match());
        var lookup=new ContactsHelper.Lookup(new ContactsHelper.Identity("23456789",1,"tel"));
        lookup.result=ContactsHelper.Match.STRANGER;
        assertFalse(lookup.permits(sip,true,true));
    }
    @Test public void onlyStrangerWithPermissionCanBeAutoAnswered(){
        for(var result:ContactsHelper.Match.values()){
            assertFalse(ContactsHelper.automatic(result,false));
            assertEquals(result==ContactsHelper.Match.STRANGER,ContactsHelper.automatic(result,true));
        }
    }

    @Test public void theCardSaysWhyACallIsNotFiltered(){
        org.junit.Assert.assertEquals("Está en tus contactos como Oficina; no la filtro",ContactsHelper.explain(ContactsHelper.Match.CONTACT,"Oficina",false,true));
        org.junit.Assert.assertEquals("Se parece al número de Oficina; tú decides",ContactsHelper.explain(ContactsHelper.Match.UNAVAILABLE,"Oficina",false,true));
        org.junit.Assert.assertEquals("Falta el permiso de contactos; tú decides",ContactsHelper.explain(ContactsHelper.Match.UNAVAILABLE,"",false,false));
        org.junit.Assert.assertEquals("Número oculto; tú decides",ContactsHelper.explain(ContactsHelper.Match.UNAVAILABLE,"",true,true));
    }
    @Test public void theTrailKeepsOnlyTheLatestLines(){
        String all="";
        for(int i=0;i<CallTrail.MAX_LINES+5;i++)all=CallTrail.append(all,"l"+i);
        String[] lines=all.split("\n");
        org.junit.Assert.assertEquals(CallTrail.MAX_LINES,lines.length);org.junit.Assert.assertEquals("l5",lines[0]);
    }
}
