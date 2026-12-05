package cn.bijian.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.widget.*;

final class Ui {
    static final int BG = Color.rgb(246,244,238);
    static final int CARD = Color.rgb(255,254,250);
    static final int GREEN = Color.rgb(112,140,97);
    static final int DEEP = Color.rgb(70,94,58);
    static final int PALE = Color.rgb(233,237,225);
    static final int TEXT = Color.rgb(38,43,35);
    static final int MUTED = Color.rgb(119,123,111);
    static final int BORDER = Color.rgb(225,227,216);
    static int dp(Context c, float n) { return Math.round(n*c.getResources().getDisplayMetrics().density); }

    static GradientDrawable shape(Context c,int color,float radius,int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(c,radius));
        if (stroke != 0) g.setStroke(dp(c,1),stroke);
        return g;
    }
    static LinearLayout col(Context c) {
        LinearLayout v=new LinearLayout(c); v.setOrientation(LinearLayout.VERTICAL); return v;
    }
    static LinearLayout row(Context c) {
        LinearLayout v=new LinearLayout(c); v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL); return v;
    }
    static TextView text(Context c,String value,float size,int color) {
        TextView v=new TextView(c); v.setText(value); v.setTextSize(size);
        v.setTextColor(color); v.setFontFeatureSettings("kern"); v.setLineSpacing(dp(c,2),1f);
        return v;
    }
    static TextView bold(Context c,String value,float size,int color) {
        TextView v=text(c,value,size,color); v.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return v;
    }
    static TextView heading(Context c,String value,float size) {
        TextView v=text(c,value,size,TEXT); v.setTypeface(Typeface.create("serif",Typeface.BOLD)); return v;
    }
    static void gap(LinearLayout parent,int n) {
        View space=new View(parent.getContext()); parent.addView(space,new LinearLayout.LayoutParams(1,dp(parent.getContext(),n)));
    }
    static LinearLayout card(LinearLayout parent) {
        Context c=parent.getContext(); LinearLayout v=col(c);
        int p=dp(c,18); v.setPadding(p,p,p,p);
        v.setBackground(shape(c,CARD,18,BORDER)); v.setElevation(dp(c,1));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(c,14);
        parent.addView(v,lp); return v;
    }
    static Button button(Context c,String title,boolean fill,Runnable action) {
        Button b=new Button(c); b.setText(title); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(fill?Color.WHITE:DEEP); b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));
        b.setMinHeight(dp(c,48)); b.setMinimumHeight(dp(c,48));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},shape(c,fill?DEEP:PALE,12,fill?0:BORDER));
        states.addState(new int[]{},shape(c,fill?GREEN:CARD,12,fill?0:BORDER));
        b.setBackground(states); b.setOnClickListener(v -> action.run()); return b;
    }
    static TextView badge(Context c,String title,boolean warning) {
        TextView t=text(c,title,12,warning?0xFF936820:DEEP);
        t.setBackground(shape(c,warning?0xFFF5E9CB:PALE,20,0));
        t.setPadding(dp(c,10),dp(c,5),dp(c,10),dp(c,5)); return t;
    }
    static void sectionTitle(LinearLayout card,String icon,String title,String helper) {
        Context c=card.getContext(); LinearLayout row=row(c);
        Icon iv=new Icon(c,icon,DEEP); row.addView(iv,new LinearLayout.LayoutParams(dp(c,26),dp(c,26)));
        LinearLayout labels=col(c); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1); lp.leftMargin=dp(c,12);
        row.addView(labels,lp); labels.addView(bold(c,title,17,TEXT));
        if(helper!=null&&!helper.isEmpty()) labels.addView(text(c,helper,12,MUTED));
        card.addView(row);
    }
    interface Selection { void selected(int index); }
    static LinearLayout segments(Context c,String[] options,int selected,Selection callback) {
        LinearLayout group=row(c); group.setPadding(dp(c,3),dp(c,3),dp(c,3),dp(c,3));
        group.setBackground(shape(c,BG,12,BORDER));
        for(int i=0;i<options.length;i++) {
            final int index=i; TextView t=text(c,options[i],14,i==selected?Color.WHITE:TEXT);
            t.setGravity(Gravity.CENTER); t.setMinHeight(dp(c,42));
            t.setBackground(shape(c,i==selected?GREEN:Color.TRANSPARENT,9,0));
            group.addView(t,new LinearLayout.LayoutParams(0,-2,1));
            t.setOnClickListener(v->{
                for(int j=0;j<group.getChildCount();j++) {
                    TextView b=(TextView)group.getChildAt(j);
                    b.setTextColor(j==index?Color.WHITE:TEXT);
                    b.setBackground(shape(c,j==index?GREEN:Color.TRANSPARENT,9,0));
                }
                callback.selected(index);
            });
        }
        return group;
    }
    interface SliderChange { void changed(int value,boolean finished); }
    static LinearLayout slider(Context c,int value,SliderChange callback) {
        LinearLayout row=row(c);
        SeekBar bar=new SeekBar(c);
        bar.setMin(CalibrationEngine.MIN_THRESHOLD); bar.setMax(CalibrationEngine.MAX_THRESHOLD); bar.setProgress(value);
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        bar.setThumbTintList(ColorStateList.valueOf(GREEN));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        bar.setContentDescription("接触大小阈值，单位为 dp，仅供设备校准");
        row.addView(bar,new LinearLayout.LayoutParams(0,dp(c,48),1));
        TextView number=bold(c,String.valueOf(value),17,DEEP);
        number.setGravity(Gravity.CENTER); number.setBackground(shape(c,PALE,10,0));
        LinearLayout.LayoutParams nl=new LinearLayout.LayoutParams(dp(c,52),dp(c,36)); nl.leftMargin=dp(c,10);
        row.addView(number,nl);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar seek,int progress,boolean user) {
                number.setText(String.valueOf(progress));
                if(user) callback.changed(progress,false);
            }
            public void onStartTrackingTouch(SeekBar seek) {}
            public void onStopTrackingTouch(SeekBar seek) { callback.changed(seek.getProgress(),true); }
        });
        return row;
    }
    static View iconButton(Context c,String kind,String description,Runnable action) {
        Icon icon=new Icon(c,kind,DEEP); icon.setContentDescription(description);
        icon.setFocusable(true); icon.setOnClickListener(v->action.run()); return icon;
    }
    static final class Icon extends View {
        private final String kind; private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); private final Path path=new Path();
        public Icon(Context c) { this(c,"shield",DEEP); }
        Icon(Context c,String kind,int color) { super(c); this.kind=kind; p.setColor(color); }
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas); canvas.save();
            float side=Math.min(getWidth(),getHeight());
            canvas.translate((getWidth()-side)/2,(getHeight()-side)/2);
            canvas.scale(side/32f,side/32f); canvas.translate(5,5); canvas.scale(22f/24f,22f/24f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.7f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            switch(kind) {
                case "shield":
                    path.moveTo(12,2);path.lineTo(21,6);path.lineTo(20,14);
                    path.quadTo(18,20,12,23);path.quadTo(6,20,4,14);path.lineTo(3,6);path.close();
                    canvas.drawPath(path,p);canvas.drawLine(8,12,11,15,p);canvas.drawLine(11,15,16,9,p);break;
                case "pen":
                    path.moveTo(3,21);path.lineTo(6,12);path.lineTo(17,2);path.lineTo(22,7);path.lineTo(12,18);path.close();
                    canvas.drawPath(path,p);canvas.drawLine(6,12,12,18,p);break;
                case "sliders":
                    canvas.drawLine(2,6,22,6,p);canvas.drawLine(2,18,22,18,p);
                    p.setStyle(Paint.Style.FILL);canvas.drawCircle(9,6,3,p);canvas.drawCircle(16,18,3,p);break;
                case "hand":
                    path.moveTo(5,12);path.lineTo(5,6);path.quadTo(7,3,8,6);path.lineTo(8,12);
                    path.lineTo(8,3);path.quadTo(10,0,11,3);path.lineTo(11,11);path.lineTo(11,3);
                    path.quadTo(13,0,14,3);path.lineTo(14,11);path.lineTo(14,5);path.quadTo(17,3,17,6);
                    path.lineTo(17,15);path.lineTo(20,11);path.quadTo(24,10,22,14);path.lineTo(18,21);
                    path.quadTo(10,26,6,19);path.lineTo(2,13);path.quadTo(2,10,5,12);canvas.drawPath(path,p);break;
                case "folder":
                    path.moveTo(2,6);path.lineTo(10,6);path.lineTo(12,9);path.lineTo(22,9);path.lineTo(22,21);path.lineTo(2,21);path.close();canvas.drawPath(path,p);break;
                case "back":
                    canvas.drawLine(21,12,3,12,p);canvas.drawLine(3,12,10,5,p);canvas.drawLine(3,12,10,19,p);break;
                case "close":
                    canvas.drawLine(6,6,18,18,p);canvas.drawLine(18,6,6,18,p);break;
                case "down":
                    canvas.drawLine(5,9,12,16,p);canvas.drawLine(12,16,19,9,p);break;
                case "menu":
                    p.setStyle(Paint.Style.FILL);for(int i=0;i<3;i++)canvas.drawCircle(12,5+i*7,1.5f,p);break;
                default:
                    canvas.drawRoundRect(3,3,21,21,6,6,p);
                    canvas.drawLine(8,12,11,15,p);canvas.drawLine(11,15,17,8,p);
            }
            canvas.restore();
        }
    }
}