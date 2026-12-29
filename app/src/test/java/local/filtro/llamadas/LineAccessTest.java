package local.filtro.llamadas;

import static org.junit.Assert.*;

import java.net.*;
import org.junit.Test;

public class LineAccessTest {
    @Test public void theCodeIsSixDigitsHoweverItWasSpaced(){
        assertEquals("123456",PairService.digits("123456"));
        assertEquals("123456",PairService.digits(" 123 456 "));
        assertEquals("123456",PairService.digits("123-456"));
        assertEquals("",PairService.digits("12345"));
        assertEquals("",PairService.digits("1234567"));
        assertEquals("",PairService.digits("12345a"));
        assertEquals("",PairService.digits(null));
    }
    @Test public void theHelperIsStartedDetachedFromThisVeryPackage(){
        String line=AdbLink.command("/data/app/~~a==/local.filtro.llamadas-b==/base.apk");
        assertTrue(line.startsWith("CLASSPATH='/data/app/~~a==/local.filtro.llamadas-b==/base.apk' setsid nohup app_process / local.filtro.llamadas.Helper </dev/null >"));
        assertTrue(line.endsWith("2>&1 &"));
        assertThrows(IllegalArgumentException.class,()->AdbLink.command("/data/a';reboot;'"));
    }
    @Test public void anOldAnnouncementWithNobodyBehindItIsIgnored() throws Exception {
        int port;
        try(ServerSocket busy=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            port=busy.getLocalPort();assertTrue(AdbLink.listening(port));
        }
        assertFalse(AdbLink.listening(port));
    }
}
