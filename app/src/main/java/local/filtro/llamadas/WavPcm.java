package local.filtro.llamadas;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Turns the WAV file written by the phone's text-to-speech engine into PCM16 mono at 24 kHz. */
final class WavPcm {
    static final int RATE=24000;
    /** Loud enough to understand; a full-scale voice distorts once the phone network compresses it. */
    static final int PEAK=9000;

    static byte[] read(byte[] wav){
        ByteBuffer in=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if(wav.length<44 || in.getInt(0)!=0x46464952 || in.getInt(8)!=0x45564157)throw new IllegalArgumentException("No es WAV");
        int rate=0,channels=0,at=12;
        while(at+8<=wav.length){
            int id=in.getInt(at),size=in.getInt(at+4),start=at+8;
            // Some engines leave the data size unset until the file is closed.
            int length=size<0 || size>wav.length-start?wav.length-start:size;
            if(id==0x20746d66 && length>=16){
                if(in.getShort(start+14)!=16)throw new IllegalArgumentException("WAV sin PCM16");
                channels=in.getShort(start+2);rate=in.getInt(start+4);
            }else if(id==0x61746164){
                if(rate<8000 || rate>192000 || channels<1 || channels>2)throw new IllegalArgumentException("Formato WAV desconocido");
                return convert(in,start,length,rate,channels);
            }
            at=start+length+(length&1);
        }
        throw new IllegalArgumentException("WAV sin audio");
    }
    private static byte[] convert(ByteBuffer in,int start,int length,int rate,int channels){
        int frames=length/(2*channels),peak=1;
        int[] mono=new int[frames];
        for(int i=0;i<frames;i++){
            int sum=0;
            for(int c=0;c<channels;c++)sum+=in.getShort(start+2*(i*channels+c));
            mono[i]=sum/channels;peak=Math.max(peak,Math.abs(mono[i]));
        }
        ByteBuffer out=ByteBuffer.allocate(frames*2).order(ByteOrder.LITTLE_ENDIAN);
        // Quiet voices are raised at most four times, so near silence does not become noise.
        double gain=Math.min(4.0,PEAK/(double)peak);
        for(int sample:mono)out.putShort((short)Math.round(sample*gain));
        byte[] pcm=out.array();
        return rate==RATE?pcm:new PcmResampler(rate,RATE).convert(pcm,pcm.length);
    }
    private WavPcm(){}
}
