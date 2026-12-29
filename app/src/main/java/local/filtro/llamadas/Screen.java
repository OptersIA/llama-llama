package local.filtro.llamadas;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Base screen and design system for 0.5.0. Every colour used by a view created here is explicit,
 * so text, hints, switches and dialogs stay readable whether the phone is in light or night mode.
 */
class Screen extends Activity {
    /** The Opters palette: ink, white and the owl's electric blue. */
    static final int BRAND=0xFF29ABE2, SKY_LIGHT=0xFF5CC3EE;
    static final int PAGE=0xFFFFFFFF, CARD=0xFFFFFFFF, LINE=0xFFDDE3E7, FIELD=0xFFFFFFFF, FIELD_LINE=0xFF7D8B94;
    static final int INK=0xFF14181D, BODY=0xFF2D3A42, MUTED=0xFF4A545F, HINT=0xFF6B7881, FOG=0xFFB9C4CC;
    static final int BLUE=0xFF1488BD, BLUE_DARK=0xFF0E6590, BLUE_SOFT=0xFFC5E7F7, BLUE_WASH=0xFFE3F3FB;
    static final int GREEN=0xFF15803D, RED=0xFFB3261E, AMBER=0xFFF2B632, TRACK=0xFFE6EDF1;
    /** Button looks: fill, text and outline colours. {@code GO} is the solid green "Contestar yo". */
    enum Tone {
        PRIMARY(INK,Color.WHITE,0), TONAL(BLUE_WASH,INK,0), NEUTRAL(TRACK,INK,0), LIGHT(Color.WHITE,INK,0),
        OUTLINE(CARD,INK,INK), DANGER(CARD,RED,RED), DANGER_SOLID(RED,Color.WHITE,0), DANGER_LIGHT(Color.WHITE,RED,0),
        WARN_SOLID(AMBER,INK,0), GO(GREEN,Color.WHITE,0), GO_LIGHT(Color.WHITE,GREEN,0), BLUE_SOLID(BRAND,INK,0), GHOST(0x00000000,INK,0);
        final int fill,text,stroke;
        Tone(int fill,int text,int stroke){this.fill=fill;this.text=text;this.stroke=stroke;}
    }

    /**
     * Context-based design kit shared by every {@link Screen} and by {@link CallOverlay}. The overlay
     * runs in a themed application context (never an Activity), so nothing here may assume one.
     */
    static final class Ui {
        final Context c;
        /** On ink instead of on white. */
        final boolean dark;
        final Typeface regular,strong,display,accent;
        Ui(Context c){this(c,false);}
        Ui(Context c,boolean dark){
            this.c=c;this.dark=dark;
            regular=font(R.font.instrument_regular,Typeface.DEFAULT);strong=font(R.font.instrument_semibold,Typeface.DEFAULT_BOLD);
            display=font(R.font.unbounded_semibold,Typeface.DEFAULT_BOLD);accent=font(R.font.besley_italic,Typeface.SERIF);
        }
        private Typeface font(int id,Typeface fallback){
            try{return c.getResources().getFont(id);}
            catch(RuntimeException missing){return fallback;}
        }
        /** A headline in the display face; the words between asterisks take the italic accent. */
        TextView title(String value,float size,int color,int accentColor){
            TextView v=new TextView(c);v.setTextSize(size);v.setTextColor(color);v.setTypeface(display);
            v.setIncludeFontPadding(false);v.setLetterSpacing(-0.02f);v.setLineSpacing(0,0.86f);
            v.setText(marked(value,accentColor));v.setAccessibilityHeading(true);
            return v;
        }
        CharSequence marked(String value,int accentColor){
            var out=new android.text.SpannableStringBuilder();
            String[] parts=value.split("\\*",-1);
            for(int i=0;i<parts.length;i++){
                int from=out.length();out.append(parts[i]);
                if(i%2==0 || accent==null)continue;
                int flags=android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
                out.setSpan(new android.text.style.TypefaceSpan(accent),from,out.length(),flags);
                out.setSpan(new android.text.style.RelativeSizeSpan(1.1f),from,out.length(),flags);
                if(accentColor!=0)out.setSpan(new android.text.style.ForegroundColorSpan(accentColor),from,out.length(),flags);
            }
            return out;
        }
        /** Small square-cornered label. */
        TextView tag(String value,int fg,int bg){
            TextView v=text(value,13,fg,true);v.setSingleLine(true);v.setPadding(dp(7),dp(4),dp(7),dp(4));v.setBackground(round(bg,4,0));
            return v;
        }
        /** With large system text, buttons side by side would cut their words. */
        boolean largeText(){
            var setup=c.getResources().getConfiguration();
            return setup!=null && setup.fontScale>1.3f;
        }
        void stackIfLarge(LinearLayout row){
            if(!largeText())return;
            row.setOrientation(LinearLayout.VERTICAL);
            for(int i=0;i<row.getChildCount();i++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
                if(i>0)lp.topMargin=dp(10);
                row.getChildAt(i).setLayoutParams(lp);
            }
        }
        Drawable paper(int fill,int cut){return new Paper(fill,cut,dp(1));}
        int dp(float value){return Math.round(c.getResources().getDisplayMetrics().density*value);}
        LinearLayout column(){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;}
        LinearLayout row(){
            LinearLayout r=new LinearLayout(c);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
            return r;
        }

