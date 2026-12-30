package local.filtro.llamadas;

import static local.filtro.llamadas.Screen.*;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.content.ComponentCallbacks;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.widget.ScrollView;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/**
 * Two-stage in-call overlay. HyperOS brings the system in-call UI to the front for every SIM call,
 * which hides {@link MainActivity}; this {@code TYPE_APPLICATION_OVERLAY} window floats on top of it
 * and exists only while a real call rings or is being handled.
 * <ol>
 *   <li>Ringing: number bar, "Filtrar llamada", "Rechazar" and "Contestar yo".</li>
 *   <li>Filtering: what the caller says as text, "Rechazar" and "Contestar yo". With the optional AI,
 *       also a text box to tell it what to say and the microphone toggle.</li>
 * </ol>
 *
 * <p>The window is non-focusable by default so the system phone keeps the back and volume keys. It
 * becomes focusable only while the guide field is being typed into, and gives focus back on send,
 * collapse, an outside tap, back, keyboard dismissal or when the call ends.
 *
 * <p>All entry points run on the main thread; the class never holds or casts to an Activity.
 */
final class CallOverlay implements ComponentCallbacks {
    static final String MIC_OFF="Tu micrófono está apagado",MIC_ON="Tu micrófono está encendido";

    // ---- process-wide state ------------------------------------------------------------------
    private static CallOverlay shown;
    private static boolean collapsed;

    static boolean allowed(Context context){return Settings.canDrawOverlays(context);}
    /** True while the formal call overlay is on screen; the home call card then steps aside. */
    static boolean showing(){return shown!=null && shown.added;}

    /** A real call reached the service: start expanded. */
    static void newCall(Context context){
        boolean was=showing();
        endFarewell();collapsed=false;hide();
        refresh(context);
        if(was && !showing())LineAccess.main.post(LineAccess::refresh);
    }
    /** The InCallService is going away: tear the overlay down completely. */
    static void serviceGone(Context context){
        boolean was=showing();
        collapsed=false;hide();
        if(was)LineAccess.main.post(LineAccess::refresh);
    }

