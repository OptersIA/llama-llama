package local.filtro.llamadas;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

/** The door {@link Helper} uses to hand the call line to the app. It holds no data. */
public final class LinkProvider extends ContentProvider {
    /** Lives as long as this process; the helper watches it. */
    private static final Binder CLIENT=new Binder();
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(Binder.getCallingUid()!=android.os.Process.SHELL_UID)throw new SecurityException("only the shell");
        IBinder line=extras==null?null:extras.getBinder("line");
        if(!Helper.METHOD.equals(method) || line==null)return null;
        Context app=getContext();
        LineAccess.main.post(()->{LineAccess.init(app);LineAccess.attach(line);});
        Bundle reply=new Bundle();reply.putBinder("client",CLIENT);return reply;
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
    @Override public String getType(Uri u){return null;}
    @Override public Uri insert(Uri u,ContentValues v){return null;}
    @Override public int delete(Uri u,String s,String[] a){return 0;}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
}
