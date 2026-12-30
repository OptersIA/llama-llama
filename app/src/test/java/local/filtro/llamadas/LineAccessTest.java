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
    private static final String WIFI="Wifi is enabled\nWifi scanning is always available\n==== Primary ClientModeManager instance ====\n"
            +"Wifi is connected to \"Casa 5G\"\nWifiInfo: SSID: \"Casa 5G\", BSSID: a4:2b:b0:11:22:33, MAC: 02:15:b2:00:00:00, IP: /192.168.1.8\n"
            +"successfulTxPackets: 10\n";
    private static String adb(String kept,String rest){
        return "ADB MANAGER STATE (dumpsys adb):\n{\n  debugging_manager={\n    connected_to_adb=true\n    user_keys=QAAAAK= casa@pc\n"
                +(kept==null?"":"    keystore="+kept+"\n")+"  }\n"+rest+"}\n";
    }
    @Test public void aWifiIsAllowedOnlyWhenAndroidKeptIt(){
        String text="<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n<keyStore version=\"1\"><adbKey key=\"QAAA\" lastConnection=\"1\" />";
        assertEquals(1,AudioUserService.allowed(adb(text+"<wifiAP bssid=\"a4:2b:b0:11:22:33\" /></keyStore>",""),WIFI));
        assertEquals(2,AudioUserService.allowed(adb(text+"<wifiAP bssid=\"a4:2b:b0:99:99:99\" /></keyStore>",""),WIFI));
        assertEquals(2,AudioUserService.allowed(adb(text+"</keyStore>",""),WIFI));
        // The binary form Android uses by default leaves the names readable.
        assertEquals(1,AudioUserService.allowed(adb("ABX\u0000\u0010\uFFFD\u0008keyStore/\u0005bssid\u0011a4:2b:b0:11:22:33\u0003",""),WIFI));
    }
    @Test public void since17TheNameOfTheWifiIsEnough(){
        String other="<keyStore version=\"1\"><wifiAP bssid=\"a4:2b:b0:99:99:99\" ssid=";
        assertEquals(1,AudioUserService.allowed(adb(other+"\"&quot;Casa 5G&quot;\" /></keyStore>",""),WIFI));
        assertEquals(1,AudioUserService.allowed(adb("ABX\u0000\u0004ssid\u0009\"Casa 5G\"\u0003",""),WIFI));
        assertEquals(2,AudioUserService.allowed(adb(other+"\"&quot;Casa&quot;\" /></keyStore>",""),WIFI));
    }
    @Test public void theWifiInUseIsNotMistakenForAKeptOne(){
        // Android 17 also prints the network of the moment, allowed or not.
        String now="  adb_wifi={\n    network_bssid=a4:2b:b0:11:22:33\n    network_ssid=\"Casa 5G\"\n    is_trusted_network=false\n  }\n";
        assertEquals(2,AudioUserService.allowed(adb("<keyStore version=\"1\"></keyStore>",now),WIFI));
    }
    @Test public void withNothingToCompareItDoesNotGuess(){
        String kept="<keyStore version=\"1\"></keyStore>";
        assertEquals(0,AudioUserService.allowed(adb(null,""),WIFI));
        assertEquals(0,AudioUserService.allowed("",WIFI));
        assertEquals(0,AudioUserService.allowed(adb(kept,""),"Wifi is enabled\nWifi is not connected\n"));
        assertEquals(0,AudioUserService.allowed(adb(kept,""),"Wifi is connected to <unknown ssid>\nWifiInfo: SSID: <unknown ssid>, BSSID: 02:00:00:00:00:00\n"));
    }
    @Test public void aWifiIsToldByItsRouter(){
        assertTrue(KnownWifi.same("192.168.1.254 fe80::1","192.168.1.254 fe80::1"));
        // The second address may still be on its way.
        assertTrue(KnownWifi.same("192.168.1.254 fe80::1","192.168.1.254 "));
        assertTrue(KnownWifi.same("192.168.1.254 ","192.168.1.254 fe80::1"));
        assertFalse(KnownWifi.same("192.168.1.254 fe80::1","192.168.1.254 fe80::a62b:b0ff:fe11:2233"));
        assertFalse(KnownWifi.same("192.168.1.254 fe80::1","192.168.0.1 fe80::1"));
        assertFalse(KnownWifi.same("192.168.1.254 "," fe80::1"));
    }
}