        GradientDrawable round(int fill,float radius,int stroke){
            GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(radius));
            if(stroke!=0)g.setStroke(dp(1.5f),stroke);
            return g;
        }
        Drawable pressable(Drawable content,float radius,int ripple){
            return new RippleDrawable(ColorStateList.valueOf(ripple),content,round(Color.WHITE,radius,0));
        }

        TextView text(String value,float size,int color,boolean bold){
            TextView v=new TextView(c);v.setText(value);v.setTextSize(size);v.setTextColor(color);
            v.setIncludeFontPadding(false);v.setLineSpacing(dp(3),1);v.setHighlightColor(0x6629ABE2);
            v.setLinkTextColor(BLUE);
            v.setTypeface(bold?strong:regular);
            return v;
        }

        Button button(String title,Tone tone,Runnable action){
            Button b=new Pill(c);b.setText(title);b.setAllCaps(false);b.setTextSize(17);b.setLetterSpacing(0);
            b.setTypeface(strong);
            b.setStateListAnimator(null);b.setElevation(0);b.setMinHeight(dp(54));b.setMinimumHeight(dp(54));
            b.setMinWidth(0);b.setMinimumWidth(0);b.setGravity(Gravity.CENTER);
            b.setPadding(dp(22),dp(10),dp(22),dp(10));
            paint(b,tone);
            b.setOnClickListener(v->action.run());
            return b;
        }
        void paint(Button b,Tone tone){
            int ripple=tone.text==Color.WHITE?0x40FFFFFF:(tone.text&0x00FFFFFF)|0x26000000;
            b.setBackground(pressable(round(tone.fill,999,tone.stroke),999,ripple));
            b.setTextColor(tone.text);
        }
        Button small(String title,Tone tone,Runnable action){
            Button b=button(title,tone,action);b.setTextSize(15);
            b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(16),dp(8),dp(16),dp(8));
            return b;
        }

        TextView badge(String value,int fg,int bg){
            return tag(value,fg,bg);
        }
        void restyle(TextView v,String value,int fg,int bg){v.setText(value);v.setTextColor(fg);v.setBackground(round(bg,4,0));}
        TextView chip(String value,Runnable action){
            TextView v=text(value,16,INK,false);v.setSingleLine(true);v.setGravity(Gravity.CENTER);
            v.setPadding(dp(16),dp(10),dp(16),dp(10));v.setMinHeight(dp(48));
            chip(v,false);v.setOnClickListener(x->action.run());
            return v;
        }
        void chip(TextView v,boolean selected){
            v.setSelected(selected);
            v.setTextColor(selected?Color.WHITE:INK);
            v.setTypeface(selected?strong:regular);
            v.setBackground(pressable(round(selected?INK:TRACK,8,0),8,selected?0x40FFFFFF:0x2614181D));
        }

        EditText input(String hint,String value,int type){
            EditText e=new EditText(c);e.setInputType(type);
            boolean multi=(type&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0;
            e.setSingleLine(!multi);e.setTextSize(17);e.setTypeface(regular);e.setText(value);e.setHint(hint);
            e.setTextColor(INK);e.setHintTextColor(HINT);e.setHighlightColor(0x6629ABE2);
            e.setIncludeFontPadding(false);e.setLineSpacing(dp(4),1);
            e.setPadding(dp(14),dp(13),dp(14),dp(13));e.setMinHeight(dp(56));
            if(multi)e.setGravity(Gravity.TOP|Gravity.START);
            StateListDrawable bg=new StateListDrawable();
            GradientDrawable focused=round(CARD,12,0);focused.setStroke(dp(3),BRAND);
            bg.addState(new int[]{android.R.attr.state_focused},focused);
            bg.addState(new int[]{},round(FIELD,12,FIELD_LINE));
            e.setBackground(bg);
            GradientDrawable cursor=new GradientDrawable();cursor.setColor(BLUE);cursor.setSize(dp(2),dp(20));
            e.setTextCursorDrawable(cursor);
            e.setSaveEnabled(false);
            return e;
        }

        /**
         * Renders turns into {@code box} incrementally: bubbles whose speaker and text are unchanged are
         * kept, so an in-progress text selection or the scroll position is not disturbed by updates.
         */
        void showTurns(LinearLayout box,List<Turn> turns,int maxWidth,float size,boolean selectable){
            int keep=0;
            while(keep<turns.size() && keep<box.getChildCount()){
                View child=box.getChildAt(keep);
                if(!(child.getTag() instanceof String role) || !role.equals(turns.get(keep).role()))break;
                keep++;
            }
            while(box.getChildCount()>keep)box.removeViewAt(box.getChildCount()-1);
            for(int i=0;i<turns.size();i++){
                Turn turn=turns.get(i);
                if(i<keep){
                    TextView words=(TextView)box.getChildAt(i).findViewWithTag("words");
                    if(!words.getText().toString().equals(turn.words()))words.setText(turn.words());
                    // A reused bubble follows the current width too (rotation, collapse / expand).
                    if(hasMaxWidth(turn.role()) && words.getMaxWidth()!=maxWidth)words.setMaxWidth(maxWidth);
                }else box.addView(bubble(turn,maxWidth,size,selectable));
            }
        }
        /** Caller and receptionist bubbles are width-capped; guidance and plain lines span the row. */
        static boolean hasMaxWidth(String role){return VoiceEngine.AGENT.equals(role) || VoiceEngine.CALLER.equals(role);}
        /** The caller's words are the paper on the table; what the filter says stays in the background. */
        private View bubble(Turn turn,int maxWidth,float size,boolean selectable){
            LinearLayout holder=column();holder.setTag(turn.role());
            boolean caller=VoiceEngine.CALLER.equals(turn.role()),owner=VoiceEngine.OWNER.equals(turn.role());
            TextView words=text(turn.words(),caller?size+3:size,caller || owner?INK:dark?FOG:MUTED,false);
            words.setTag("words");words.setTextIsSelectable(selectable);words.setPadding(0,dp(6),0,0);
            if(hasMaxWidth(turn.role()))words.setMaxWidth(maxWidth);
            LinearLayout bubble=column();
            if(!turn.role().isEmpty()){
                TextView who=text(turn.role(),13.5f,caller?BLUE_DARK:owner?INK:dark?FOG:MUTED,true);
                bubble.addView(who,new LinearLayout.LayoutParams(-2,-2));
            }
            if(caller || owner){
                bubble.setBackground(paper(owner?BRAND:dark?Color.WHITE:BLUE_WASH,owner?1:0));
                bubble.setPadding(dp(16),dp(14),dp(16),dp(16));
            }
            bubble.addView(words,new LinearLayout.LayoutParams(-2,-2));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);
            holder.addView(bubble,lp);
            return holder;
        }
    }

    /** A sheet cut by hand, as on the Opters page: no side is quite straight. */
    static final class Paper extends Drawable {
        private static final float[][] CUTS={{0,4,1,0,0,5,5,0},{4,0,0,3,3,0,0,4},{0,2,4,0,1,4,3,0},{3,3,0,0,4,1,1,5}};
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path=new android.graphics.Path();
        private final float[] cut;
        private final int unit;
        Paper(int fill,int cut,int unit){paint.setColor(fill);this.cut=CUTS[Math.floorMod(cut,CUTS.length)];this.unit=unit;}
        @Override public void draw(android.graphics.Canvas canvas){
            var b=getBounds();
            path.rewind();
            path.moveTo(b.left+cut[0]*unit,b.top+cut[1]*unit);path.lineTo(b.right-cut[2]*unit,b.top+cut[3]*unit);
            path.lineTo(b.right-cut[4]*unit,b.bottom-cut[5]*unit);path.lineTo(b.left+cut[6]*unit,b.bottom-cut[7]*unit);path.close();
            canvas.drawPath(path,paint);
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    /** A line of the to-do list: a box to tick and, once done, the blue tick and the line across. */
    static final class Step extends TextView {
        private final android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Ui ui;
        private final int cut;
        private Boolean done;
        Step(Ui ui,String label,int cut,Runnable action){
            super(ui.c);this.ui=ui;this.cut=cut;
            setText(label);setTextSize(18);setIncludeFontPadding(false);setGravity(Gravity.CENTER_VERTICAL);setMinHeight(ui.dp(66));
            setPadding(ui.dp(56),ui.dp(12),ui.dp(16),ui.dp(12));
            pen.setStyle(android.graphics.Paint.Style.STROKE);pen.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            pen.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            setOnClickListener(v->{if(!done)action.run();});
            done(false);
        }
        void done(boolean value){
            if(done!=null && done==value)return;
            done=value;setTextColor(value?Color.WHITE:INK);setTypeface(value?ui.strong:ui.regular);
            Drawable sheet=ui.paper(value?INK:Color.WHITE,cut);
            setBackground(value?sheet:new RippleDrawable(ColorStateList.valueOf(0x2614181D),sheet,ui.paper(Color.WHITE,cut)));
            setClickable(!value);setStateDescription(value?"Listo":"Pendiente");
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            float d=ui.dp(1),x=20*d,y=getHeight()/2f-10*d;
            pen.setColor(done?Color.WHITE:INK);pen.setStrokeWidth(2.4f*d);
            canvas.drawLines(new float[]{x+d,y,x+19*d,y+d, x+19*d,y+d,x+20*d,y+20*d, x+20*d,y+20*d,x,y+19*d, x,y+19*d,x+d,y},pen);
            if(!done)return;
            pen.setColor(BRAND);pen.setStrokeWidth(3.4f*d);
            canvas.drawLines(new float[]{x+5*d,y+10*d,x+10*d,y+15*d, x+10*d,y+15*d,x+22*d,y-2*d},pen);
            if(getLayout()==null)return;
            pen.setStrokeWidth(2.6f*d);
            float text=getTotalPaddingTop();
            for(int i=0;i<getLayout().getLineCount();i++){
                float middle=text+(getLayout().getLineTop(i)+getLayout().getLineBottom(i))/2f+d;
                canvas.drawLine(getPaddingLeft(),middle,getPaddingLeft()+getLayout().getLineWidth(i),middle,pen);
            }
        }
    }

    /** Caption area with a capped height so the guide box below it never drifts off screen. */
    static final class CaptionScroll extends ScrollView {
        final int max;
        CaptionScroll(Context c,int max){super(c);this.max=max;}
        @Override protected void onMeasure(int w,int h){super.onMeasure(w,MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST));}
        boolean atBottom(int slack){View c=getChildAt(0);return c==null || getScrollY()+getHeight()>=c.getHeight()-slack;}
        /** scrollTo (not fullScroll) so focus never moves away from a guide input below. */
        void toBottom(){post(()->{View c=getChildAt(0);if(c!=null)scrollTo(0,c.getHeight());});}
    }

    Ui ui,night;
    LinearLayout top,body,footer;
    private final android.graphics.Paint roof=new android.graphics.Paint();
    /** Colour of the status bar and the fixed header. */
    void roof(int color){roof.setColor(color);top.setBackgroundColor(color);top.getRootView().invalidate();}
    ScrollView scroll;
    private boolean footerWanted;
    void showFooter(){footerWanted=true;footer.setVisibility(View.VISIBLE);}

    int dp(float value){return ui.dp(value);}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new Ui(this);night=new Ui(this,true); // Fonts need the resources, which exist only from here on.
        Window window=getWindow();
        window.setDecorFitsSystemWindows(false);
        roof.setColor(PAGE);
        LinearLayout root=new LinearLayout(this){
            @Override protected void onDraw(android.graphics.Canvas canvas){canvas.drawRect(0,0,getWidth(),getPaddingTop(),roof);}
        };
        root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(PAGE);
        top=new LinearLayout(this);top.setOrientation(LinearLayout.VERTICAL);top.setVisibility(View.GONE);
        top.setPadding(dp(11),dp(8),dp(24),dp(8));
        root.addView(top,new LinearLayout.LayoutParams(-1,-2));
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24),dp(4),dp(24),dp(40));
        scroll.addView(body,new FrameLayout.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        footer=new LinearLayout(this);footer.setOrientation(LinearLayout.VERTICAL);footer.setVisibility(View.GONE);
        footer.setPadding(dp(24),dp(10),dp(24),dp(14));
        GradientDrawable bar=new GradientDrawable();bar.setColor(CARD);footer.setBackground(bar);footer.setElevation(dp(8));
        root.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(safe.left,safe.top,safe.right,Math.max(safe.bottom,ime.bottom));
            // Keep the sticky footer out of the way while typing so the field stays visible.
            if(footerWanted)footer.setVisibility(ime.bottom>0?View.GONE:View.VISIBLE);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        View decor=window.getDecorView();decor.setForceDarkAllowed(false);
        WindowInsetsController bars=window.getInsetsController();
        if(bars!=null){
            int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            bars.setSystemBarsAppearance(light,light);
        }
    }

    // ---- drawables ---------------------------------------------------------------------------
    GradientDrawable round(int fill,float radius,int stroke){return ui.round(fill,radius,stroke);}
    Drawable pressable(Drawable content,float radius,int ripple){return ui.pressable(content,radius,ripple);}

    // ---- text --------------------------------------------------------------------------------
    TextView text(String value,float size,int color,boolean bold){return ui.text(value,size,color,bold);}
    TextView label(LinearLayout parent,String title,float size,int color,boolean bold){
        TextView v=text(title,size,color,bold);v.setPadding(0,dp(5),0,dp(5));parent.addView(v,wide());return v;
    }
    TextView fieldTitle(LinearLayout parent,String title){
        TextView v=text(title,16,INK,true);v.setPadding(0,dp(18),0,dp(7));parent.addView(v,wide());return v;
    }
    TextView note(LinearLayout parent,String value){
        TextView v=text(value,15.5f,MUTED,false);v.setPadding(0,dp(8),0,0);parent.addView(v,wide());return v;
    }
    /** Rounded status strip used for live feedback; hidden while empty. */
    TextView statusStrip(LinearLayout parent){
        TextView v=text("",15.5f,INK,false);v.setBackground(ui.paper(BLUE_WASH,2));
        v.setPadding(dp(16),dp(14),dp(16),dp(14));v.setVisibility(View.GONE);v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(10);parent.addView(v,lp);return v;
    }
    void strip(TextView v,String value){v.setText(value);v.setVisibility(value==null || value.isEmpty()?View.GONE:View.VISIBLE);}

    // ---- layout ------------------------------------------------------------------------------
    static LinearLayout.LayoutParams wide(){return new LinearLayout.LayoutParams(-1,-2);}
    static LinearLayout.LayoutParams weight(float w){return new LinearLayout.LayoutParams(0,-2,w);}
    LinearLayout row(LinearLayout parent){
        LinearLayout r=ui.row();
        if(parent!=null)parent.addView(r,wide());
        return r;
    }
    LinearLayout column(){return ui.column();}
    View gap(LinearLayout parent,int size){
        View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(dp(size),dp(size)));return v;
    }
    View spacer(LinearLayout parent){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(0,1,1));return v;}
    View divider(LinearLayout parent){
        View v=new View(this);v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)));lp.topMargin=dp(14);lp.bottomMargin=dp(12);
        parent.addView(v,lp);return v;
    }
    /** A full-width block of one flat colour. */
    LinearLayout band(int color){
        LinearLayout box=column();box.setBackgroundColor(color);box.setPadding(dp(24),dp(32),dp(24),dp(36));
        body.addView(box,wide());return box;
    }
    /** An ink rule across the page. */
    void rule(LinearLayout parent,int above,int below){
        View v=new View(this);v.setBackgroundColor(INK);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(2));lp.topMargin=dp(above);lp.bottomMargin=dp(below);
        parent.addView(v,lp);
    }
    LinearLayout section(String title){
        if(body.getChildCount()>0)rule(body,32,24);
        LinearLayout box=column();body.addView(box,wide());
        TextView heading=ui.title(title,20,INK,BLUE);heading.setPadding(0,0,0,dp(6));box.addView(heading,wide());
        return box;
    }
    /** Fixed top bar with an optional back arrow. */
    LinearLayout header(String title,boolean back){
        top.setVisibility(View.VISIBLE);
        LinearLayout r=row(top);
        if(back){
            TextView arrow=text("←",22,INK,true);arrow.setGravity(Gravity.CENTER);arrow.setContentDescription("Volver");
            arrow.setBackground(pressable(round(0x00000000,24,0),24,0x2214181D));
            arrow.setOnClickListener(v->finish());
            r.addView(arrow,new LinearLayout.LayoutParams(dp(48),dp(48)));gap(r,8);
        }
        TextView t=ui.title(title,20,INK,BLUE);t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(t,weight(1));
        return r;
    }

    // ---- buttons -----------------------------------------------------------------------------
    /** Button that fades while disabled instead of turning into a grey block. */
    static final class Pill extends Button {
        Pill(Context c){super(c);}
        @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);setAlpha(enabled?1f:0.42f);}
    }
    Button button(LinearLayout parent,String title,Runnable action){return button(parent,title,Tone.TONAL,action);}
    Button button(LinearLayout parent,String title,Tone tone,Runnable action){
        Button b=ui.button(title,tone,action);
        if(parent!=null){
            LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(10);parent.addView(b,lp);
        }
        return b;
    }
    void paint(Button b,Tone tone){ui.paint(b,tone);}
    /** Compact text-sized button for secondary actions inside a row. */
    Button small(LinearLayout parent,String title,Tone tone,Runnable action){
        Button b=ui.small(title,tone,action);
        if(parent!=null)parent.addView(b,new LinearLayout.LayoutParams(-2,-2));
        return b;
    }

    // ---- badges and chips --------------------------------------------------------------------
    TextView badge(LinearLayout parent,String value,int fg,int bg){
        TextView v=ui.badge(value,fg,bg);
        if(parent!=null)parent.addView(v,new LinearLayout.LayoutParams(-2,-2));
        return v;
    }
    void restyle(TextView v,String value,int fg,int bg){ui.restyle(v,value,fg,bg);}
    TextView chip(ViewGroup parent,String value,Runnable action){
        TextView v=ui.chip(value,action);
        if(parent!=null)parent.addView(v,new ViewGroup.LayoutParams(-2,-2));
        return v;
    }
    void chip(TextView v,boolean selected){ui.chip(v,selected);}

    /** Simple wrapping row for chips and status pills. */
    static final class Flow extends ViewGroup {
        final int gapX,gapY;
        Flow(Context c,int gapX,int gapY){super(c);this.gapX=gapX;this.gapY=gapY;}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int max=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
            boolean bounded=MeasureSpec.getMode(widthSpec)!=MeasureSpec.UNSPECIFIED;
            int x=0,y=0,line=0,widest=0;
            for(int i=0;i<getChildCount();i++){
                View c=getChildAt(i);if(c.getVisibility()==GONE)continue;
                c.measure(MeasureSpec.makeMeasureSpec(Math.max(0,max),bounded?MeasureSpec.AT_MOST:MeasureSpec.UNSPECIFIED),
                        MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                int w=c.getMeasuredWidth(),h=c.getMeasuredHeight();
                if(bounded && x>0 && x+w>max){x=0;y+=line+gapY;line=0;}
                x+=w+gapX;line=Math.max(line,h);widest=Math.max(widest,x-gapX);
            }
            int width=bounded?MeasureSpec.getSize(widthSpec):widest+getPaddingLeft()+getPaddingRight();
            setMeasuredDimension(width,y+line+getPaddingTop()+getPaddingBottom());
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int max=r-l-getPaddingLeft()-getPaddingRight(),x=0,y=0,line=0;
            for(int i=0;i<getChildCount();i++){
                View c=getChildAt(i);if(c.getVisibility()==GONE)continue;
                int w=c.getMeasuredWidth(),h=c.getMeasuredHeight();
                if(x>0 && x+w>max){x=0;y+=line+gapY;line=0;}
                c.layout(getPaddingLeft()+x,getPaddingTop()+y,getPaddingLeft()+x+w,getPaddingTop()+y+h);
                x+=w+gapX;line=Math.max(line,h);
            }
        }
    }
    Flow flow(LinearLayout parent,int gapX,int gapY){
        Flow f=new Flow(this,dp(gapX),dp(gapY));
        LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(8);parent.addView(f,lp);return f;
    }

    // ---- segmented control -------------------------------------------------------------------
    interface Picked { void picked(int index); }
    final class Segments {
        final LinearLayout bar;
        final List<TextView> items=new ArrayList<>();
        int selected=-1;
        Segments(LinearLayout parent,String[] labels,int initial,Picked listener){
            bar=row(null);bar.setBackground(round(TRACK,12,0));bar.setPadding(dp(4),dp(4),dp(4),dp(4));
            for(int i=0;i<labels.length;i++){
                final int index=i;
                TextView item=text(labels[i],16.5f,INK,true);item.setGravity(Gravity.CENTER);item.setSingleLine(true);
                item.setMinHeight(dp(48));item.setPadding(dp(2),dp(8),dp(2),dp(8));
                item.setOnClickListener(v->{if(index!=selected){select(index);listener.picked(index);}});
                // With large text a longer word needs more room than "2 s".
                bar.addView(item,new LinearLayout.LayoutParams(0,-2,ui.largeText()?Math.max(3,labels[i].length()):1));items.add(item);
            }
            LinearLayout.LayoutParams lp=wide();lp.topMargin=dp(8);parent.addView(bar,lp);
            select(initial);
        }
        void select(int index){
            selected=index;
            for(int i=0;i<items.size();i++){
                TextView item=items.get(i);boolean on=i==index;item.setSelected(on);
                item.setTextColor(on?Color.WHITE:INK);
                item.setBackground(on?pressable(round(INK,8,0),8,0x40FFFFFF):pressable(round(0x00000000,8,0),8,0x2214181D));
            }
        }
    }

    // ---- inputs ------------------------------------------------------------------------------
    EditText input(LinearLayout parent,String hint,String value,int type){
        EditText e=ui.input(hint,value,type);
        if(parent!=null)parent.addView(e,wide());
        return e;
    }
    static void caretToEnd(EditText e){e.setSelection(e.getText().length());}
    static void hideKeyboard(View v){
        InputMethodManager imm=v.getContext().getSystemService(InputMethodManager.class);
        if(imm!=null)imm.hideSoftInputFromWindow(v.getWindowToken(),0);
    }

    Switch toggle(){
        Switch s=new Switch(this);s.setText("");s.setShowText(false);
        int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new ColorStateList(states,new int[]{INK,Color.WHITE}));
        s.setTrackTintList(new ColorStateList(states,new int[]{BRAND,0xFFB9C4CC}));
        s.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
        return s;
    }
    /** Title + subtitle on the left, a switch on the right. */
    Switch switchRow(LinearLayout parent,String title,String subtitle,TextView[] outSubtitle){
        LinearLayout r=row(parent);r.setPadding(0,dp(6),0,dp(6));
        LinearLayout c=column();
        TextView t=text(title,17,INK,true);c.addView(t,wide());
        TextView s=text(subtitle,15.5f,MUTED,false);s.setPadding(0,dp(5),0,0);c.addView(s,wide());
        if(outSubtitle!=null)outSubtitle[0]=s;
        r.addView(c,weight(1));gap(r,12);
        Switch sw=toggle();r.addView(sw,new LinearLayout.LayoutParams(-2,-2));
        r.setOnClickListener(v->sw.toggle());
        return sw;
    }

    // ---- captions ----------------------------------------------------------------------------
    /** One speaker turn parsed from the engines' "role　words" caption lines. */
    record Turn(String role,String words){}
    static List<Turn> turns(String captions){
        ArrayList<Turn> list=new ArrayList<>();
        if(captions==null || captions.isBlank())return list;
        for(String line:captions.split("\n",-1)){
            String role=null,words=line;
            for(String known:new String[]{VoiceEngine.CALLER,VoiceEngine.AGENT,VoiceEngine.OWNER}){
                if(line.startsWith(known+"　")){role=known;words=line.substring(known.length()+1);break;}
            }
            if(role==null && !list.isEmpty()){
                Turn last=list.remove(list.size()-1);list.add(new Turn(last.role(),last.words()+"\n"+line));
            }else if(role!=null || !line.isBlank())list.add(new Turn(role==null?"":role,words));
        }
        return list;
    }
    /** Full-screen caption bubbles: selectable text, up to 72% of the screen width. */
    void showTurns(LinearLayout box,List<Turn> turns){
        ui.showTurns(box,turns,(int)(getResources().getDisplayMetrics().widthPixels*1f)-dp(80),16,true);
    }

    // ---- categories --------------------------------------------------------------------------
    static int[] categoryColors(String category){
        return switch(category){
            case "Entrega","Conocido" -> new int[]{INK,BRAND};
            case "Spam","Cobranza" -> new int[]{Color.WHITE,RED};
            default -> new int[]{INK,TRACK};
        };
    }

    // ---- speech to text setup ----------------------------------------------------------------
    static final int ASK_MICROPHONE=44;
    private SpeechCheck speechCheck;
    private java.util.function.Consumer<String> speechStatus;
    boolean checkingSpeech(){return speechCheck!=null;}
    /** Asks for the permission if needed, then finds a recognizer that works; keeps {@code status} posted. */
    void checkSpeech(java.util.function.Consumer<String> status){
        if(speechCheck!=null)return;
        speechStatus=status;
        if(!Config.microphoneAllowed(this)){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},ASK_MICROPHONE);return;
        }
        speechCheck=new SpeechCheck(this,status,result->{
            speechCheck=null;
            if(isFinishing() || isDestroyed())return;
            if(!result.passed()){
                status.accept("No funcionó todavía.\n"+result.detail());return;
            }
            if(result.onDevice()){acceptSpeech(result);return;}
            new android.app.AlertDialog.Builder(this).setTitle("¿Usar este reconocedor?")
                    .setMessage("El reconocedor propio del teléfono no funcionó, pero este sí: "+SpeechCheck.name(result.mode())
                            +".\n\nPuede enviar por internet, a la empresa que lo hizo, la voz de quien te llama.")
                    .setNegativeButton("No usarlo",(d,w)->status.accept("No se activó la voz a texto."))
                    .setPositiveButton("Usarlo",(d,w)->acceptSpeech(result)).setCancelable(false).show();
        });
        speechCheck.start();
    }
    private void acceptSpeech(SpeechCheck.Result result){
        new Config(this).saveSpeech(result.mode(),result.language());
        speechStatus.accept("Funciona ("+SpeechCheck.name(result.mode())+"). Entendió: «"+result.heard()+"»");
        LineAccess.refresh();
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request!=ASK_MICROPHONE || speechStatus==null)return;
        if(Config.microphoneAllowed(this))checkSpeech(speechStatus);
        else speechStatus.accept("Falta el permiso de micrófono. Android lo pide para pasar voz a texto, aunque la app usa el audio de la llamada y no tu micrófono. Puedes darlo en Ajustes → Aplicaciones → Llama llama.");
    }
    @Override protected void onDestroy(){
        if(speechCheck!=null){speechCheck.close();speechCheck=null;}
        super.onDestroy();
    }

    void message(String value){Toast.makeText(this,value,Toast.LENGTH_LONG).show();}
}