    /** Single source of truth for whether the overlay is on screen, and what it shows. */
    static void refresh(Context context){
        if(Looper.myLooper()!=Looper.getMainLooper()){
            Context app=context.getApplicationContext();
            LineAccess.main.post(()->refresh(app));return;
        }
        boolean was=showing();
        sync(context);
        // Lets the home screen hide (or bring back) its own call card in step with the overlay.
        if(was!=showing())LineAccess.main.post(LineAccess::refresh);
    }
    private static void sync(Context context){
        if(parting!=null){hide();return;}
        PhoneService service=PhoneService.current;
        if(service==null || service.activeRecordId().isEmpty()){hide();return;}
        String id=service.activeRecordId();
        boolean ringing=service.ringing(),running=service.running();
        if(!shouldShow(allowed(context),(ringing || running) && service.wantsCard())){hide();return;}
        boolean ring=splitStage(ringing,running);
        if(shown!=null && !shown.callId.equals(id))hide();
        if(shown==null){
            Context app=context.getApplicationContext();
            Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(display==null)return;
            Context window=app.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
            CallOverlay overlay=new CallOverlay(new ContextThemeWrapper(window,R.style.AppTheme),id,service.config);
            overlay.prepareWindow();
            overlay.render(service,ring);overlay.measurePosition();overlay.attach();
        }else shown.render(service,ring);
    }
    // ---- farewell ----------------------------------------------------------------------------
    static final int FAREWELL_MS=6000;
    private static View parting;
    private static WindowManager partingWindow;
    private static Context partingContext;
    /** Only runs once the time is up: a call that would not end then gets its buttons back. */
    private static final Runnable farewellOver=()->{
        Context context=partingContext;endFarewell();
        if(context!=null)refresh(context);
    };
    /** After a stranger is turned down, by the owner or by the filter: a short word for the owner alone. The caller never hears it. A tap closes it. */
    static void farewell(Context context,String why){
        endFarewell();
        if(!allowed(context))return;
        Context app=context.getApplicationContext();
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if(display==null)return;
        Context window=app.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
        CallOverlay host=new CallOverlay(new ContextThemeWrapper(window,R.style.AppTheme),"",new Config(app));
        collapsed=false;host.prepareWindow();
        View card=host.farewellCard(why);
        card.setOnClickListener(v->{LineAccess.main.removeCallbacks(farewellOver);farewellOver.run();});
        host.params.width=host.cardWidth;
        card.measure(View.MeasureSpec.makeMeasureSpec(host.cardWidth,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);
        host.params.y=clampY(host.preferredY,host.windowHeight,card.getMeasuredHeight(),host.dp(36),host.dp(96));
        try{host.wm.addView(card,host.params);}
        catch(RuntimeException e){android.util.Log.w("ReceptionistOverlay","farewell unavailable",e);return;}
        parting=card;partingWindow=host.wm;partingContext=app;
        LineAccess.main.postDelayed(farewellOver,FAREWELL_MS);
    }
    private static void endFarewell(){
        LineAccess.main.removeCallbacks(farewellOver);
        View card=parting;WindowManager from=partingWindow;
        parting=null;partingWindow=null;partingContext=null;
        if(card!=null)try{from.removeView(card);}catch(IllegalArgumentException ignored){ /* Already gone. */ }
    }
    private View farewellCard(String why){
        FrameLayout box=new FrameLayout(ctx);box.setForceDarkAllowed(false);
        box.setBackground(ui.round(INK,24,0));box.setClipToOutline(true);
        android.widget.ImageView owl=new android.widget.ImageView(ctx);
        owl.setImageResource(R.drawable.buho);owl.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
        // On brand blue: the owl's own body is ink.
        FrameLayout nest=new FrameLayout(ctx);nest.setBackgroundColor(BRAND);
        FrameLayout.LayoutParams ol=new FrameLayout.LayoutParams(dp(118),dp(165),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        nest.addView(owl,ol);nest.setClipChildren(true);
        box.addView(nest,new FrameLayout.LayoutParams(dp(128),-1,Gravity.END));
        LinearLayout words=ui.column();words.setGravity(Gravity.CENTER_VERTICAL);
        words.setPadding(dp(24),dp(28),dp(136),dp(28));words.setMinimumHeight(dp(176));
        words.addView(ui.title("Llama\n*maste*",36,Color.WHITE,BRAND),wide());
        TextView note=ui.text(why,16,FOG,false);note.setPadding(0,dp(12),0,0);words.addView(note,wide());
        box.addView(words,new FrameLayout.LayoutParams(-1,-2));
        return box;
    }

    /** Only a real ringing or handled call, and only with the overlay permission: never otherwise. */
    static boolean shouldShow(boolean permitted,boolean call){return permitted && call;}
    static boolean acceptsCallAction(boolean current,boolean attached,String boundId,String activeId){
        return current && attached && !boundId.isEmpty() && boundId.equals(activeId);
    }
    /** Stage one (split buttons only) while ringing and not yet handled; stage two once handled. */
    static boolean splitStage(boolean ringing,boolean running){return ringing && !running;}
    /** Default card top: the middle third of the screen, below the HyperOS incoming-call banner. */
    static int defaultOverlayY(int windowHeight,int minMidPx){return Math.max(minMidPx,Math.round(windowHeight*0.34f));}
    private PhoneService boundService(){
        PhoneService service=PhoneService.current;
        return service!=null && acceptsCallAction(shown==this,added,callId,service.activeRecordId())?service:null;
    }
    private boolean currentWindow(){return shown==this && added;}
    private static void hide(){
        CallOverlay overlay=shown;
        shown=null;
        if(overlay!=null)overlay.detach();
    }

    // ---- window ------------------------------------------------------------------------------
    private final Context app,ctx,window;
    private final String callId;
    /** Ink while the filter talks to the caller; the ringing card is brand blue. */
    private final Ui ui;
    private final WindowManager wm;
    private final Config config;
    private final WindowManager.LayoutParams params=new WindowManager.LayoutParams();
    private final int shadow;
    private int touchSlop;
    private int cardWidth,windowWidth,windowHeight,preferredY;
    private ScrollView viewport;
    private boolean added,inputFocused,imeShown,drawing,ringingStage=true;
    private OnBackInvokedDispatcher backDispatcher;
    private final OnBackInvokedCallback back=this::releaseInput;
    private final Runnable dismissInput=this::releaseInput;
    private final Runnable requestIme=this::showKeyboard;
    private final Runnable warmTalk=()->{if(currentWindow())ensureTalkBuilt();};

    private Root root;
    private LinearLayout card,split,talk,coaching,actionRow,captionBox;
    private View handle;
    private Button fold;
    private TextView capsule,badge,number,phaseText,empty;
    private Button filterCall,rejectCall,answerSelf,mic,take,rejectLive,send;
    private CaptionScroll captionScroll;
    private EditText guideText;
    private String state="",captionsShown,draftCall="";
    private Boolean micOpen;

    /** Root container: catches back and outside taps while the guide field owns input focus. */
    private final class Root extends FrameLayout {
        Root(Context c){super(c);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int topGuard=ringingStage?dp(215):dp(36);
            int bottomGuard=ringingStage?dp(24):bottomReserve();
            int limit=Math.max(1,windowHeight-topGuard-bottomGuard);
            if(MeasureSpec.getMode(heightSpec)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(heightSpec));
            super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
        }
        @Override public boolean dispatchKeyEvent(KeyEvent event){
            if(event.getKeyCode()==KeyEvent.KEYCODE_BACK && inputFocused){
                if(event.getAction()==KeyEvent.ACTION_UP)releaseInput();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent event){
            if(event.getActionMasked()==MotionEvent.ACTION_OUTSIDE){
                releaseInput();return true;
            }
            return super.dispatchTouchEvent(event);
        }
        @Override public void onWindowFocusChanged(boolean hasFocus){
            super.onWindowFocusChanged(hasFocus);
            if(hasFocus)focusAndPostKeyboard();
        }
    }

    /** Vertical drag with touch-slop click detection; the release position is remembered. */
    private final class Drag implements View.OnTouchListener {
        private float downY;
        private int startY,originalPreference;
        private boolean dragging;
        @Override public boolean onTouch(View v,MotionEvent e){
            if(!currentWindow())return false;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                v.getParent().requestDisallowInterceptTouchEvent(true);
                downY=e.getRawY();startY=params.y;originalPreference=preferredY;dragging=false;return true;
            }
            if(action==MotionEvent.ACTION_MOVE){
                float dy=e.getRawY()-downY;
                if(!dragging && Math.abs(dy)>touchSlop)dragging=true;
                if(dragging){preferredY=startY+Math.round(dy);positionAfterLayout();}
                return true;
            }
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                if(dragging && action==MotionEvent.ACTION_UP){
                    preferredY=params.y;config.saveOverlayY(preferredY);
                }else if(dragging){preferredY=originalPreference;positionAfterLayout();}
                else if(action==MotionEvent.ACTION_UP)v.performClick();
                dragging=false;return true;
            }
            return false;
        }
    }

    CallOverlay(ContextThemeWrapper theme,String callId,Config serviceConfig){
        window=theme.getBaseContext();this.callId=callId;
        app=window.getApplicationContext();ctx=theme;ui=new Ui(ctx,true);
        wm=(WindowManager)window.getSystemService(Context.WINDOW_SERVICE);
        config=serviceConfig!=null?serviceConfig:new Config(app);
        shadow=dp(8);
        build();
    }
    private void prepareWindow(){
        touchSlop=ViewConfiguration.get(ctx).getScaledTouchSlop();
        params.type=WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.format=PixelFormat.TRANSLUCENT;
        params.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        params.flags=flags();
        params.height=WindowManager.LayoutParams.WRAP_CONTENT;
        params.setTitle("Llama llama");
        shape();
        // Mid-screen by default: clear of the HyperOS incoming-call banner (top ~210dp) and, via
        // clampY, of the speaker / hang-up keys at the bottom.
        preferredY=config.overlayY(defaultOverlayY(windowHeight,dp(220)));
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->positionAfterLayout());
    }

