package local.filtro.llamadas;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

/** How to let the phone recognise this app. Done once; the six digits are typed in {@link PairService}'s notification. */
public final class PairActivity extends Screen {
    private TextView title,why,state;
    private LinearLayout steps;
    private Button open;
    private int shown=-1;
    private final LineAccess.Listener updates=this::render;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);LineAccess.init(this);
        header("Vincular",true);
        title=ui.title("",28,INK,BLUE);body.addView(title,wide());
        why=text("",17,BODY,false);
        why.setPadding(0,dp(14),0,dp(8));body.addView(why,wide());
        state=statusStrip(body);state.setBackground(ui.paper(AMBER,2));
        steps=column();body.addView(steps,wide());
        showFooter();
        open=button(footer,"Abrir ajustes",Tone.PRIMARY,this::open);
        ((LinearLayout.LayoutParams)open.getLayoutParams()).topMargin=0;
        // Android closed the app meanwhile, and what was missing is not known yet: the main screen asks again.
        if(b!=null && b.getBoolean("stuck") && !stuck() && !LineAccess.connecting())finish();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putBoolean("stuck",shown==3);}
    @Override protected void onStart(){
        super.onStart();LineAccess.watch(updates);render();
        if(LineAccess.refused())LineAccess.connect(); // The owner may come back from allowing it.
    }
    @Override protected void onStop(){LineAccess.unwatch(updates);super.onStop();}
    private boolean developer(){return Settings.Global.getInt(getContentResolver(),Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,0)!=0;}
    private boolean wifi(){
        var net=getSystemService(android.net.ConnectivityManager.class);
        var now=net==null?null:net.getNetworkCapabilities(net.getActiveNetwork());
        return now==null?false:now.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
    }
    /** The phone knows the app, but an option of its own still keeps it from giving permissions. */
    static boolean stuck(){return AudioUserService.isOppoFamily() && LineAccess.refused();}
    private void render(){
        boolean stuck=stuck() || shown==3 && LineAccess.connecting();
        if(LineAccess.line!=null || shown==3 && !stuck){finish();return;}
        // Only what can be done now: the second part means nothing until the first one is done.
        int part=stuck?3:developer()?2:1;
        if(shown!=part){
            shown=part;steps.removeAllViews();
            boolean xiaomi=AudioUserService.isXiaomiFamily(),oppo=AudioUserService.isOppoFamily();
            if(part==3){
                title.setText(ui.marked("Falta\n*una opción*",BLUE));
                why.setText("Tu teléfono ya reconoce a la app, pero no deja darle permisos. Se arregla así:");
                option("Se queda encendida.");
                step("Vuelve aquí. Si nada cambia, reinicia el teléfono.");
            }else if(part==1){
                title.setText(ui.marked("Primero,\n*7 toques*",BLUE));
                why.setText("Parte 1 de 2. Android esconde los ajustes que necesitamos y así se abren.");
                String inside=numberInside(android.os.Build.MANUFACTURER);
                step("Toca *Abrir ajustes* y busca *"+(xiaomi?"Versión del SO":"Número de compilación")+"*."+(inside.isEmpty()?"":" Si no lo ves, entra a *"+inside+"*."));
                step("Tócalo *7 veces* seguidas y vuelve aquí.");
            }else{
                title.setText(ui.marked("Ahora,\n*el código*",BLUE));
                why.setText("Parte 2 de 2. Tu teléfono te da 6 números y tú se los pasas a la app.");
                if(xiaomi)step("Toca *Abrir ajustes* y enciende *Depuración USB* y *Depuración USB (Ajustes de seguridad)*.");
                if(oppo)option("Si ni así sale, sigue.");
                step((xiaomi?"Ahí mismo entra":oppo?"Más arriba, entra":"Toca *Abrir ajustes*, entra")+" a *Depuración inalámbrica* y enciéndela. Si pregunta por tu red, marca *Permitir siempre en esta red*.");
                step("Toca *Vincular dispositivo con código* y deja abiertos los 6 números.");
                step("Baja las notificaciones y escríbelos en la de *Vincular Llama llama*.");
            }
        }
        strip(state,part==3?"":new Config(this).linked() || LineAccess.restoring()?LineAccess.status
                :part==2 && !wifi()?"Conéctate a una red Wi-Fi antes de seguir.":"");
    }
    /** Without it, these phones refuse every permission the app asks for. Many hide it unless they are in English. */
    private void option(String otherwise){
        step("Toca *Abrir ajustes*, baja casi hasta el final y enciende *Disable system optimization*. En versiones anteriores es *Desactivar supervisión de permisos*. Si sale una advertencia, acéptala.");
        step("¿No aparece? Pon el teléfono en inglés, enciéndela y regresa a español. "+otherwise);
    }
    /** The button opens "About phone"; these makers keep the build number one page further in. */
    static String numberInside(String maker){
        return switch(maker==null?"":maker.toLowerCase(java.util.Locale.ROOT)){
            case "motorola"->"Identificadores del dispositivo";
            case "samsung"->"Información de software";
            case "oneplus","oppo","realme"->"Versión";
            default->"";
        };
    }
    private void step(String words){
        int n=steps.getChildCount();
        LinearLayout sheet=row(null);sheet.setBaselineAligned(false);sheet.setGravity(android.view.Gravity.TOP);sheet.setBackground(ui.paper(BLUE_WASH,n));
        sheet.setPadding(dp(18),dp(18),dp(18),dp(20));
        TextView number=ui.title(String.valueOf(n+1),20,INK,0);number.setAccessibilityHeading(false);
        sheet.addView(number,new LinearLayout.LayoutParams(dp(34),-2));
        TextView t=text("",17,INK,false);
        android.text.SpannableStringBuilder rich=new android.text.SpannableStringBuilder();
        String[] parts=words.split("\\*");
        for(int i=0;i<parts.length;i++){
            int from=rich.length();rich.append(parts[i]);
            if(i%2==1)rich.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),from,rich.length(),0);
        }
        t.setText(rich);sheet.addView(t,weight(1));
        LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(10);steps.addView(sheet,lp);
    }
    private void open(){
        if(shown==3){go(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));return;}
        if(!developer()){go(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));return;}
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},44);return;
        }
        PairService.ask(this);
        // Phones that understand it scroll straight to the switch; the others just open the page.
        Bundle where=new Bundle();where.putString(":settings:fragment_args_key","toggle_adb_wireless");
        go(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key","toggle_adb_wireless")
                .putExtra(":settings:show_fragment_args",where));
    }
    private void go(Intent page){
        try{startActivity(page);}
        catch(RuntimeException e){try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(RuntimeException none){message("Abre los Ajustes del teléfono");}}
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request!=44)return;
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)open();
        else{
            message("Permite las notificaciones: ahí se escribe el código");
            try{startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));}
            catch(RuntimeException ignored){}
        }
    }
}
