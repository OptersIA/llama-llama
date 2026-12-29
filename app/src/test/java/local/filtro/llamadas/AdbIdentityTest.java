package local.filtro.llamadas;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.security.cert.X509Certificate;
import org.junit.Test;

public class AdbIdentityTest {
    @Test public void theKeyIsKeptAndItsCertificateIsValid() throws Exception {
        File folder=Files.createTempDirectory("vinculo").toFile();
        AdbIdentity first=AdbIdentity.load(folder),again=AdbIdentity.load(folder);
        assertEquals(first.certificate(),again.certificate());
        assertArrayEquals(first.key().getEncoded(),again.key().getEncoded());
        X509Certificate cert=(X509Certificate)first.certificate();
        cert.checkValidity();cert.verify(cert.getPublicKey());
        assertTrue(cert.getSerialNumber().signum()>0);
        Files.write(new File(folder,"vinculo.key").toPath(),new byte[]{1,2,3});
        assertNotEquals(first.certificate(),AdbIdentity.load(folder).certificate());
    }
}