    private int dp(float value){return ui.dp(value);}
    static int clampY(int y,int windowHeight,int viewHeight,int top,int bottom){
        int max=Math.max(0,windowHeight-viewHeight-bottom);
        return Math.min(max,Math.max(top,y));
    }
    static int topFloor(boolean ringing,int ringTopPx,int normalTopPx){
        return ringing?ringTopPx:normalTopPx;
    }
    static int clampRingingY(int y,int windowHeight,int viewHeight,int ringTopPx,int bottomPx){
        int hardTop=Math.min(ringTopPx,Math.max(0,windowHeight-viewHeight));
        return Math.max(hardTop,clampY(y,windowHeight,viewHeight,ringTopPx,bottomPx));
    }
    private int bottomReserve(){return dp(collapsed?96:156);}
    private int clamped(int y,int height){
        if(ringingStage)return clampRingingY(y,windowHeight,height,dp(215),bottomReserve());
        return clampY(y,windowHeight,height,dp(36),bottomReserve());
    }
    private void measurePosition(){
        int width=collapsed?windowWidth:params.width;
        int mode=collapsed?View.MeasureSpec.AT_MOST:View.MeasureSpec.EXACTLY;
        root.measure(View.MeasureSpec.makeMeasureSpec(width,mode),View.MeasureSpec.UNSPECIFIED);
        params.y=clamped(preferredY,root.getMeasuredHeight());
    }
    private void positionAfterLayout(){
        if(!currentWindow())return;
        int y=clamped(preferredY,root.getHeight());
        if(y!=params.y){params.y=y;update();}
    }

