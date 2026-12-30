package local.filtro.llamadas;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.*;
import java.net.Inet4Address;
import java.util.HashSet;
import java.util.Set;

/**
 * The Wi-Fi networks where Android turns wireless debugging on without asking. On any other its question would come up out
 * of nowhere, so there {@link AdbLink} waits for the owner to ask for it.
 * A network is told by its router: Android gives its name only to apps that may know where the phone is.
 */
final class KnownWifi {
    private static final String KEPT="wifiAllowed";
    private KnownWifi(){}

    @SuppressWarnings("deprecation") // getAllNetworks: the Wi-Fi is not always the network in use.
    private static LinkProperties link(Context app){
        ConnectivityManager net=app.getSystemService(ConnectivityManager.class);
        for(Network n:net.getAllNetworks()){
            NetworkCapabilities can=net.getNetworkCapabilities(n);
            if(can!=null && can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !can.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
                return net.getLinkProperties(n);
        }
        return null;
    }
    static boolean connected(Context app){return link(app)!=null;}
    /** The router's two addresses, as "192.168.1.254 fe80::1". Either may be missing; empty without Wi-Fi. */
    private static String here(Context app){
        LinkProperties link=link(app);
        String four="",six="";
        if(link!=null)for(RouteInfo route:link.getRoutes()){
            if(!route.isDefaultRoute() || !route.hasGateway())continue;
            String router=route.getGateway().getHostAddress().replaceFirst("%.*",""); // Without the name of the antenna.
            if(route.getGateway() instanceof Inet4Address)four=router;else if(six.isEmpty())six=router;
        }
        return four.isEmpty() && six.isEmpty()?"":four+" "+six;
    }
    /** Right after connecting, one of the two may still be on its way. */
    static boolean same(String a,String b){
        String[] x=a.split(" ",2),y=b.split(" ",2);
        return x[0].equals(y[0]) && (x[1].isEmpty() || y[1].isEmpty() || x[1].equals(y[1]));
    }
    static boolean allowed(Context app){
        String here=here(app);
        return !here.isEmpty() && new Config(app).prefs.getStringSet(KEPT,Set.of()).stream().anyMatch(one->same(one,here));
    }
    /** What Android does on the Wi-Fi of this moment. */
    static void remember(Context app,boolean allowed){
        String here=here(app);
        if(here.isEmpty())return;
        SharedPreferences prefs=new Config(app).prefs;
        Set<String> kept=new HashSet<>(prefs.getStringSet(KEPT,Set.of()));
        if(allowed && kept.stream().anyMatch(one->same(one,here) && one.length()>=here.length()))return;
        if(kept.removeIf(one->same(one,here))|(allowed && kept.add(here)))prefs.edit().putStringSet(KEPT,kept).apply();
    }
}
