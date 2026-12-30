package local.filtro.llamadas;

import org.json.JSONException;
import org.junit.Test;
import static org.junit.Assert.*;

public class NewVersionTest {
    private static String file(String name,String state){
        return "{\"name\":\""+name+"\",\"state\":\""+state+"\",\"browser_download_url\":\"https://github.com/OptersIA/llama-llama/releases/download/v1.10.0/"+name+"\"}";
    }
    private static String release(String... files){return "{\"tag_name\":\"v1.10.0\",\"draft\":false,\"assets\":["+String.join(",",files)+"]}";}

    @Test public void versionsAreComparedByNumber(){
        assertTrue(NewVersion.newer("1.7.0","1.6.3"));
        assertTrue(NewVersion.newer("1.10.0","1.9.2"));
        assertTrue(NewVersion.newer("2.0","1.9.9"));
        assertTrue(NewVersion.newer("1.7.0.1","1.7.0"));
        assertFalse(NewVersion.newer("1.6.3","1.6.3"));
        assertFalse(NewVersion.newer("1.6.3","1.7.0"));
        assertFalse(NewVersion.newer("1.7","1.7.0"));
    }
    @Test public void whatIsNotAVersionIsNeverOffered(){
        for(String odd:new String[]{"","beta","1.8.0-beta","1.8.","-2.0","99999999999.0"}){
            assertFalse(odd,NewVersion.newer(odd,"1.7.0"));
            assertFalse(odd,NewVersion.newer("1.8.0",odd));
        }
    }
    @Test public void theFileToInstallIsFoundAmongTheOthers() throws JSONException {
        NewVersion.Release latest=NewVersion.read(release(file("LEEME.txt","uploaded"),file("Llama-llama-1.10.0.1.apk","uploaded")));
        assertEquals("1.10.0",latest.name());
        assertEquals("https://github.com/OptersIA/llama-llama/releases/download/v1.10.0/Llama-llama-1.10.0.1.apk",latest.file());
    }
    @Test public void aReleaseWithNothingToInstallIsNotOfferedYet() throws JSONException {
        assertNull(NewVersion.read(release()));
        assertNull(NewVersion.read(release(file("LEEME.txt","uploaded"))));
        assertNull(NewVersion.read(release(file("Llama-llama-1.10.0.apk","starter"))));
        assertNull(NewVersion.read(release(file("a.apk","uploaded").replace("https://github.com/","https://otro.sitio/"))));
    }
    @Test(expected=JSONException.class) public void anAnswerThatIsNotAReleaseIsAnError() throws JSONException {
        NewVersion.read("{\"message\":\"API rate limit exceeded\"}");
    }
}
