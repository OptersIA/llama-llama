package local.filtro.llamadas;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public final class SettingsActivity extends Screen {
    private static final int[] DELAYS={0,2,5,8,12};
    private static final int ASK_QUIET=45;
    private Config config;
    private EditText greeting,key,rules;
    private TextView greetingStatus,delayNote,delayStatus,speechState,speechStatus,aiStatus;
    private LinearLayout aiBox;
    private Switch recording,ai,tap;
    Segments delays;
    private int delay;
    private long askedAt;
    private String voice;
    private VoicePreview preview;
    private Button listen;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);config=new Config(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // The key may be on screen.
        header("Ajustes",true);
        buildGreeting();buildDelay();buildSpeech();buildRecording();buildAi();
        showFooter();
        Button save=button(footer,"Guardar",Tone.PRIMARY,this::save);
        ((LinearLayout.LayoutParams)save.getLayoutParams()).topMargin=0;
    }
    private void buildGreeting(){
        LinearLayout box=section("Tu *saludo*");
        note(box,"Es lo que escucha quien llama. Lo dice la voz de tu teléfono.");
        gap(box,8);
        greeting=input(box,"",config.greeting(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout buttons=row(box);((LinearLayout.LayoutParams)buttons.getLayoutParams()).topMargin=dp(10);
        listen=small(null,"Escuchar",Tone.TONAL,this::listen);buttons.addView(listen,weight(1));gap(buttons,8);
        buttons.addView(small(null,"Usar el original",Tone.OUTLINE,()->greeting.setText(Config.DEFAULT_GREETING)),weight(1));
        greetingStatus=statusStrip(box);
    }
    private void buildDelay(){
        LinearLayout box=section("Cuánto *suena* antes");
        String[] labels=new String[DELAYS.length];
        for(int i=0;i<DELAYS.length;i++)labels[i]=DELAYS[i]==0?"Nada":DELAYS[i]+" s";
        delays=new Segments(box,labels,0,i->{delay=DELAYS[i];explainDelay();});
        delayNote=note(box,"");
        delayStatus=statusStrip(box);
        gap(box,10);
        tap=switchRow(box,"Un toque cuando diga quién es","Vibra una vez, corto y sin sonido.",null);
        tap.setChecked(config.tap());
        showDelay(config.ringDelaySec());
    }
    private void showDelay(int seconds){
        int nearest=0;
        for(int i=0;i<DELAYS.length;i++)if(Math.abs(DELAYS[i]-seconds)<Math.abs(DELAYS[nearest]-seconds))nearest=i;
        delay=DELAYS[nearest];delays.select(nearest);explainDelay();
    }
    private void explainDelay(){
        delayNote.setText(delay>0?"Es el tiempo que tienes para contestar o rechazar antes de que entre el filtro."
                :"Con números que no tienes guardados tu teléfono no suena: contesto de inmediato. Tus contactos suenan como siempre."
                +(HushService.chosen(this)?"":"\n\nAl guardar, Android te pide permiso: elige Llama llama. Ocupa el lugar del filtro de spam de tu Teléfono."));
    }
    /** Silence needs Android's permission, and a way to make the phone ring if the filter fails. */
    private boolean mayBeQuiet(){
        if(!Bell.works(this)){
            strip(delayStatus,"Activa mis avisos: si algo falla, con uno hago sonar la llamada. Luego toca Guardar otra vez.");
            open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
            return false;
        }
        if(HushService.chosen(this))return true;
        HushService.offer(this,true);
        Intent ask=HushService.request(this);
        askedAt=SystemClock.elapsedRealtime();
        try{
            if(ask!=null){startActivityForResult(ask,ASK_QUIET);return false;}
        }catch(RuntimeException refused){android.util.Log.w("Filtro","role request",refused);}
        notQuiet("Este teléfono no deja que otra app calle las llamadas.");
        return false;
    }
    private void notQuiet(String why){
        HushService.offer(this,false);
        showDelay(config.quiet()?5:config.ringDelaySec());
        strip(delayStatus,why+" Dejé "+delay+" segundos.");
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=ASK_QUIET)return;
        if(HushService.chosen(this)){showDelay(0);save();return;} // Android may have built this screen again meanwhile.
        if(SystemClock.elapsedRealtime()-askedAt>1000){notQuiet("Sin ese permiso tu teléfono suena antes de que yo conteste.");return;}
        // Too quick for a person: Android was told not to ask again, and only its own list can change that.
        strip(delayStatus,"Android ya no pregunta. En «App de identificación de llamadas y filtro de spam» elige Llama llama, regresa y toca Guardar.");
        open(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }
    private void open(Intent page){
        try{startActivity(page);}catch(RuntimeException missing){message("Ábrelo en los Ajustes de tu teléfono");}
    }
    private void buildSpeech(){
        LinearLayout box=section("Voz a *texto*");
        speechState=note(box,"");
        button(box,"Probar voz a texto",Tone.TONAL,()->checkSpeech(text->{strip(speechStatus,text);showSpeech();}));
        speechStatus=statusStrip(box);
        note(box,"La prueba usa una frase inventada, no tu voz ni una llamada.");
        showSpeech();
    }
    private void showSpeech(){
        String mode=config.model(Config.LOCAL);
        speechState.setText(!config.speechReady()?"Pendiente. Haz la prueba para activar el filtro."
                :SpeechText.ON_DEVICE.equals(mode)?"Lista. El texto se hace en tu teléfono."
                :"Lista con "+SpeechCheck.name(mode)+". Puede usar internet.");
    }
    private void buildRecording(){
        LinearLayout box=section("Grabación");
        recording=switchRow(box,"Grabar las llamadas filtradas","Se guardan solo en este teléfono. Avisa en tu saludo si lo activas.",null);
        recording.setChecked(config.recording());
    }
    private void buildAi(){
        LinearLayout box=section("IA, si *quieres*");
        ai=switchRow(box,"Que Gemini converse con quien llama","Necesita internet y una clave tuya. La voz de la llamada se envía a Google.",null);
        aiBox=column();box.addView(aiBox,wide());
        fieldTitle(aiBox,"Clave de Gemini");
        key=input(aiBox,config.hasKey(Config.GEMINI)?"Ya hay una clave guardada":"Pega aquí tu clave","",
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if(config.hasKey(Config.GEMINI))button(aiBox,"Borrar la clave",Tone.DANGER,()->new AlertDialog.Builder(this)
                .setMessage("¿Borrar la clave guardada? El filtro seguirá funcionando sin IA.").setNegativeButton("Cancelar",null)
                .setPositiveButton("Borrar",(d,w)->{config.forgetKey(Config.GEMINI);LineAccess.refresh();recreate();}).show());
        fieldTitle(aiBox,"Voz");
        voice=config.voice(Config.GEMINI);
        Flow choices=flow(aiBox,8,8);
        List<TextView> all=new ArrayList<>();
        for(String name:Config.GEMINI_VOICES){
            TextView option=chip(choices,name,()->{});
            option.setOnClickListener(v->{voice=name;for(TextView t:all)chip(t,t==option);});
            chip(option,name.equals(voice));all.add(option);
        }
        fieldTitle(aiBox,"Instrucciones");
        rules=input(aiBox,"",config.rules(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        aiStatus=statusStrip(aiBox);
        ai.setChecked(Config.GEMINI.equals(config.engine()));
        aiBox.setVisibility(ai.isChecked()?View.VISIBLE:View.GONE);
        ai.setOnCheckedChangeListener((v,on)->aiBox.setVisibility(on?View.VISIBLE:View.GONE));
    }
    private String typedGreeting(){
        String text=greeting.getText().toString().strip();
        if(Config.validGreeting(text))return text;
        strip(greetingStatus,"Escribe un saludo de hasta "+Config.MAX_GREETING+" letras.");
        return null;
    }
    private void listen(){
        if(preview!=null){preview.close();preview=null;listen.setText("Escuchar");strip(greetingStatus,"");return;}
        if(PhoneService.hasActiveCall()){message("Espera a que termine la llamada");return;}
        String text=typedGreeting();
        if(text==null)return;
        strip(greetingStatus,"Preparando la voz…");listen.setText("Detener");
        String typedKey=key.getText().toString().strip();
        boolean useAi=ai.isChecked() && (!typedKey.isEmpty() || config.hasKey(Config.GEMINI));
        VoiceEngine.Selection selection=useAi?new VoiceEngine.Selection(Config.GEMINI,config.model(Config.GEMINI),voice)
                :new VoiceEngine.Selection(Config.LOCAL,"","");
        preview=new VoicePreview(config,text,selection,result->{preview=null;listen.setText("Escuchar");strip(greetingStatus,result);});
        preview.start(typedKey);
    }
    private void save(){
        String text=typedGreeting();
        if(text==null){greeting.requestFocus();return;}
        String typedKey=key.getText().toString().strip();
        if(ai.isChecked() && typedKey.isEmpty() && !config.hasKey(Config.GEMINI)){
            strip(aiStatus,"Pega tu clave de Gemini o apaga la IA.");key.requestFocus();return;
        }
        if(delay==0 && !mayBeQuiet())return;
        SharedPreferences.Editor edit=config.prefs.edit();
        try{if(!typedKey.isEmpty())config.stageKey(edit,Config.GEMINI,typedKey);}
        catch(java.security.GeneralSecurityException | java.io.IOException | RuntimeException e){
            strip(aiStatus,"No se pudo guardar la clave en este teléfono.");return;
        }
        edit.putString("greeting",text).putInt("ringDelay",delay).putBoolean("tap",tap.isChecked()).putBoolean("recording",recording.isChecked())
                .putString("engine",ai.isChecked()?Config.GEMINI:Config.LOCAL).putString(Config.field(Config.GEMINI,"voice"),voice)
                .putString("rules",rules.getText().toString().strip()).apply();
        HushService.offer(this,delay==0);
        strip(delayStatus,"");
        LineAccess.refresh();
        // The phrases must be ready before the next call, not during it.
        Phrases.prepare(this,Phrases.all(text),why->{
            if(isFinishing() || isDestroyed())return;
            if(why.isEmpty()){Phrases.keepOnly(this,Phrases.all(text));message("Guardado");finish();}
            else strip(greetingStatus,"Se guardó, pero falta la voz: "+why);
        });
    }
    @Override protected void onStop(){
        if(preview!=null){preview.close();preview=null;listen.setText("Escuchar");strip(greetingStatus,"");}
        super.onStop();
    }
}
