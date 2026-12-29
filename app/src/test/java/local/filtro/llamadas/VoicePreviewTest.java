package local.filtro.llamadas;

import org.junit.Test;
import static org.junit.Assert.*;
import static local.filtro.llamadas.SocketVoiceEngine.obj;

public class VoicePreviewTest {
    @Test public void previewEndsWithTheTurnAndCannotUseCallTools()throws Exception{
        int[] ends={0};
        var gemini=new GeminiLiveEngine(null,new VoiceEngine.Events(){
            public boolean preview(){return true;}
            public void ready(){}
            public void failed(String message){fail(message);}
            public void audioDone(){ends[0]++;}
            public boolean tool(String id,String group,String note,boolean finish,Boolean callback){throw new AssertionError("preview tool");}
        },"",new VoiceEngine.Selection(Config.GEMINI,"temporary","Kore"));
        gemini.handle(obj("serverContent",obj("turnComplete",true)));
        assertEquals(1,ends[0]);
        assertFalse(gemini.dispatch("x","finish_call",obj("category","Otro","note","prueba")));
    }
    @Test public void onlyAnExplicitGeminiSelectionUsesAi(){
        for(String provider:new String[]{Config.LOCAL,"","openai"})
            assertTrue(VoiceEngine.create(null,null,settings(provider)) instanceof LocalScreeningEngine);
        var ai=VoiceEngine.create(null,null,settings(Config.GEMINI));
        assertTrue(ai instanceof GeminiLiveEngine);assertFalse(ai.ownerDecides());
    }
    private static VoiceEngine.CallSettings settings(String provider){
        return new VoiceEngine.CallSettings(new VoiceEngine.Selection(provider,"m","v"),"","","Hola","");
    }
    @Test public void bufferIncludesSubmittedButUnplayedPcm(){
        assertTrue(VoicePreview.fits(1918080,1920));
        assertFalse(VoicePreview.fits(1918082,1920));
        assertFalse(VoicePreview.fits(0,1920002));
    }
}
