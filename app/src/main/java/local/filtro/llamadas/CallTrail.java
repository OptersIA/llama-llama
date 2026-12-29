package local.filtro.llamadas;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** What the filter did in the latest calls and why, for "Ver diagnóstico". Never holds numbers, names or words said. */
final class CallTrail {
    static final int MAX_LINES=40;
    private static final String KEY="lines";
    private CallTrail(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("trail",Context.MODE_PRIVATE);}
    static synchronized void add(Context c,String what){
        if(what==null || what.isBlank())return;
        String line=new SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())+" "+what.strip().replace('\n',' ');
        prefs(c).edit().putString(KEY,append(prefs(c).getString(KEY,""),line)).apply();
    }
    static String append(String before,String line){
        var lines=new ArrayDeque<String>();
        for(String old:before.split("\n"))if(!old.isBlank())lines.add(old);
        lines.add(line);
        while(lines.size()>MAX_LINES)lines.removeFirst();
        return String.join("\n",lines);
    }
    static String read(Context c){
        String lines=prefs(c).getString(KEY,"");
        return lines.isEmpty()?"Todavía no hay llamadas":lines;
    }
}
