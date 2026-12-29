package io.github.muntashirakon.adb;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class PairingAuthTest {
    private static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
    @Test public void bothEndsAgreeOnlyWithTheSameCode() throws Exception {
        PairingAuthCtx a=PairingAuthCtx.createAlice(b("123456")),c=PairingAuthCtx.createBob(b("123456"));
        assertTrue(a.initCipher(c.getMsg()));assertTrue(c.initCipher(a.getMsg()));
        assertEquals("hola",new String(c.decrypt(a.encrypt(b("hola"))),StandardCharsets.UTF_8));
        assertEquals("adios",new String(c.decrypt(a.encrypt(b("adios"))),StandardCharsets.UTF_8));
        PairingAuthCtx d=PairingAuthCtx.createAlice(b("123457")),e=PairingAuthCtx.createBob(b("123456"));
        d.initCipher(e.getMsg());e.initCipher(d.getMsg());
        assertNull(e.decrypt(d.encrypt(b("hola"))));
    }
}
