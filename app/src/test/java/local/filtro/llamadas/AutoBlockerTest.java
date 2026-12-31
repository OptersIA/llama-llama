package local.filtro.llamadas;

import org.junit.Test;
import static local.filtro.llamadas.AutoBlocker.State.*;
import static org.junit.Assert.*;

public class AutoBlockerTest {
    @Test public void onWhateverElseIsSet(){
        for(String returns:new String[]{"1","0",null})assertEquals(ON,AutoBlocker.read("1",returns));
    }
    @Test public void offButOnAgainInHalfAnHourIsNotOff(){
        assertEquals(BACK_SOON,AutoBlocker.read("0","1"));
        assertEquals(OFF,AutoBlocker.read("0","0"));
    }
    @Test public void beforeOneUi85ThereIsNoReturning(){assertEquals(OFF,AutoBlocker.read("0",null));}
    @Test public void aPhoneThatDoesNotSayIsNotGuessed(){
        for(String blocker:new String[]{null,"","otra cosa"})for(String returns:new String[]{"1","0",null})
            assertEquals(NO_TELLING,AutoBlocker.read(blocker,returns));
    }
}