    @SuppressWarnings("deprecation") // Lock-screen visibility remains subject to system policy.
    private int flags(){
        int base=WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                |WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                |WindowManager.LayoutParams.FLAG_SECURE;
        return inputFocused?base|WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                :base|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    }

    /** Expanded card centred horizontally (mid-screen by default), or a side capsule; both share the remembered y. */
    private void shape(){
        var metrics=wm.getCurrentWindowMetrics();
        Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(params.getFitInsetsTypes());
        windowWidth=Math.max(1,metrics.getBounds().width()-bars.left-bars.right);
        windowHeight=Math.max(1,metrics.getBounds().height()-bars.top-bars.bottom);
        cardWidth=Math.max(1,Math.min(windowWidth-dp(24),dp(400)));
        if(collapsed){
            params.gravity=Gravity.TOP|Gravity.END;params.x=dp(12);
            params.width=WindowManager.LayoutParams.WRAP_CONTENT;
        }else{
            params.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;params.x=0;
            params.width=cardWidth+2*shadow; // Transparent margin so the card's shadow is not clipped.
        }
    }
    @Override public void onConfigurationChanged(Configuration config){
        if(currentWindow())resize();
    }
    @Override public void onLowMemory(){}
    private void resize(){
        shape();captionsShown=null;render();
        root.requestLayout();measurePosition();update();
    }

