package local.filtro.llamadas;

import org.junit.Test;
import static org.junit.Assert.*;

public class PairActivityTest {
    @Test public void makersThatHideTheNumberSayWhereItIs(){
        assertEquals("Identificadores del dispositivo",PairActivity.numberInside("motorola"));
        assertEquals("Identificadores del dispositivo",PairActivity.numberInside("Motorola"));
        assertEquals("Información de software",PairActivity.numberInside("samsung"));
        for(String maker:new String[]{"OnePlus","OPPO","realme"})assertEquals("Versión",PairActivity.numberInside(maker));
    }
    @Test public void theOthersKeepTheShortGuide(){
        for(String maker:new String[]{"Xiaomi","Google","",null})assertEquals("",PairActivity.numberInside(maker));
    }
}
