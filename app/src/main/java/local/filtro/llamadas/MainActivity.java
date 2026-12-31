package local.filtro.llamadas;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Screen {
    private TextView engineBadge,headline,pitch,speechStatusText,lineStatus,armNote;
    private TextView callBadge,callText,captionsEmpty;
    private Step permissions,grant,keyButton,overlayGrant;
    private Button unlink,hero,update,arm,manual,rejectBtn,answerSelf,take,rejectLive,mic,sendGuide;
    private LinearLayout tools,historyBox,permissionBox,callCard,ringRow,actionRow,coaching,captionBox,history;
    private String renderedCallId="",setupNotice="";
    private CaptionScroll captionScroll;
    private EditText guideText;
    private String draftCall="";
    private Config config;
    private boolean drawing;
    private String historyKey="",callState="",captionsShown="";
    private Boolean micOpen,armShown;
    private TextView toolsTitle,permissionNote;
    private boolean toolsOpen,resumed,speechTried,updateTouched;
    private final LineAccess.Listener updates=this::render;
    private final Runnable expiry=this::render;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);config=new Config(this);LineAccess.init(this);
        roof(BRAND);body.setPadding(0,0,0,0);
        buildHero();
        buildCallCard();
        buildSteps();
        buildHistory();
        buildTools();
        buildMaker();
        if(b==null)arrive(getIntent());
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);arrive(i);}
    /** From the notice about a new version, what to do comes up at once; not again when the app is reopened from the recent ones. */
    private void arrive(Intent i){
        updateTouched=i.getBooleanExtra(NewVersionJob.TOUCHED,false) && (i.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)==0;
    }

    /** Blue cover: what the filter is doing right now, the one thing to do next, and the owl. */
    private void buildHero(){
        FrameLayout cover=new FrameLayout(this);cover.setBackgroundColor(BRAND);cover.setClipChildren(true);
        body.addView(cover,wide());
        cover.addView(new View(this){
            private final android.graphics.Paint light=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.Path sheet=new android.graphics.Path();
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float w=getWidth(),h=getHeight();light.setColor(SKY_LIGHT);
                sheet.rewind();sheet.moveTo(w*0.56f,h*0.16f);sheet.lineTo(w*0.93f,h*0.30f);sheet.lineTo(w*1.08f,h*0.78f);
                sheet.lineTo(w*0.80f,h*1.1f);sheet.lineTo(w*0.36f,h*0.98f);sheet.lineTo(w*0.26f,h*0.55f);sheet.close();
                canvas.drawPath(sheet,light);
            }
        },new FrameLayout.LayoutParams(-1,0){{height=1;}});
        View sheet=cover.getChildAt(0);
        cover.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->sheet.layout(0,0,r-l,b-t));

        LinearLayout box=column();box.setPadding(dp(24),dp(6),dp(24),0);cover.addView(box,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout bar=row(box);
        TextView name=ui.title("Llama llama",14.5f,INK,0);name.setAccessibilityHeading(false);
        bar.addView(name,weight(1));
        engineBadge=badge(bar,"Con IA",Color.WHITE,INK);
        Button settings=link(bar,"Ajustes",()->startActivity(new Intent(this,SettingsActivity.class)));
        settings.setPadding(dp(14),dp(8),0,dp(8));
        headline=ui.title("",30,INK,0);headline.setAllCaps(false);
        LinearLayout.LayoutParams hl=wide();hl.topMargin=dp(32);box.addView(headline,hl);
        pitch=text("",18,INK,false);pitch.setLineSpacing(dp(4),1);
        LinearLayout.LayoutParams pl=wide();pl.topMargin=dp(14);box.addView(pitch,pl);
        FrameLayout foot=new FrameLayout(this);box.addView(foot,new LinearLayout.LayoutParams(-1,dp(ui.largeText()?290:196)));
        ImageView owl=new ImageView(this);owl.setImageResource(R.drawable.buho);owl.setScaleType(ImageView.ScaleType.FIT_START);
        owl.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Taller than its frame on purpose: the owl rises from the edge of the block.
        FrameLayout.LayoutParams ol=new FrameLayout.LayoutParams(dp(156),dp(219),Gravity.END|Gravity.TOP);ol.topMargin=dp(ui.largeText()?98:4);
        foot.setClipChildren(true);foot.addView(owl,ol);
        hero=ui.button("",Tone.PRIMARY,()->{});
        FrameLayout.LayoutParams bl=new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.TOP);bl.topMargin=dp(28);foot.addView(hero,bl);
        // Beside the owl, in a place that is always there: nothing moves under the finger when it shows up.
        update=link("Hay versión nueva",this::offerUpdate);update.setVisibility(View.GONE);
        FrameLayout.LayoutParams ul=new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.BOTTOM);
        ul.rightMargin=dp(164);ul.bottomMargin=dp(14);foot.addView(update,ul);
    }
    private Button link(LinearLayout parent,String title,Runnable action){
        Button b=link(title,action);parent.addView(b,new LinearLayout.LayoutParams(-2,-2));return b;
    }
    /** Plain underlined action, for everything that is not the main thing to do. */
    private Button link(String title,Runnable action){
        Button b=ui.small(title,Tone.GHOST,action);b.setTextColor(INK);b.setTextSize(16.5f);
        b.setPaintFlags(b.getPaintFlags()|android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        b.setPadding(0,dp(8),0,dp(8));b.setGravity(Gravity.CENTER_VERTICAL);
        return b;
    }
    private void offerUpdate(){
        NewVersion.Release latest=NewVersion.offered(this);
        if(latest==null)return;
        new android.app.AlertDialog.Builder(this).setTitle("Ya salió la "+latest.name())
                .setMessage("Se descarga en tu navegador. Cuando termine, abre el archivo y toca «Actualizar». No pierdes nada de lo que ya tienes.")
                .setPositiveButton("Descargar",(d,w)->browse(latest.file())).setNegativeButton("Ahora no",null).show();
    }
    private void browse(String page){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(page)));}
        catch(RuntimeException noBrowser){message(page);}
    }

    private void buildCallCard(){
        callCard=band(INK);callCard.setVisibility(View.GONE);
        LinearLayout head=row(callCard);
        callBadge=badge(head,"",INK,BRAND);
        spacer(head);
        callText=ui.title("",20,Color.WHITE,SKY_LIGHT);callText.setPadding(0,dp(12),0,dp(2));callCard.addView(callText,wide());

        captionScroll=new CaptionScroll(this,dp(300));captionScroll.setVerticalScrollBarEnabled(false);
        captionScroll.setNestedScrollingEnabled(true);
        captionBox=column();captionBox.setPadding(0,0,0,dp(4));
        captionScroll.addView(captionBox,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(6);callCard.addView(captionScroll,lp);
        captionsEmpty=note(callCard,"Aquí verás lo que diga la persona");captionsEmpty.setTextColor(FOG);captionsEmpty.setVisibility(View.GONE);

        coaching=column();coaching.setVisibility(View.GONE);
        LinearLayout.LayoutParams clp=wide();clp.topMargin=dp(14);callCard.addView(coaching,clp);
                TextView title=text("Dile a la IA qué responder",16,Color.WHITE,true);title.setPadding(0,dp(2),0,0);coaching.addView(title,wide());
        LinearLayout send=row(coaching);((LinearLayout.LayoutParams)send.getLayoutParams()).topMargin=dp(10);
        guideText=input(null,"Escribe qué quieres que diga…","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        guideText.setMaxLines(4);
        guideText.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                PhoneService service=PhoneService.current;
                if(!drawing && service!=null && draftCall.equals(service.activeRecordId()))service.editGuide(s.toString());
            }
            public void afterTextChanged(android.text.Editable s){}
        });
        send.addView(guideText,weight(1));gap(send,8);
        sendGuide=button(null,"Enviar",Tone.BLUE_SOLID,this::sendGuide);
        send.addView(sendGuide,new LinearLayout.LayoutParams(-2,-2));

        // Ringing fallback (overlay not permitted): hero AI button on top, left-reject / right-answer below.
        ringRow=column();
        LinearLayout.LayoutParams rlp=wide();rlp.topMargin=dp(12);callCard.addView(ringRow,rlp);
        manual=button(null,"Filtrar llamada",Tone.BLUE_SOLID,()->{});
        bindAction(manual,"answer");
        manual.setSingleLine(true);
        ringRow.addView(manual,wide());
        LinearLayout bottomRing=row(null);
        LinearLayout.LayoutParams brlp=wide();brlp.topMargin=dp(10);ringRow.addView(bottomRing,brlp);
        rejectBtn=button(null,"Rechazar",Tone.DANGER_SOLID,()->{});
        bindAction(rejectBtn,"reject");
        rejectBtn.setSingleLine(true);
        bottomRing.addView(rejectBtn,new LinearLayout.LayoutParams(0,-2,1));gap(bottomRing,10);
        answerSelf=button(null,"Contestar yo",Tone.GO,()->{});
        bindAction(answerSelf,"self");
        answerSelf.setSingleLine(true);
        bottomRing.addView(answerSelf,new LinearLayout.LayoutParams(0,-2,1));
        ui.stackIfLarge(bottomRing);
        mic=button(callCard,"",Tone.NEUTRAL,()->{if(PhoneService.current!=null)PhoneService.current.toggleMicMute();});
        mic.setTextSize(15.5f);
        actionRow=row(callCard);((LinearLayout.LayoutParams)actionRow.getLayoutParams()).topMargin=dp(12);
        rejectLive=button(null,"Rechazar",Tone.DANGER_SOLID,()->{});
        bindAction(rejectLive,"reject");rejectLive.setMinHeight(dp(54));rejectLive.setSingleLine(true);
        actionRow.addView(rejectLive,new LinearLayout.LayoutParams(0,-2,1));gap(actionRow,10);
        take=button(null,"Contestar yo",Tone.GO,()->{});
        bindAction(take,"take");take.setMinHeight(dp(54));take.setSingleLine(true);
        actionRow.addView(take,new LinearLayout.LayoutParams(0,-2,1));
        ui.stackIfLarge(actionRow);
    }

    private void bindAction(Button button,String command){
        new TapBinding<>(()->renderedCallId,(String expected)->{
            PhoneService service=PhoneService.current;
            if(service!=null)service.action(command,expected);
        }).bind(button);
    }
    private void sendGuide(){
        PhoneService service=PhoneService.current;
        String words=guideText.getText().toString();
        if(words.isBlank()){guideText.requestFocus();return;}
        if(service==null || !service.guide(words))message(service==null?VoiceEngine.CANNOT_GUIDE:service.guideFailure());
    }

    private void buildSteps(){
        permissionBox=band(BLUE_WASH);
        permissionBox.addView(ui.title("Antes de *empezar*",26,INK,BLUE),wide());
        permissions=step("Dar permisos",this::askPermissions);
        permissionNote=note(permissionBox,"Para saber quién es contacto y pasar la voz a texto. En el micrófono elige «Mientras la app está en uso».");
        grant=step("Vincular con tu teléfono",this::link);
        lineStatus=note(permissionBox,"");
        overlayGrant=step("Mostrar sobre otras apps",this::openOverlaySettings);
        keyButton=step("Probar voz a texto",this::tryVoice);
        speechStatusText=statusStrip(permissionBox);speechStatusText.setBackground(ui.paper(Color.WHITE,1));
    }
    private Step step(String label,Runnable action){
        Step s=new Step(ui,label,permissionBox.getChildCount(),action);
        LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(8);permissionBox.addView(s,lp);return s;
    }
    private static final String[] NEEDED={Manifest.permission.READ_CONTACTS,Manifest.permission.READ_PHONE_STATE,Manifest.permission.RECORD_AUDIO};
    static final int ASK_ALL=42;
    private boolean has(String permission){return checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;}
    private boolean permitted(){for(String p:NEEDED)if(!has(p))return false;return true;}
    /** One tap: Android then asks for each of them in a row. Notifications are where the linking code is typed. */
    private void askPermissions(){
        requestPermissions(new String[]{NEEDED[0],NEEDED[1],NEEDED[2],Manifest.permission.POST_NOTIFICATIONS},ASK_ALL);
    }
    private void tryVoice(){
        if(Config.GEMINI.equals(config.engine())){startActivity(new Intent(this,SettingsActivity.class));return;}
        speechTried=true;checkSpeech(text->{strip(speechStatusText,text);render();});
    }
    /** The phone may already know this app; only otherwise does it take the code. */
    private void link(){
        if(!config.linked() || PairActivity.stuck() || AutoBlocker.on(this)){startActivity(new Intent(this,PairActivity.class));return;}
        if(!AdbLink.willAsk(this)){relink();return;}
        new android.app.AlertDialog.Builder(this).setTitle("Android te va a preguntar")
                .setMessage("Quiere saber si permites la depuración inalámbrica en esta red Wi-Fi.\n\nMarca «Permitir siempre en esta red» y toca «Permitir». Hazlo solo en una red de confianza, como la de tu casa.")
                .setPositiveButton("Seguir",(d,w)->relink()).setNegativeButton("Ahora no",null).show();
    }
    private void relink(){
        LineAccess.restore(true,problem->{
            if(isDestroyed() || problem.isEmpty())return;
            boolean stuck=PairActivity.stuck();
            if(!stuck)message(problem);
            if(stuck || AdbLink.NOT_PAIRED.equals(problem))startActivity(new Intent(this,PairActivity.class));
            else if(AdbLink.NEEDS_WIRELESS.equals(problem))
                try{startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));}catch(RuntimeException ignored){}
        });
    }
    private void disconnect(){
        new android.app.AlertDialog.Builder(this).setTitle("¿Desconectar?")
                .setMessage("El filtro dejará de contestar hasta que la vincules otra vez. Si una app de banco se queja, apaga además la Depuración USB en Ajustes.")
                .setPositiveButton("Desconectar",(d,w)->{setAuto(false);LineAccess.disconnect();}).setNegativeButton("Cancelar",null).show();
    }
    private void grantAll(){
        setupNotice="Dando permisos…";render();
        LineAccess.oneTapSetup(this,msg->{setupNotice=msg;if(!isDestroyed()){message(msg);render();}});
    }
    private void setAuto(boolean yes){
        config.auto(yes);
        if(yes && PhoneService.current!=null)PhoneService.current.reevaluateAutoAnswer();
        render();
    }

    /** Kept folded: only needed when something goes wrong. */
    private void buildTools(){
        LinearLayout box=column();box.setPadding(dp(24),0,dp(24),dp(8));body.addView(box,wide());
        rule(box,8,8);
        toolsTitle=ui.title("",17,INK,BLUE);toolsTitle.setGravity(Gravity.CENTER_VERTICAL);toolsTitle.setMinHeight(dp(56));
        toolsTitle.setBackground(pressable(round(PAGE,0,0),0,0x2229ABE2));
        toolsTitle.setOnClickListener(v->{toolsOpen=!toolsOpen;showTools();});
        box.addView(toolsTitle,wide());
        LinearLayout row=column();tools=row;box.addView(row,wide());showTools();
        arm=link(row,"Probar el audio con una llamada",()->{
            boolean enable=!PhoneService.armed();PhoneService.arm(enable);
            LineAccess.main.removeCallbacks(expiry);
            if(enable)LineAccess.main.postDelayed(expiry,120050);
            render();
        });
        armNote=text("Llama a este teléfono en los próximos dos minutos desde un número que no tengas guardado. Tras el tono, di algo y haz una pausa: debes escuchar tu voz repetida.",16,INK,false);
        armNote.setBackground(ui.paper(BLUE_WASH,2));armNote.setPadding(dp(16),dp(14),dp(16),dp(16));
        row.addView(armNote,wide());armNote.setVisibility(View.GONE);
        link(row,"Volver a dar los permisos",this::grantAll);
        unlink=link(row,"Desconectar de tu teléfono",this::disconnect);
        link(row,"Ver diagnóstico",()->LineAccess.runDiagnostics(info->{
            if(!isDestroyed())new android.app.AlertDialog.Builder(this).setTitle("Diagnóstico").setMessage(version()+"\n"+info+"\nSin sonar: "+silence()+"\nDepuración: "+debugging()+"\n\nÚltimas llamadas\n"+CallTrail.read(this)).setPositiveButton("Cerrar",null).show();
        }));
    }

    private String debugging(){
        return "USB "+(AdbLink.on(this,"adb_enabled")?"encendida":"apagada")+", inalámbrica "+(AdbLink.wirelessOn(this)?"encendida":"apagada")
                +(config.wirelessDeaths()>1?" porque este teléfono la necesita":"")
                +"\nEsta red Wi-Fi: "+(!KnownWifi.connected(this)?"sin conexión":KnownWifi.allowed(this)?"permitida":"Android todavía pregunta");
    }
    private String silence(){
        return !config.quiet()?"no, espera "+config.ringDelaySec()+" s":!HushService.chosen(this)?"falta el permiso de Android"
                :!Bell.works(this)?"faltan los avisos de la app":"sí";
    }
    private void showTools(){
        toolsTitle.setText(ui.marked("Si algo *falla*  "+(toolsOpen?"−":"+"),BLUE));
        toolsTitle.setStateDescription(toolsOpen?"Abierto":"Cerrado");
        tools.setVisibility(toolsOpen?View.VISIBLE:View.GONE);
    }
    static final String MAKER_SITE="https://opters.com.mx";
    private void buildMaker(){
        LinearLayout box=column();box.setGravity(Gravity.CENTER_HORIZONTAL);box.setPadding(dp(24),dp(20),dp(24),dp(28));
        LinearLayout sign=column();sign.setGravity(Gravity.CENTER);sign.setMinimumHeight(dp(56));sign.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView by=text("Desarrollado por Opters",15,MUTED,false);by.setGravity(Gravity.CENTER);
        TextView site=text("opters.com.mx",15,BLUE_DARK,true);site.setGravity(Gravity.CENTER);site.setPadding(0,dp(4),0,0);
        sign.addView(by);sign.addView(site);
        sign.setBackground(pressable(round(PAGE,12,0),12,0x2229ABE2));
        sign.setOnClickListener(v->browse(MAKER_SITE));
        box.addView(sign,new LinearLayout.LayoutParams(-2,-2));body.addView(box,wide());
    }

    private void openOverlaySettings(){
        Uri pkg=Uri.parse("package:"+getPackageName());
        try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,pkg));}
        catch(RuntimeException e){
            try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,pkg));}
            catch(RuntimeException again){message("Abre Ajustes → Aplicaciones → Llama llama y permite mostrar ventanas emergentes");}
        }
    }

    private void buildHistory(){
        LinearLayout box=column();historyBox=box;box.setPadding(dp(24),dp(32),dp(24),dp(24));body.addView(box,wide());
        box.addView(ui.title("Quién *llamó*",26,INK,BLUE),wide());
        history=column();box.addView(history,wide());
    }

    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==ASK_ALL && results.length>0)for(String p:NEEDED)if(!has(p) && !shouldShowRequestPermissionRationale(p)){
            // Android no longer asks for this one: only its own page can give it.
            message("Falta un permiso. Toca «Permisos» y actívalo");
            try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(RuntimeException ignored){}
            break;
        }
        render();
    }
    // The call overlay is the single in-call surface whenever it is showing; the home card only fills in without it.
    @Override protected void onResume(){super.onResume();resumed=true;LineAccess.ownerBack();render();}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onStart(){super.onStart();LineAccess.watch(updates);LineAccess.resume();
        NewVersion.look(this,20,answered->{if(!isDestroyed())render();});
        if(config.speechReady())Phrases.prepare(this,Phrases.all(config.greeting()),why->{});historyKey="";
        // "Only this time" lapses on its own and would leave the filter off without a word.
        if(!Config.GEMINI.equals(config.engine()) && !config.model(Config.LOCAL).isEmpty() && !Config.microphoneAllowed(this))
            strip(speechStatusText,"Android quitó el permiso de micrófono. Toca «Dar permisos» y elige «Mientras la app está en uso», no «Solo esta vez».");
        render();}
    @Override protected void onStop(){LineAccess.unwatch(updates);super.onStop();}
    @Override protected void onDestroy(){LineAccess.main.removeCallbacks(expiry);super.onDestroy();}

    private void render(){
        drawing=true;
        boolean permitted=permitted();
        boolean lineReady=LineAccess.line!=null;
        String engine=config.engine();
        boolean keyed=config.hasCredentials(engine);
        boolean ai=Config.GEMINI.equals(engine);
        engineBadge.setVisibility(ai?View.VISIBLE:View.GONE);
        boolean overlay=CallOverlay.allowed(this);
        grant.done(lineReady);permissions.done(permitted);permissionNote.setVisibility(permitted?View.GONE:View.VISIBLE);overlayGrant.done(overlay);keyButton.done(ai?keyed:!config.model(Config.LOCAL).isEmpty());
        // Linking gives this one too; it is only a step when that did not work.
        overlayGrant.setVisibility(lineReady && !overlay?View.VISIBLE:View.GONE);
        keyButton.setText(ai?"Guardar la clave de Gemini":"Probar voz a texto");
        boolean voice=ai?keyed:!config.model(Config.LOCAL).isEmpty();
        int left=(lineReady?0:1)+(permitted?0:1)+(lineReady && !overlay?1:0)+(voice?0:1);
        permissionBox.setVisibility(left==0?View.GONE:View.VISIBLE);
        strip(lineStatus,setupNotice.isEmpty()?config.linked() || LineAccess.restoring()?LineAccess.status:"":LineAccess.status+"\n"+setupNotice);
        boolean on=config.auto();
        // Contacts, the line and speech to text are what the filter cannot work without.
        if(left>0){
            headline.setText(ui.marked(left==1?"Falta\n*un paso*":"Faltan\n*"+left+" pasos*",Color.WHITE));
            pitch.setText(on?"Mientras tanto, tus llamadas suenan como siempre.":checkingSpeech()?"Estoy probando la voz. Tarda unos segundos.":"Se hace una sola vez. Toca el botón y te voy llevando.");
            String go=!permitted && !lineReady && !config.linked()?"Empezar":"Seguir";
            if(!permitted)heroAction(go,this::askPermissions);
            else if(!lineReady)heroAction(config.linked()?"Reconectar":go,this::link);
            else if(!overlay)heroAction(go,this::openOverlaySettings);
            else heroAction(ai?"Abrir Ajustes":"Probar voz",this::tryVoice);
            hero.setEnabled(!checkingSpeech());
        }else if(on){
            headline.setText(ui.marked("Yo contesto,\n*bro.*",Color.WHITE));
            pitch.setText(!config.quiet()?"Si no conozco el número, dejo que suene "+config.ringDelaySec()+"\u00a0segundos y pregunto quién es."
                    :HushService.chosen(this) && Bell.works(this)?"Si no conozco el número, contesto sin que suene y pregunto quién es."
                    :"Contesto de inmediato, pero tu teléfono alcanza a sonar. Abre Ajustes y toca Guardar para arreglarlo.");
            heroAction("Apagar filtro",()->setAuto(false));
        }else{
            headline.setText(ui.marked(config.prefs.contains("auto")?"El filtro está\n*apagado*":"Todo\n*listo*",Color.WHITE));
            pitch.setText("Enciéndelo y pregunto quién llama cuando no tengas guardado el número.");
            heroAction("Encender filtro",()->setAuto(true));
        }

        if(left==0)hero.setEnabled(true);
        // During setup an empty list is only noise.
        historyBox.setVisibility(left>0 && Records.get(this).recent().isEmpty()?View.GONE:View.VISIBLE);
        unlink.setVisibility(config.linked()?View.VISIBLE:View.GONE);
        boolean armed=PhoneService.armed();
        if(armed && !toolsOpen){toolsOpen=true;showTools();}
        arm.setEnabled(permitted && lineReady);
        if(armShown==null || armShown!=armed){armShown=armed;arm.setText(armed?"Cancelar la prueba de audio":"Probar el audio con una llamada");}
        armNote.setVisibility(armed?View.VISIBLE:View.GONE);

        PhoneService service=PhoneService.current;
        boolean ringing=service!=null && service.ringing(),running=service!=null && service.running();
        NewVersion.Release latest=ringing || running?null:NewVersion.offered(this);
        update.setVisibility(latest==null?View.GONE:View.VISIBLE);
        if(resumed){
            if(latest!=null){NewVersionJob.seen(this,latest);if(updateTouched)offerUpdate();}
            updateTouched=false;
        }
        String phase=service==null?"":service.phase();
        boolean live=!phase.isEmpty();
        if(phase.isEmpty())phase=PhoneService.lastStatus;
        String callId=service==null?"":service.activeRecordId();
        renderedCallId=callId;
        if(!draftCall.isEmpty() && !draftCall.equals(callId)){
            // The call this draft belonged to has ended: only now may the draft and keyboard go.
            if(guideText.hasFocus()){hideKeyboard(guideText);guideText.clearFocus();}
            guideText.setText("");draftCall="";
        }
        boolean available=service!=null && service.coachingAvailable();
        if(available)draftCall=callId;
        if(!draftCall.isEmpty() && !TextUtils.equals(guideText.getText(),service.guideDraft())){
            guideText.setText(service.guideDraft());caretToEnd(guideText);
        }
        String words=service==null?"":service.captions();

        // One in-call surface at a time: while the overlay is up, the home card steps aside.
        boolean showCall=!CallOverlay.showing() && (ringing || running || !phase.isEmpty() || !draftCall.isEmpty() || !words.isEmpty());
        callCard.setVisibility(showCall?View.VISIBLE:View.GONE);
        if(showCall){
            String state=ringing && !running?"ring":running?(available?"talk":"connect"):live?"live":"ended";
            if(!state.equals(callState)){
                callState=state;
                switch(state){
                    case "ring" -> restyle(callBadge,"Llamando",INK,BRAND);
                    case "talk" -> restyle(callBadge,"Filtrando",INK,BRAND);
                    case "connect","live" -> restyle(callBadge,"En llamada",INK,BRAND);
                    default -> restyle(callBadge,"Última llamada",INK,FOG);
                }
            }
            callText.setText(phase.isEmpty()?"En llamada":phase);
        }
        ringRow.setVisibility(ringing && !running?View.VISIBLE:View.GONE);
        boolean coachingVisible=!draftCall.isEmpty() && service!=null && !service.ownerDecides();
        coaching.setVisibility(coachingVisible?View.VISIBLE:View.GONE);
        boolean micEnabled=service!=null && service.micToggleAvailable();
        boolean micVisible=service!=null && service.micVisible();
        mic.setVisibility(micVisible?View.VISIBLE:View.GONE);
        take.setVisibility(running?View.VISIBLE:View.GONE);
        actionRow.setVisibility(running?View.VISIBLE:View.GONE);
        boolean waiting=service!=null && service.guidePending();
        mic.setEnabled(micEnabled);sendGuide.setEnabled(available && !waiting);
        sendGuide.setText(waiting?"Enviando":"Enviar");
        if(micVisible){
            boolean open=!service.isMicMuted();
            if(micOpen==null || micOpen!=open){
                micOpen=open;
                mic.setText(open?CallOverlay.MIC_ON:CallOverlay.MIC_OFF);
                paint(mic,open?Tone.WARN_SOLID:Tone.LIGHT);
            }
        }else micOpen=null;
        showCaptions(words,running);

        String currentHistory=phase+"|"+PhoneService.lastStatus+"|"+Records.get(this).summaryRevision;
        if(!currentHistory.equals(historyKey)){historyKey=currentHistory;listHistory();}
        drawing=false;
        // The last step needs nothing from the owner, so it starts by itself, once.
        if(resumed && !speechTried && !ai && !voice && permitted && lineReady && !live && !checkingSpeech())
            LineAccess.main.post(()->{if(resumed && !speechTried && !isFinishing())tryVoice();});
    }

    private void heroAction(String title,Runnable action){hero.setText(title);hero.setOnClickListener(v->action.run());}
    private void showCaptions(String words,boolean running){
        if(words.equals(captionsShown))return;
        captionsShown=words;
        boolean follow=captionScroll.atBottom(dp(32));
        night.showTurns(captionBox,turns(words),getResources().getDisplayMetrics().widthPixels-dp(80),16,true);
        captionScroll.setVisibility(words.isEmpty()?View.GONE:View.VISIBLE);
        captionsEmpty.setVisibility(words.isEmpty() && running?View.VISIBLE:View.GONE);
        if(follow)captionScroll.toBottom();
    }

    private String version(){
        NewVersion.Release latest=NewVersion.offered(this);
        return "Llama llama "+NewVersion.installed(this)+(latest==null?"":" (ya salió la "+latest.name()+")");
    }
    private void listHistory(){
        history.removeAllViews();
        var entries=Records.get(this).recent();
        if(entries.isEmpty()){
            TextView t=text("Todavía nadie. Aquí quedará anotado quién llamó y para qué.",17,MUTED,false);
            t.setPadding(0,dp(14),0,dp(8));history.addView(t,wide());
            return;
        }
        for(Records.Recent e:entries){
            rule(history,history.getChildCount()==0?18:0,0);
            LinearLayout item=column();
            item.setBackground(pressable(round(CARD,0,0),0,0x2229ABE2));item.setPadding(0,dp(18),0,dp(20));
            history.addView(item,wide());
            LinearLayout first=row(item);
            TextView number=ui.title(e.displayNumber(),17,INK,0);number.setAccessibilityHeading(false);
            number.setSingleLine(true);number.setEllipsize(TextUtils.TruncateAt.END);
            first.addView(number,weight(1));gap(first,8);
            first.addView(text(stamp(e.started()),15,MUTED,false));
            TextView summary=text(e.summary(),17,BODY,false);summary.setMaxLines(3);summary.setEllipsize(TextUtils.TruncateAt.END);
            summary.setPadding(0,dp(9),0,0);item.addView(summary,wide());
            if(!e.category().isBlank() || e.callback() || e.farewell()){
                LinearLayout marks=row(item);marks.setPadding(0,dp(10),0,0);
                if(!e.category().isBlank()){int[] colors=categoryColors(e.category());badge(marks,e.category(),colors[0],colors[1]);gap(marks,8);}
                if(e.callback()){badge(marks,"Pide que le llames",INK,AMBER);gap(marks,8);}
                if(e.farewell())badge(marks,PhoneService.FAREWELL,Color.WHITE,INK);
            }
            item.setOnClickListener(v->startActivity(new Intent(this,RecordActivity.class).putExtra("id",e.id())));
        }
    }

    static String stamp(long time){
        Calendar now=Calendar.getInstance(),then=Calendar.getInstance();then.setTimeInMillis(time);
        Date date=new Date(time);
        if(now.get(Calendar.YEAR)==then.get(Calendar.YEAR)){
            int days=now.get(Calendar.DAY_OF_YEAR)-then.get(Calendar.DAY_OF_YEAR);
            if(days==0)return new SimpleDateFormat("HH:mm",Locale.getDefault()).format(date);
            if(days==1)return "Ayer "+new SimpleDateFormat("HH:mm",Locale.getDefault()).format(date);
            return new SimpleDateFormat("d MMM HH:mm",Locale.getDefault()).format(date);
        }
        return new SimpleDateFormat("d/M/yyyy",Locale.getDefault()).format(date);
    }
}
