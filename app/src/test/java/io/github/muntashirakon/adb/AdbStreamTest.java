package io.github.muntashirakon.adb;

import static org.junit.Assert.*;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;

/** Against a make-believe debugging service that answers and hangs up at once, as the phone's does with a quick command. */
public class AdbStreamTest {
    private static final int CNXN=0x4e584e43,OPEN=0x4e45504f,OKAY=0x59414b4f,WRTE=0x45545257,CLSE=0x45534c43;
    private ServerSocket door;
    private static byte[] message(int command,int arg0,int arg1,String said){
        byte[] data=said.getBytes(StandardCharsets.UTF_8);
        int sum=0;for(byte b:data)sum+=b&0xff;
        return ByteBuffer.allocate(24+data.length).order(ByteOrder.LITTLE_ENDIAN).putInt(command).putInt(arg0).putInt(arg1)
                .putInt(data.length).putInt(sum).putInt(~command).put(data).array();
    }
    @Before public void open() throws IOException {
        door=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
        Thread phone=new Thread(()->{
            try(Socket app=door.accept()){
                DataInputStream in=new DataInputStream(app.getInputStream());
                while(true){
                    byte[] head=new byte[24];in.readFully(head);
                    ByteBuffer h=ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
                    int command=h.getInt(),theirs=h.getInt();h.getInt();
                    in.readFully(new byte[h.getInt()]);
                    if(command==CNXN)app.getOutputStream().write(message(CNXN,0x01000001,4096,"device::"));
                    else if(command==OPEN){
                        ByteArrayOutputStream all=new ByteArrayOutputStream();
                        all.write(message(OKAY,9,theirs,""));all.write(message(WRTE,9,theirs,"ok\n"));all.write(message(CLSE,9,theirs,""));
                        app.getOutputStream().write(all.toByteArray());
                    }
                }
            }catch(IOException gone){}
        });
        phone.setDaemon(true);phone.start();
    }
    @After public void close() throws IOException {door.close();}

    @Test(timeout=10_000) public void anAnswerThatHangsUpAtOnceIsReadToItsEnd() throws Exception {
        KeyPairGenerator keys=KeyPairGenerator.getInstance("RSA");keys.initialize(2048);
        java.security.KeyPair key=keys.generateKeyPair();
        AdbConnection adb=new AdbConnection.Builder("127.0.0.1",door.getLocalPort()).setApi(34)
                .setPrivateKey(key.getPrivate()).setCertificate(new Paper(key.getPublic())).setDeviceName("prueba").build();
        try{
            assertTrue(adb.connect(5,TimeUnit.SECONDS,false));
            AdbStream stream=adb.open("exec:echo ok");
            Thread.sleep(300); // A busy phone: by the time this reads, the other side has said everything and gone.
            byte[] buffer=new byte[64];
            assertEquals(3,stream.read(buffer,0,64));
            assertEquals(-1,stream.read(buffer,0,64));
        }finally{adb.close();}
    }
    private static final class Paper extends java.security.cert.Certificate {
        private final PublicKey key;
        Paper(PublicKey key){super("X.509");this.key=key;}
        @Override public byte[] getEncoded(){return new byte[0];}
        @Override public void verify(PublicKey k){}
        @Override public void verify(PublicKey k,String provider){}
        @Override public String toString(){return "prueba";}
        @Override public PublicKey getPublicKey(){return key;}
    }
}
