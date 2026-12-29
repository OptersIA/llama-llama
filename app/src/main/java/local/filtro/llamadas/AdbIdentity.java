package local.filtro.llamadas;

import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;

/** The key this app shows the phone's own debugging service. Made once; pairing teaches the phone to accept it. */
record AdbIdentity(PrivateKey key,Certificate certificate) {
    static synchronized AdbIdentity load(File folder) throws GeneralSecurityException,IOException {
        File keyFile=new File(folder,"vinculo.key"),certFile=new File(folder,"vinculo.crt");
        if(keyFile.exists() && certFile.exists()){
            try{
                return new AdbIdentity(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(keyFile.toPath()))),
                        certificate(Files.readAllBytes(certFile.toPath())));
            }catch(GeneralSecurityException | IOException broken){android.util.Log.w("Filtro","stored key unreadable, making another",broken);}
        }
        AdbIdentity made=create();
        // The key first: a key without its certificate is thrown away on the next start.
        Files.deleteIfExists(certFile.toPath());
        Files.write(keyFile.toPath(),made.key.getEncoded());
        Files.write(certFile.toPath(),made.certificate.getEncoded());
        return made;
    }
    static AdbIdentity create() throws GeneralSecurityException {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
        KeyPair pair=generator.generateKeyPair();
        byte[] sha256Rsa=der(0x30,der(0x06,new byte[]{0x2a,(byte)0x86,0x48,(byte)0x86,(byte)0xf7,0x0d,1,1,11}),der(0x05));
        byte[] name=der(0x30,der(0x31,der(0x30,der(0x06,new byte[]{0x55,4,3}),der(0x0c,"Llama llama".getBytes(StandardCharsets.UTF_8)))));
        byte[] validity=der(0x30,der(0x17,"200101000000Z".getBytes(StandardCharsets.US_ASCII)),der(0x17,"491231235959Z".getBytes(StandardCharsets.US_ASCII)));
        byte[] body=der(0x30,der(0xa0,der(0x02,new byte[]{2})),der(0x02,new BigInteger(63,new SecureRandom()).add(BigInteger.ONE).toByteArray()),
                sha256Rsa,name,validity,name,pair.getPublic().getEncoded());
        Signature signer=Signature.getInstance("SHA256withRSA");signer.initSign(pair.getPrivate());signer.update(body);
        return new AdbIdentity(pair.getPrivate(),certificate(der(0x30,body,sha256Rsa,der(0x03,new byte[]{0},signer.sign()))));
    }
    private static Certificate certificate(byte[] encoded) throws GeneralSecurityException {
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
    }
    /** One DER element: tag, length and the parts one after another. */
    static byte[] der(int tag,byte[]... parts){
        int length=0;for(byte[] part:parts)length+=part.length;
        ByteArrayOutputStream out=new ByteArrayOutputStream(length+6);out.write(tag);
        if(length<128)out.write(length);
        else if(length<256){out.write(0x81);out.write(length);}
        else{out.write(0x82);out.write(length>>8);out.write(length);}
        for(byte[] part:parts)out.write(part,0,part.length);
        return out.toByteArray();
    }
}