    void attach(){
        try{wm.addView(root,params);}
        catch(RuntimeException e){ // BadTokenException / SecurityException when the permission was revoked.
            android.util.Log.w("ReceptionistOverlay","overlay unavailable",e);return;
        }
        added=true;shown=this;window.registerComponentCallbacks(this);
        if(talk==null)LineAccess.main.post(warmTalk);
    }
    private void detach(){
        if(!added)return;
        added=false;
        window.unregisterComponentCallbacks(this);
        LineAccess.main.removeCallbacks(warmTalk);
        root.removeCallbacks(dismissInput);
        if(guideText!=null)guideText.removeCallbacks(requestIme);
        unregisterBack();
        if(inputFocused && guideText!=null){
            inputFocused=false;imeShown=false;
            if(root.isAttachedToWindow())hideKeyboard(guideText);
            guideText.clearFocus();
        }
        try{wm.removeView(root);}catch(IllegalArgumentException ignored){ /* Already gone. */ }
    }
    private boolean update(){
        if(!added || root==null)return false;
        try{wm.updateViewLayout(root,params);return true;}
        catch(IllegalArgumentException e){
            if(shown==this){shown=null;LineAccess.main.post(LineAccess::refresh);}
            detach();return false;
        }
    }

    // ---- input focus -------------------------------------------------------------------------
    /** Makes the window focusable on demand so the guide field can receive the soft keyboard. */
    private void activateInput(){
        if(guideText==null || !currentWindow() || !root.isAttachedToWindow())return;
        if(!inputFocused){
            inputFocused=true;params.flags=flags();
            if(!update()){inputFocused=false;params.flags=flags();return;}
            registerBack();
        }
        focusAndPostKeyboard();
    }
    private void focusAndPostKeyboard(){
        if(guideText==null || !currentWindow() || !inputFocused || !root.hasWindowFocus())return;
        guideText.requestFocus();
        guideText.removeCallbacks(requestIme);guideText.post(requestIme);
    }
    private void showKeyboard(){
        if(guideText==null || !currentWindow() || !inputFocused || !root.hasWindowFocus())return;
        InputMethodManager imm=ctx.getSystemService(InputMethodManager.class);
        if(imm!=null)imm.showSoftInput(guideText,InputMethodManager.SHOW_IMPLICIT);
    }
    /** Hides the keyboard and restores FLAG_NOT_FOCUSABLE so back / volume go to the system phone again. */
    private void releaseInput(){
        if(!inputFocused || guideText==null)return;
        root.removeCallbacks(dismissInput);guideText.removeCallbacks(requestIme);
        inputFocused=false;imeShown=false;
        unregisterBack();
        if(root.isAttachedToWindow())hideKeyboard(guideText);
        guideText.clearFocus();
        params.flags=flags();update();
    }
    private void registerBack(){
        if(backDispatcher!=null || root==null)return;
        OnBackInvokedDispatcher dispatcher=root.findOnBackInvokedDispatcher();
        if(dispatcher==null)return;
        try{dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,back);backDispatcher=dispatcher;}
        catch(RuntimeException ignored){ /* Legacy KEYCODE_BACK dispatch still releases focus. */ }
    }
    private void unregisterBack(){
        OnBackInvokedDispatcher dispatcher=backDispatcher;
        backDispatcher=null;
        if(dispatcher!=null)try{dispatcher.unregisterOnBackInvokedCallback(back);}catch(RuntimeException ignored){}
    }

    // ---- views -------------------------------------------------------------------------------
    private void build(){
        root=new Root(ctx);root.setForceDarkAllowed(false);
        root.setClipChildren(false);root.setClipToPadding(false);root.setPadding(shadow,shadow,shadow,shadow);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            // Keyboard dismissed by the system (gesture / IME back): hand focus back to the phone UI.
            boolean ime=insets.isVisible(WindowInsets.Type.ime());
            if(imeShown && !ime && inputFocused)v.post(dismissInput);
            imeShown=ime;
            return insets;
        });

        card=ui.column();card.setElevation(dp(10));card.setPadding(dp(20),dp(8),dp(20),dp(20));
        viewport=new ScrollView(ctx);viewport.setVerticalScrollBarEnabled(false);
        viewport.setClipChildren(false);viewport.setClipToPadding(false);
        viewport.addView(card,new FrameLayout.LayoutParams(-1,-2));
        root.addView(viewport,new FrameLayout.LayoutParams(-1,-2));

        LinearLayout bar=ui.column();bar.setOnTouchListener(new Drag());
        card.addView(bar,wide());
        handle=new View(ctx);
        LinearLayout.LayoutParams hl=new LinearLayout.LayoutParams(dp(36),dp(4));
        hl.gravity=Gravity.CENTER_HORIZONTAL;hl.topMargin=dp(2);hl.bottomMargin=dp(8);bar.addView(handle,hl);
        LinearLayout title=ui.row();bar.addView(title,wide());
        badge=ui.badge("",INK,BRAND);title.addView(badge,new LinearLayout.LayoutParams(-2,-2));
        title.addView(new View(ctx),new LinearLayout.LayoutParams(0,1,1));
        fold=ui.small("Ocultar",Tone.GHOST,this::collapse);fold.setTextSize(16);fold.setPadding(dp(12),dp(6),0,dp(6));
        fold.setPaintFlags(fold.getPaintFlags()|android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        title.addView(fold,new LinearLayout.LayoutParams(-2,-2));
        number=ui.title("",25,INK,0);number.setSingleLine(true);number.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl=wide();nl.topMargin=dp(4);bar.addView(number,nl);
        phaseText=ui.text("",16.5f,INK,false);phaseText.setPadding(0,dp(8),0,dp(2));phaseText.setMaxLines(2);
        phaseText.setEllipsize(TextUtils.TruncateAt.END);bar.addView(phaseText,wide());

        // Stage one: while it rings, a full-width filter button on top, and left-reject / right-answer below.
        split=ui.column();
        LinearLayout.LayoutParams pl=wide();pl.topMargin=dp(16);card.addView(split,pl);
        filterCall=big(ui.button("Filtrar llamada",Tone.PRIMARY,()->{PhoneService s=boundService();if(s!=null)s.action("answer",callId);}));
        split.addView(filterCall,wide());
        LinearLayout bottomRow=ui.row();
        LinearLayout.LayoutParams brl=wide();brl.topMargin=dp(10);split.addView(bottomRow,brl);
        rejectCall=subBig(ui.button("Rechazar",Tone.DANGER_LIGHT,()->{PhoneService s=boundService();if(s!=null)s.action("reject",callId);}));
        bottomRow.addView(rejectCall,new LinearLayout.LayoutParams(0,-2,1));
        answerSelf=subBig(ui.button("Contestar yo",Tone.GO_LIGHT,()->{PhoneService s=boundService();if(s!=null)s.action("self",callId);}));
        LinearLayout.LayoutParams ol=new LinearLayout.LayoutParams(0,-2,1);ol.leftMargin=dp(10);bottomRow.addView(answerSelf,ol);ui.stackIfLarge(bottomRow);

        capsule=ui.text("",16,Color.WHITE,true);capsule.setSingleLine(true);capsule.setGravity(Gravity.CENTER);
        capsule.setPadding(dp(14),dp(10),dp(14),dp(10));capsule.setElevation(dp(8));capsule.setMinHeight(dp(44));
        capsule.setOnTouchListener(new Drag());capsule.setOnClickListener(v->expand());
        capsule.setContentDescription("Mostrar la llamada");
        root.addView(capsule,new FrameLayout.LayoutParams(-2,-2));
    }
    private void ensureTalkBuilt(){
        // Stage two: the full console, shown only once the receptionist handles the call.
        if(talk!=null)return;
        talk=ui.column();talk.setVisibility(View.GONE);card.addView(talk,wide());
        captionScroll=new CaptionScroll(ctx,dp(244));captionScroll.setVerticalFadingEdgeEnabled(true);captionScroll.setFadingEdgeLength(dp(28));captionScroll.setVerticalScrollBarEnabled(false);
        captionScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);captionScroll.setNestedScrollingEnabled(true);
        captionBox=ui.column();captionBox.setPadding(0,0,0,dp(4));
        captionScroll.addView(captionBox,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams sl=wide();sl.topMargin=dp(4);talk.addView(captionScroll,sl);
        empty=ui.text("Aquí verás lo que diga la persona…",16,FOG,false);
        LinearLayout.LayoutParams el=wide();el.topMargin=dp(10);talk.addView(empty,el);

        coaching=ui.column();
        LinearLayout.LayoutParams gl=wide();gl.topMargin=dp(10);talk.addView(coaching,gl);
        LinearLayout sendRow=ui.row();
        coaching.addView(sendRow,wide());
        guideText=ui.input("Escribe qué quieres que diga la IA…","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        guideText.setMaxLines(3);guideText.setTextSize(16.5f);guideText.setMinHeight(dp(56));
        guideText.setPadding(dp(12),dp(10),dp(12),dp(10));
        // FLAG_NOT_FOCUSABLE windows never hand an EditText the IME on their own: switch modes on touch.
        guideText.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN)activateInput();
            return false;
        });
        guideText.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                PhoneService service=boundService();
                if(!drawing && service!=null && !draftCall.isEmpty())
                    service.editGuide(s.toString());
            }
            public void afterTextChanged(Editable s){}
        });
        sendRow.addView(guideText,weight(1));
        send=ui.button("Enviar",Tone.BLUE_SOLID,this::send);send.setPadding(dp(16),dp(8),dp(16),dp(8));
        LinearLayout.LayoutParams bl=new LinearLayout.LayoutParams(-2,-2);bl.leftMargin=dp(8);sendRow.addView(send,bl);

        mic=ui.button(MIC_OFF,Tone.LIGHT,this::toggleMic);mic.setTextSize(15.5f);mic.setMaxLines(2);
        LinearLayout.LayoutParams ml=wide();ml.topMargin=dp(10);talk.addView(mic,ml);
        actionRow=ui.row();LinearLayout.LayoutParams al=wide();al.topMargin=dp(12);talk.addView(actionRow,al);
        rejectLive=subBig(ui.button("Rechazar",Tone.DANGER_SOLID,()->{PhoneService s=boundService();if(s!=null)s.action("reject",callId);}));
        actionRow.addView(rejectLive,new LinearLayout.LayoutParams(0,-2,1));
        take=subBig(ui.button("Contestar yo",Tone.GO,this::take));
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(0,-2,1);tl.leftMargin=dp(10);actionRow.addView(take,tl);ui.stackIfLarge(actionRow);
    }
    /** Stage-one hero button: 54dp tall, large single-line text, easy to hit while the phone rings. */
    private Button big(Button b){
        b.setMinHeight(dp(56));b.setMinimumHeight(dp(56));b.setTextSize(18);b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);b.setPadding(dp(12),dp(10),dp(12),dp(10));
        return b;
    }
    private Button subBig(Button b){
        b.setMinHeight(dp(56));b.setMinimumHeight(dp(56));b.setTextSize(17);b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);b.setPadding(dp(8),dp(9),dp(8),dp(9));
        return b;
    }
    // ---- actions -----------------------------------------------------------------------------
    private void collapse(){
        if(!currentWindow())return;
        releaseInput();
        if(currentWindow()){collapsed=true;resize();}
    }
    private void expand(){if(currentWindow()){collapsed=false;resize();}}
    private void send(){
        if(!currentWindow())return;
        String words=guideText.getText().toString();
        if(words.isBlank()){activateInput();return;}
        PhoneService service=boundService();
        if(service==null)return;
        if(!service.guide(words)){toast(service.guideFailure());return;}
        releaseInput(); // Accepted for delivery; the draft itself is kept until the engine confirms it.
    }
    private void toggleMic(){
        if(!currentWindow())return;
        PhoneService service=boundService();
        if(service!=null)service.toggleMicMute();
    }
    private void take(){
        if(!currentWindow())return;
        PhoneService service=boundService();
        if(service!=null)service.action("take",callId);
    }
    private void toast(String message){Toast.makeText(app,message,Toast.LENGTH_LONG).show();}

    // ---- rendering ---------------------------------------------------------------------------
    private void render(){
        PhoneService service=PhoneService.current;
        if(service!=null)render(service,splitStage(service.ringing(),service.running()));
    }
    void render(PhoneService service,boolean ring){
        ringingStage=ring;
        boolean available=!ring && service.coachingAvailable();
        drawing=true;
        try{
            String callId=service.activeRecordId();
            String next=ring?"ring":available?"talk":"connect";
            if(!next.equals(state)){
                state=next;
                ui.restyle(badge,ring?"Llamando":"Filtrando",ring?Color.WHITE:INK,ring?INK:BRAND);
                int words=ring?INK:Color.WHITE;
                number.setTextColor(words);phaseText.setTextColor(ring?INK:FOG);fold.setTextColor(words);
                handle.setBackground(ui.round(ring?INK:FOG,2,0));
                card.setBackground(ui.round(ring?BRAND:INK,24,0));
                capsule.setTextColor(words);
                capsule.setBackground(ui.pressable(ui.round(ring?BRAND:INK,999,0),999,0x33FFFFFF));
            }
            number.setText(service.callerNumber());
            String phase=service.status();
            phaseText.setText(phase.isEmpty()?(ring?"Llamada entrante":"En llamada"):phase);

            viewport.setVisibility(collapsed?View.GONE:View.VISIBLE);
            capsule.setVisibility(collapsed?View.VISIBLE:View.GONE);
            capsule.setText(ring?"Llamando · Mostrar":"Filtrando · Mostrar");
            // Stage one shows the split buttons only; stage two expands the full console.
            split.setVisibility(ring?View.VISIBLE:View.GONE);
            if(ring){
                if(talk!=null)talk.setVisibility(View.GONE);
                return;
            }
            ensureTalkBuilt();
            talk.setVisibility(service.running()?View.VISIBLE:View.GONE);
            if(!draftCall.isEmpty() && !draftCall.equals(callId)){
                // The call this draft belonged to has ended.
                releaseInput();guideText.setText("");draftCall="";
            }
            if(available)draftCall=callId;
            if(!draftCall.isEmpty() && !TextUtils.equals(guideText.getText(),service.guideDraft())){
                guideText.setText(service.guideDraft());caretToEnd(guideText);
            }

            boolean coachingVisible=!draftCall.isEmpty() && !service.ownerDecides();
            coaching.setVisibility(coachingVisible?View.VISIBLE:View.GONE);
            boolean micEnabled=service.micToggleAvailable();
            boolean micVisible=service.micVisible();
            mic.setVisibility(micVisible?View.VISIBLE:View.GONE);
            boolean waiting=service.guidePending();
            boolean sendable=available && !waiting;
            send.setEnabled(sendable);
            send.setText(waiting?"Enviando":"Enviar");
            mic.setEnabled(micEnabled);
            if(micVisible){
                boolean open=!service.isMicMuted();
                if(micOpen==null || micOpen!=open){
                    micOpen=open;
                    mic.setText(open?MIC_ON:MIC_OFF);
                    ui.paint(mic,open?Tone.WARN_SOLID:Tone.LIGHT);
                }
            }else micOpen=null;

            showCaptions(service.captions());
        }finally{drawing=false;}
    }

    private void showCaptions(String words){
        empty.setVisibility(words.isEmpty()?View.VISIBLE:View.GONE);
        captionScroll.setVisibility(words.isEmpty()?View.GONE:View.VISIBLE);
        if(words.equals(captionsShown))return;
        captionsShown=words;
        boolean follow=captionScroll.atBottom(dp(28));
        ui.showTurns(captionBox,turns(words),cardWidth-dp(72),15.5f,false);
        // scrollTo, never fullScroll: following new words must not steal focus from the guide field.
        if(follow)captionScroll.toBottom();
    }
}
