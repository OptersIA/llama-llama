package local.filtro.llamadas;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Config {
    /** LOCAL: fixed greeting plus speech to text, no AI. GEMINI: optional AI conversation. */
    static final String LOCAL="local", GEMINI="gemini";
    static final String GEMINI_MODEL="gemini-4-live";
    static final String[] GEMINI_VOICES={"Fola","Puck","Charon","Kore","Fenrir","Aoede"};
    static final String DEFAULT_GREETING="Hola, gracias por intentar comunicarte conmigo. Por favor, dime cuál es tu nombre "
            +"y el motivo de tu llamada, y veré si es posible atenderte ahora mismo.";
    static final int MAX_GREETING=300;
    final SharedPreferences prefs;
    final Context app;
    Config(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
    String defaultRules() {
        try (InputStream in = app.getAssets().open("rules.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException e) { throw new IllegalStateException("No se pudieron leer las instrucciones", e); }
    }
    String rules() {
        String saved=prefs.getString("rules",null);
        return saved==null || saved.isBlank()?defaultRules():saved;
    }
    String engine(){return GEMINI.equals(prefs.getString("engine",LOCAL))?GEMINI:LOCAL;}
    static boolean validGreeting(String message){
        return message!=null && message.length()<=MAX_GREETING && message.codePoints().anyMatch(Character::isLetter);
    }
    String greeting(){
        String saved=prefs.getString("greeting",DEFAULT_GREETING);
        return validGreeting(saved)?saved.trim():DEFAULT_GREETING;
    }
    int ringDelaySec(){return ringDelay(prefs.getInt("ringDelay",5));}
    static int ringDelay(int chosen){return chosen==0?0:Math.max(2,Math.min(15,chosen));}
    /** The phone does not ring for strangers: {@link HushService} keeps the call quiet and the filter picks it up at once. */
    boolean quiet(){return ringDelaySec()==0;}
    /** One short vibration once whoever calls has said who they are. */
    boolean tap(){return prefs.getBoolean("tap",true);}
    static String field(String provider,String name){return provider+"."+name;}
    /** For LOCAL this is the speech recognizer that passed the check on this phone; empty until then. */
    String model(String provider){
        if(!GEMINI.equals(provider))return prefs.getString("speechMode","");
        String saved=prefs.getString(field(provider,"model"),"").trim();
        return saved.isEmpty()?GEMINI_MODEL:saved;
    }
    String voice(String provider){
        if(!GEMINI.equals(provider))return prefs.getString("speechLanguage","es-MX");
        String saved=prefs.getString(field(provider,"voice"),"");
        return saved.isBlank()?GEMINI_VOICES[0]:saved;
    }
    void saveSpeech(String mode,String language){
        prefs.edit().putString("speechMode",mode).putString("speechLanguage",language).apply();
    }
    boolean speechReady(){return !model(LOCAL).isEmpty() && microphoneAllowed(app);}
    static boolean microphoneAllowed(Context c){
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    boolean hasKey(String provider){return prefs.contains(field(provider,"key"));}
    boolean hasCredentials(String provider){return GEMINI.equals(provider)?hasKey(provider):speechReady();}
    String missing(){
        return GEMINI.equals(engine())?"Falta guardar la clave de Gemini en Ajustes"
                :!model(LOCAL).isEmpty()?"Falta el permiso de micrófono":"Primero haz la prueba de voz a texto";
    }
    /** True once the phone accepted this app's key, so its helper can be started again without a code. */
    boolean linked(){return prefs.getBoolean("linked",false);}
    void linked(boolean yes){prefs.edit().putBoolean("linked",yes).apply();}
    /** Linked, but still without the rest of what the helper gives: the phone refused it, or the first try did not get through. */
    boolean unfinished(){return prefs.getBoolean("unfinished",false);}
    void unfinished(boolean yes){prefs.edit().putBoolean("unfinished",yes).apply();}
    /** Wireless debugging, if it is on, is on for this app. Versions up to 1.6.2 left it that way without a trace. */
    boolean borrowed(){return prefs.getBoolean("wirelessBorrowed",true);}
    void borrowed(boolean yes){prefs.edit().putBoolean("wirelessBorrowed",yes).apply();}
    /** Times in a row that the helper went down along with wireless debugging. */
    int wirelessDeaths(){return prefs.getInt("wirelessDeaths",0);}
    void wirelessDeaths(int n){prefs.edit().putInt("wirelessDeaths",n).apply();}
    boolean auto() { return prefs.getBoolean("auto", false); }
    boolean recording() { return prefs.getBoolean("recording", false); }
    void auto(boolean value) { prefs.edit().putBoolean("auto", value).apply(); }
    /** Remembered vertical offset (px) of the in-call overlay, shared by the card and the side capsule. */
    int overlayY(int fallback){return prefs.getInt("overlayYMid",fallback);}
    void saveOverlayY(int y){prefs.edit().putInt("overlayYMid",y).apply();}
    void markMicMutedByApp(boolean originalMuted,String callKey,long timestampMs){
        if(callKey==null || callKey.isEmpty())return;
        prefs.edit().putBoolean("micMutedByApp",true).putBoolean("micOriginalMuted",originalMuted)
                .putString("micCallKey",callKey).putLong("micMutedAtMs",timestampMs).apply();
    }
    void clearMicMutedByApp(){
        if(prefs.getBoolean("micMutedByApp",false)){
            prefs.edit().remove("micMutedByApp").remove("micOriginalMuted")
                    .remove("micCallKey").remove("micMutedAtMs").apply();
        }
    }
    boolean micMutedByApp(){return prefs.getBoolean("micMutedByApp",false);}
    boolean micOriginalMuted(){return prefs.getBoolean("micOriginalMuted",false);}
    String micCallKey(){return prefs.getString("micCallKey","");}
    long micMutedAtMs(){return prefs.getLong("micMutedAtMs",0L);}

    private SecretKey secret(String provider, boolean create) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        SecretKey k = (SecretKey) ks.getKey("filtro-"+provider, null);
        if (k != null) return k;
        if (!create) throw new GeneralSecurityException("Vuelve a escribir la clave");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder("filtro-"+provider, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    void stageKey(SharedPreferences.Editor edit,String provider,String key) throws GeneralSecurityException, IOException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, secret(provider,true));
        byte[] encrypted = c.doFinal(key.getBytes(StandardCharsets.UTF_8));
        edit.putString(field(provider,"iv"), Base64.encodeToString(c.getIV(), Base64.NO_WRAP))
                .putString(field(provider,"key"), Base64.encodeToString(encrypted, Base64.NO_WRAP));
    }
    String key(String provider) throws GeneralSecurityException, IOException {
        var stored=prefs.getAll();
        String ciphertext=(String)stored.get(field(provider,"key"));
        if(ciphertext==null)return "";
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, secret(provider,false), new GCMParameterSpec(128,
                Base64.decode((String)stored.get(field(provider,"iv")), Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    /** Without its key the AI option cannot work, so the app goes back to the simple mode. */
    void forgetKey(String provider){
        prefs.edit().remove(field(provider,"key")).remove(field(provider,"iv")).putString("engine",LOCAL).apply();
    }
}
