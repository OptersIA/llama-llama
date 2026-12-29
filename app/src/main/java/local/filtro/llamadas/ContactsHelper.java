package local.filtro.llamadas;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract.PhoneLookup;
import android.telecom.PhoneAccountHandle;
import java.util.List;

final class ContactsHelper {
    static final String UNCONFIRMED="todavía no se sabe si es un contacto";
    record Identity(String number,int presentation,String scheme,PhoneAccountHandle account){
        Identity(String number,int presentation){this(number,presentation,"tel",null);}
        Identity(String number,int presentation,String scheme){this(number,presentation,scheme,null);}
        boolean phoneNumber(){return scheme==null || scheme.isEmpty() || "tel".equalsIgnoreCase(scheme);}
        boolean hidden(){
            return number==null || number.isBlank() || switch(presentation){
                case android.telecom.TelecomManager.PRESENTATION_RESTRICTED,
                     android.telecom.TelecomManager.PRESENTATION_UNKNOWN,
                     android.telecom.TelecomManager.PRESENTATION_PAYPHONE -> true;
                default -> false;
            };
        }
        String callerContext(Match match){
            return switch(match){
                case CONTACT -> "es uno de los contactos";
                case STRANGER -> hidden()?"número oculto":"número no guardado";
                case UNAVAILABLE -> UNCONFIRMED;
            };
        }
    }
    // Object identity also identifies the lookup generation when a number changes A -> B -> A.
    static final class Lookup {
        final Identity identity;
        Match result=Match.UNAVAILABLE;
        /** Who it matched, or almost matched; empty for a stranger. */
        String name="";
        private boolean attempted;
        boolean attempted(){return attempted;}
        boolean resolved,manualPending;
        Lookup replacement(Identity latest,boolean manualConnecting){
            Lookup next=new Lookup(latest);
            next.manualPending=manualPending || manualConnecting;
            return next;
        }
        boolean claimAutomatic(boolean due,boolean enabled,boolean singleRingingCall,boolean safe){
            if(attempted || !due || !enabled || !singleRingingCall || !safe)return false;
            attempted=true;return true;
        }
        Lookup(Identity identity){this.identity=identity;}
        boolean current(Lookup active,Identity latest){return this==active && identity.equals(latest);}
        boolean permits(Identity now,boolean permission,boolean liveLine){
            return liveLine && identity.phoneNumber() && identity.equals(now) && automatic(result,permission);
        }
    }
    enum Match { CONTACT, STRANGER, UNAVAILABLE }
    static boolean allowed(Context c){
        return c.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED;
    }
    /** Ten digits; Mexican area codes never start with 0 or 1. */
    private static final String NATIONAL="[2-9][0-9]{9}";
    private static final java.util.regex.Pattern MEXICO=java.util.regex.Pattern.compile("(?:(?:\\+|00)?521?|01|04[45])?("+NATIONAL+")");
    private static String compact(String raw){
        return raw==null?"":java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}().\\p{Pd}]","");
    }
    /** The number with its country, or "" when it has none and is not a complete Mexican number. */
    static String full(String raw){
        String n=compact(raw);
        var mexican=MEXICO.matcher(n);
        if(mexican.matches())return "+52"+mexican.group(1);
        if(n.startsWith("00"))n="+"+n.substring(2);
        return n.matches("\\+[0-9]{7,15}")?n:"";
    }
    /** Every way a contact may have been saved, including the prefixes Mexico dropped in 2019. */
    static List<String> candidates(String raw){
        String n=compact(raw),full=full(raw);
        if(n.isEmpty())return List.of();
        var numbers=new java.util.LinkedHashSet<String>();
        if(!full.isEmpty()){
            numbers.add(full);numbers.add("00"+full.substring(1));
            var mexican=MEXICO.matcher(full);
            if(mexican.matches())for(String prefix:List.of("","52","+521","521","01","044","045"))numbers.add(prefix+mexican.group(1));
            else numbers.add(full.substring(1));
        }
        numbers.add(n);
        return List.copyOf(numbers);
    }
    private static String digits(String raw){return compact(raw).replaceAll("[^0-9]","");}
    private static boolean sameEnding(String a,String b){
        String one=digits(a),two=digits(b);
        int shorter=Math.min(one.length(),two.length());
        return shorter>=7 && (one.endsWith(two) || two.endsWith(one));
    }
    /** Phone lookup also returns loose suffix matches; each row is compared here. In doubt it is never a stranger. */
    static Match row(String caller,String stored,String normalized){
        String number=compact(caller),full=full(caller),saved=compact(stored);
        if(number.equals(saved))return Match.CONTACT;
        String savedFull=full(stored),normalFull=full(normalized);
        if(full.isEmpty())return Match.UNAVAILABLE; // Short codes and partial numbers cannot be told apart.
        if(full.equals(savedFull) || full.equals(normalFull))return Match.CONTACT;
        // Saved without area code or country: only the ending can be compared.
        if(sameEnding(number,stored) || sameEnding(full,stored) || sameEnding(full,normalized))return Match.UNAVAILABLE;
        return savedFull.isEmpty() && normalFull.isEmpty() && sameLastSeven(full,stored)?Match.UNAVAILABLE:Match.STRANGER;
    }
    private static boolean sameLastSeven(String a,String b){
        String one=digits(a),two=digits(b);
        return one.length()>=7 && two.length()>=7 && one.substring(one.length()-7).equals(two.substring(two.length()-7));
    }
    record Found(Match match,String name){}
    private static final Found UNKNOWN=new Found(Match.UNAVAILABLE,"");
    static Found lookup(Context c,Identity identity){
        if(!identity.phoneNumber() || !allowed(c))return UNKNOWN;
        try{
            Found result=new Found(Match.STRANGER,"");
            for(String candidate:candidates(identity.number())){
                Uri uri=Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI,Uri.encode(candidate));
                try(Cursor rows=c.getContentResolver().query(uri,new String[]{PhoneLookup.NUMBER,PhoneLookup.NORMALIZED_NUMBER,PhoneLookup.DISPLAY_NAME},null,null,null)){
                    if(rows==null)return UNKNOWN;
                    while(rows.moveToNext()){
                        Match match=row(identity.number(),rows.getString(0),rows.getString(1));
                        if(match==Match.STRANGER)continue;
                        Found found=new Found(match,rows.getString(2)==null?"":rows.getString(2).strip());
                        if(match==Match.CONTACT)return found;
                        result=found;
                    }
                }
            }
            return result;
        }catch(RuntimeException failure){return UNKNOWN;}
    }
    /** Said while it rings, so the owner sees why a call is or is not filtered. */
    static String explain(Match match,String name,boolean hidden,boolean allowed){
        return switch(match){
            case CONTACT -> name.isEmpty()?"Es uno de tus contactos; no la filtro":"Está en tus contactos como "+name+"; no la filtro";
            case STRANGER -> "Número que no tienes guardado";
            case UNAVAILABLE -> !allowed?"Falta el permiso de contactos; tú decides":hidden?"Número oculto; tú decides"
                    :name.isEmpty()?"No se sabe si es un contacto; tú decides":"Se parece al número de "+name+"; tú decides";
        };
    }
    static boolean automatic(Match match,boolean permitted){return permitted && match==Match.STRANGER;}
}
