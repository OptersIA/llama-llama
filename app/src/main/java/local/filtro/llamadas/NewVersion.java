package local.filtro.llamadas;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Whether there is a newer version to download. GitHub is asked once a day, by {@link NewVersionJob} or when the owner opens
 * the app; nothing about the phone or its calls goes with the question.
 */
final class NewVersion {
    /** A published version, "1.7.0", and the file that installs it. */
    record Release(String name,String file){}
    private static final String LATEST="https://api.github.com/repos/OptersIA/llama-llama/releases/latest";
    private static final String NAME="latestName",FILE="latestFile",ASKED="latestAsked";
    private static final String VERSION="[0-9]{1,6}(\\.[0-9]{1,6}){0,3}";
    /** Who hears about the question on its way; empty when there is none. */
    private static final List<Consumer<Boolean>> waiting=new ArrayList<>();
    private static String mine;
    private NewVersion(){}

    static String installed(Context c){
        if(mine==null)try{mine=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException impossible){return "";}
        return mine;
    }
    /** What to offer; null while nothing newer is known. */
    static Release offered(Context c){
        SharedPreferences prefs=new Config(c).prefs;
        String name=prefs.getString(NAME,"");
        return newer(name,installed(c))?new Release(name,prefs.getString(FILE,"")):null;
    }
    /** From the main thread, where {@code done} hears whether there was an answer. False, and nothing runs, if the last one is not that old. */
    static boolean look(Context c,int hours,Consumer<Boolean> done){
        SharedPreferences prefs=new Config(c).prefs;
        long since=System.currentTimeMillis()-prefs.getLong(ASKED,0);
        if(since>=0 && since<hours*60*60_000L)return false;
        waiting.add(done);
        if(waiting.size()==1)new Thread(()->{
            Release found=null;
            try{found=read(ask());}
            catch(IOException | JSONException | RuntimeException e){Log.i("Filtro","new version: "+e);} // It asks again the next time.
            Release latest=found;
            LineAccess.main.post(()->{
                if(latest!=null)prefs.edit().putString(NAME,latest.name()).putString(FILE,latest.file()).putLong(ASKED,System.currentTimeMillis()).apply();
                List<Consumer<Boolean>> all=new ArrayList<>(waiting);waiting.clear();
                for(Consumer<Boolean> each:all)each.accept(latest!=null);
            });
        },"new-version").start();
        return true;
    }
    /** HyperOS can hold the network of an app off the screen for 25 of every 30 seconds (its MiuiNetworkPolicyManagerService): five in a row outlast it. */
    private static String ask() throws IOException {
        for(int tries=1;;tries++)
            try{return answer();}
            catch(SocketTimeoutException cut){if(tries==5)throw cut;}
    }
    private static String answer() throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(LATEST).openConnection();
        try{
            c.setConnectTimeout(10_000);c.setReadTimeout(10_000);
            c.setRequestProperty("User-Agent","Llama-llama"); // Android would send the phone's model here.
            c.setRequestProperty("Accept","application/vnd.github+json");
            c.setRequestProperty("Connection","close"); // Kept for the next question, it dies in silence while the phone has the app asleep.
            int code=c.getResponseCode();
            if(code!=200)throw new IOException("GitHub said "+code);
            try(InputStream in=c.getInputStream()){return new String(in.readNBytes(500_000),StandardCharsets.UTF_8);}
        }finally{c.disconnect();}
    }
    /** Null while the release has nothing to install. */
    static Release read(String json) throws JSONException {
        JSONObject release=new JSONObject(json);
        JSONArray files=release.getJSONArray("assets");
        for(int i=0;i<files.length();i++){
            JSONObject file=files.getJSONObject(i);
            String link=file.getString("browser_download_url");
            if(link.startsWith("https://github.com/") && link.endsWith(".apk") && "uploaded".equals(file.getString("state")))
                return new Release(release.getString("tag_name").replaceFirst("^[vV]",""),link);
        }
        return null;
    }
    /** By number, so that 1.10.0 comes after 1.9.2. What does not read as a version is never newer. */
    static boolean newer(String found,String mine){
        if(!found.matches(VERSION) || !mine.matches(VERSION))return false;
        String[] a=found.split("\\."),b=mine.split("\\.");
        for(int i=0;i<Math.max(a.length,b.length);i++){
            int x=i<a.length?Integer.parseInt(a[i]):0,y=i<b.length?Integer.parseInt(b[i]):0;
            if(x!=y)return x>y;
        }
        return false;
    }
}
