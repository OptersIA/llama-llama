package local.filtro.llamadas;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telephony.TelephonyManager;

/**
 * With "Nada" in settings, Android asks here before the phone rings. A stranger's call is kept quiet because
 * {@link PhoneService} picks it up at once; whatever is not certain rings as always. Android asks only the app the
 * owner chose for this, and waits five seconds at most.
 */
public final class HushService extends CallScreeningService {
    private static final long LINE_MS=2000,CHECK_MS=40,REMEMBER_MS=15_000,ARRIVAL_MS=4000;
    private static String askedNumber;
    private static long askedAt;
    private static Runnable lost;

    /** What is needed to pick up at once. Empty when the call can be kept quiet, otherwise why it has to ring. */
    static String mustRing(ContactsHelper.Match match,boolean otherCall,boolean voice,boolean bell,boolean calls){
        return match==ContactsHelper.Match.CONTACT?"es un contacto"
                :match!=ContactsHelper.Match.STRANGER?"no se sabe si es un contacto"
                :otherCall?"hay otra llamada"
                :!voice?"falta preparar la voz"
                :!bell?"los avisos de la app están apagados"
                :!calls?"falta vincular la app":"";
    }
    private static final class Question {
        final Call.Details call;
        final ContactsHelper.Identity caller;
        final long began=SystemClock.elapsedRealtime();
        String why;
        boolean nobody;
        Question(Call.Details call){this.call=call;caller=PhoneService.identity(call);}
    }
    @Override public void onScreenCall(Call.Details call){
        if(call.getCallDirection()!=Call.Details.DIRECTION_INCOMING)return;
        askedNumber=null;
        Config config=new Config(this);
        if(!config.quiet() || !config.auto()){answer(call,false);return;}
        Question q=new Question(call);
        LineAccess.init(this);LineAccess.connect(()->q.nobody=true);
        new Thread(()->{
            ContactsHelper.Match match=ContactsHelper.lookup(this,q.caller).match();
            boolean voice=config.hasCredentials(config.engine())
                    && (Config.GEMINI.equals(config.engine()) || Phrases.cached(this,config.greeting())!=null);
            LineAccess.main.post(()->{
                q.why=mustRing(match,PhoneService.hasActiveCall(),voice,Bell.works(this),LineAccess.telecomAllowed());
                decide(q);
            });
        },"hush-lookup").start();
    }
    private void decide(Question q){
        long waited=SystemClock.elapsedRealtime()-q.began;
        if(q.why.isEmpty() && !LineAccess.alive()){
            if(!q.nobody && waited<LINE_MS){LineAccess.main.postDelayed(()->decide(q),CHECK_MS);return;}
            q.why="falta reconectar con el teléfono";
        }
        boolean quiet=q.why.isEmpty();
        CallTrail.add(this,"— Antes de sonar: "+(quiet?"la callo":"que suene, "+q.why)+" ("+waited+" ms)");
        if(quiet){
            askedNumber=number(q.caller);askedAt=SystemClock.elapsedRealtime();
            Context app=getApplicationContext();
            arrived();lost=()->notArrived(app,PhoneService.callerNumber(q.caller));
            LineAccess.main.postDelayed(lost,ARRIVAL_MS);
        }
        answer(q.call,quiet);
    }
    /** {@link PhoneService} got the call; from here on it sees to it that the phone rings if need be. */
    static void arrived(){if(lost!=null)LineAccess.main.removeCallbacks(lost);lost=null;}
    /** Kept quiet, and then Android did not hand the call over: nobody else would make the phone ring. */
    @SuppressWarnings("deprecation") // Its replacement asks about one SIM card; the call may be on either.
    private static void notArrived(Context app,String who){
        boolean still=app.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED
                && app.getSystemService(TelephonyManager.class).getCallState()==TelephonyManager.CALL_STATE_RINGING;
        if(!still){Bell.stop(app);lost=null;return;}
        if(!Bell.ringing()){
            CallTrail.add(app,"Hago sonar el teléfono: Android no me pasó la llamada");
            Bell.ring(app,who,"Android no me la pasó");
        }
        LineAccess.main.postDelayed(lost,500);
    }
    private void answer(Call.Details call,boolean quiet){
        try{respondToCall(call,new CallResponse.Builder().setSilenceCall(quiet).build());}
        catch(RuntimeException late){android.util.Log.w("Filtro","screening answer",late);}
    }
    private static String number(ContactsHelper.Identity caller){return caller.hidden()?"":caller.number();}
    /** A phone may not pass on that a call was kept quiet; this remembers what was asked for. */
    static boolean asked(ContactsHelper.Identity caller){
        return askedNumber!=null && SystemClock.elapsedRealtime()-askedAt<REMEMBER_MS && askedNumber.equals(number(caller));
    }

    // ---- the owner's choice --------------------------------------------------------------------
    /** Whether Android asks this app, and not another one, before a call rings. */
    static boolean chosen(Context c){
        RoleManager roles=c.getSystemService(RoleManager.class);
        return roles!=null && roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
    }
    /** Android's own question, or null when this phone does not have it. */
    static Intent request(Context c){
        RoleManager roles=c.getSystemService(RoleManager.class);
        return roles!=null && roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)?roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING):null;
    }
    /** While it is not in use Android does not see it, and gives the place back to the phone app. */
    static void offer(Context c,boolean yes){
        c.getPackageManager().setComponentEnabledSetting(new ComponentName(c,HushService.class),
                yes?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP);
    }
}
