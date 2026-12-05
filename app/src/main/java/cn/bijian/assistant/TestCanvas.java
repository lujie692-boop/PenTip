package cn.bijian.assistant;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.util.*;

/** Local diagnostic canvas. Pending paths are buffered; rejected paths are never committed. */
final class TestCanvas extends View {
    private static final int MAX_SAMPLES=80000,MAX_STROKES=600;
    private static final class Stroke {
        final Path path=new Path();
        boolean rejected,accepted,unknown;
        int points;
        float x,y,major,minor,score,startX,startY,maxDisplacement;
        String reason="等待轨迹";
    }
    private final ArrayList<Stroke> strokes=new ArrayList<>();
    private final HashMap<Integer,Stroke> active=new HashMap<>();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ProfileStore store;
    private final TextView status;
    private final Profile previewProfile;
    private Profile gestureProfile;
    private MultiTouchRecognizer recognizer;
    private int samples;
    private long lastStatus;
    private int lastRegionCount;
    public TestCanvas(Context c){this(c,new TextView(c));}
    TestCanvas(Context c,TextView status){this(c,status,null);}
    TestCanvas(Context c,TextView status,Profile preview) {
        super(c);this.status=status;store=new ProfileStore(c);previewProfile=preview==null?null:preview.copy();
        setContentDescription("试写画布。绿色触点为笔尖，橙色待确认，灰色忽略。试写内容不保存。");
        // Reserve diagnostics height so new contacts cannot shift the canvas during writing.
        status.setMinLines(7);status.setMaxLines(7);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }
    boolean hasActiveContacts(){return !active.isEmpty();}
    boolean hasCompletedAcceptedStroke() {
        for(Stroke s:strokes)if(s.accepted&&!s.rejected&&s.points>0&&!active.containsValue(s))return true;
        return false;
    }
    void clear(){
        strokes.clear();active.clear();samples=0;
        if(recognizer!=null)recognizer.reset();
        gestureProfile=null;invalidate();status.setText("画布已清空");
    }
    void undo(){
        for(int i=strokes.size()-1;i>=0;i--) {
            Stroke s=strokes.get(i);
            if(s.accepted&&!s.rejected&&!active.containsValue(s)) {
                samples-=s.points;strokes.remove(i);invalidate();return;
            }
        }
    }
    private float dp(float v){return Ui.dp(getContext(),v);}
    private boolean multi(){return gestureProfile!=null&&gestureProfile.enabled&&gestureProfile.multiFeature;}
    private void configure(Profile p) {
        gestureProfile=p.copy();
        recognizer=new MultiTouchRecognizer(new MultiTouchRecognizer.Config(p.threshold,p.strength,
            p.confirmationMs,p.leftHand,p.calibrationPen95,p.regionMemory,p.regionMarginDp,p.regionMemoryMs));
    }
    private boolean sameConfig(Profile a,Profile b) {
        return a!=null&&a.id.equals(b.id)&&a.threshold==b.threshold&&a.strength==b.strength&&
            a.enabled==b.enabled&&a.multiFeature==b.multiFeature&&a.confirmationMs==b.confirmationMs&&
            a.leftHand==b.leftHand&&a.calibrationPen95==b.calibrationPen95&&
            a.regionMemory==b.regionMemory&&a.regionMarginDp==b.regionMarginDp&&
            a.regionMemoryMs==b.regionMemoryMs&&a.showPalmRegions==b.showPalmRegions;
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(.6f));paint.setColor(0xFFE8E5DB);
        for(float y=dp(36);y<getHeight();y+=dp(34))c.drawLine(0,y,getWidth(),y,paint);
        paint.setColor(0xFFE2BDB0);c.drawLine(dp(24),0,dp(24),getHeight(),paint);
        paint.setColor(Ui.MUTED);paint.setTextSize(dp(13));paint.setStyle(Paint.Style.FILL);
        if(strokes.isEmpty())c.drawText("在这里试写，或放下手掌观察触点",dp(36),dp(28),paint);
        drawRegions(c);
        for(Stroke s:strokes) {
            if(s.rejected||!s.accepted)continue;
            paint.setColor(Ui.TEXT);paint.setStrokeWidth(dp(2.2f));
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
            if(s.points<=1||s.maxDisplacement<dp(.5f)){paint.setStyle(Paint.Style.FILL);c.drawCircle(s.x,s.y,dp(1.3f),paint);}
            else{paint.setStyle(Paint.Style.STROKE);c.drawPath(s.path,paint);}
        }
        for(Map.Entry<Integer,Stroke> entry:active.entrySet()) {
            Stroke s=entry.getValue();
            paint.setColor(s.rejected?0xFF8D9286:s.accepted?Ui.GREEN:0xFFBD8B33);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));
            float rx=Math.max(dp(5),s.major/2),ry=Math.max(dp(5),s.minor/2);
            c.drawOval(s.x-rx,s.y-ry,s.x+rx,s.y+ry,paint);
            paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
            c.drawText("#"+entry.getKey()+" "+(s.rejected?"忽略":s.accepted?"笔尖":"待确认"),s.x+rx+dp(3),s.y,paint);
        }
    }
    private void drawRegions(Canvas canvas) {
        if(!multi()||recognizer==null)return;
        long now=android.os.SystemClock.uptimeMillis();
        List<PalmRegionTracker.Region> remembered=recognizer.palmRegions(now);
        if(lastRegionCount!=remembered.size()){
            lastRegionCount=remembered.size();updateReadout(gestureProfile);
        }
        if(gestureProfile.showPalmRegions)for(PalmRegionTracker.Region r:remembered) {
            float l=dp(r.left),t=dp(r.top),rr=dp(r.right),b=dp(r.bottom),margin=dp(r.margin);
            paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(Math.round(24*r.weight),107,117,98));
            canvas.drawRoundRect(l,t,rr,b,dp(6),dp(6),paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(Math.round(140*r.weight),107,117,98));
            canvas.drawRoundRect(l,t,rr,b,dp(6),dp(6),paint);
            paint.setPathEffect(new DashPathEffect(new float[]{dp(5),dp(4)},0));
            canvas.drawRoundRect(l-margin,t-margin,rr+margin,b+margin,dp(8),dp(8),paint);
            paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
            canvas.drawText("手掌记忆",l+dp(4),t+dp(12),paint);
        }
        paint.setPathEffect(null);
        if(!remembered.isEmpty())postInvalidateDelayed(40);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL) {
            discardActive();if(recognizer!=null)recognizer.reset();lastRegionCount=0;
            status.setText("本次触点被系统取消，未保留笔迹");invalidate();return true;
        }
        Profile p=previewProfile==null?store.active():previewProfile;
        // A settings change must not join an old pending path to a newly accepted track.
        if(!sameConfig(gestureProfile,p)){discardActive();configure(p);}
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN) {
            if(action==MotionEvent.ACTION_DOWN&&!active.isEmpty()){
                discardActive();recognizer.reset();
            }
            if(strokes.size()>=MAX_STROKES||samples>=MAX_SAMPLES) {
                status.setText("画布已满，请清空后继续");return true;
            }
            Stroke s=new Stroke();active.put(e.getPointerId(e.getActionIndex()),s);strokes.add(s);
        }
        int ending=(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)?
            e.getPointerId(e.getActionIndex()):MultiTouchRecognizer.NONE;
        boolean cancelled=ending!=MultiTouchRecognizer.NONE&&Build.VERSION.SDK_INT>=33&&
            (e.getFlags()&MotionEvent.FLAG_CANCELED)!=0;
        // Cancellation removes the contact before any classifier can commit it.
        if(cancelled) {
            Stroke s=active.remove(ending);if(s!=null){strokes.remove(s);samples-=s.points;}
            recognizer.end(ending,e.getEventTime(),true);
        }
        for(int h=0;h<e.getHistorySize();h++)processFrame(e,h,MultiTouchRecognizer.NONE,cancelled?ending:-1);
        processFrame(e,-1,cancelled?-1:ending,cancelled?ending:-1);
        if(e.getEventTime()-lastStatus>=90||action!=MotionEvent.ACTION_MOVE) {
            updateReadout(p);lastStatus=e.getEventTime();
        }
        if(ending!=MultiTouchRecognizer.NONE&&!cancelled) {
            Stroke s=active.remove(ending);
            recognizer.end(ending,e.getEventTime(),false);
            // Pending contact is discarded on lift; no forced winner or late palm handoff.
            if(s!=null&&!s.accepted)s.rejected=true;
        }
        if(action==MotionEvent.ACTION_UP)performClick();
        invalidate();return true;
    }
    private void discardActive() {
        for(Stroke s:active.values()){strokes.remove(s);samples-=s.points;}
        active.clear();
    }
    private void processFrame(MotionEvent e,int history,int ending,int excluded) {
        float density=getResources().getDisplayMetrics().density;
        long time=history<0?e.getEventTime():e.getHistoricalEventTime(history);
        ArrayList<MultiTouchRecognizer.Input> inputs=new ArrayList<>();
        for(int i=0;i<e.getPointerCount();i++) {
            int id=e.getPointerId(i);Stroke s=active.get(id);
            if(s==null||id==excluded)continue;
            float x=history<0?e.getX(i):e.getHistoricalX(i,history);
            float y=history<0?e.getY(i):e.getHistoricalY(i,history);
            if(!Float.isFinite(x)||!Float.isFinite(y))continue;
            float major=history<0?e.getTouchMajor(i):e.getHistoricalTouchMajor(i,history);
            float minor=history<0?e.getTouchMinor(i):e.getHistoricalTouchMinor(i,history);
            if(id==ending){major=s.major;minor=s.minor;} // UP often reports zero axes.
            s.x=x;s.y=y;s.major=Float.isFinite(major)?Math.max(0,major):0;
            s.minor=Float.isFinite(minor)?Math.max(0,minor):0;
            boolean hardware=e.getToolType(i)==MotionEvent.TOOL_TYPE_STYLUS||e.getToolType(i)==MotionEvent.TOOL_TYPE_ERASER;
            if(multi())inputs.add(new MultiTouchRecognizer.Input(id,x/density,y/density,major/density,minor/density,hardware));
            else {
                TouchFilter.Decision d=TouchFilter.decide(major/density,gestureProfile.threshold,
                    gestureProfile.strength,hardware,gestureProfile.enabled);
                if(d==TouchFilter.Decision.REJECT)s.rejected=true;
                s.accepted=!s.rejected;s.unknown=d==TouchFilter.Decision.UNKNOWN;
                s.reason=s.rejected?"接触超过大小阈值":s.unknown?"大小缺失，大小模式保留输入":"大小模式接受";
            }
            if(samples<MAX_SAMPLES) {
                if(s.points==0){s.startX=x;s.startY=y;s.path.moveTo(x,y);}else s.path.lineTo(x,y);
                s.maxDisplacement=Math.max(s.maxDisplacement,(float)Math.hypot(x-s.startX,y-s.startY));
                s.points++;samples++;
            }
        }
        if(multi()) {
            recognizer.setBounds(getWidth()/density,getHeight()/density);
            recognizer.frame(time,inputs,ending);
            for(Map.Entry<Integer,Stroke> entry:active.entrySet()) {
                Stroke s=entry.getValue();int id=entry.getKey();
                MultiTouchRecognizer.Decision d=recognizer.decision(id);
                s.accepted=d==MultiTouchRecognizer.Decision.ACCEPT;
                s.rejected=d==MultiTouchRecognizer.Decision.REJECT;
                s.unknown=!recognizer.knownSize(id);s.reason=recognizer.reason(id);s.score=recognizer.score(id);
            }
        }
    }
    private void updateReadout(Profile p) {
        StringBuilder out=new StringBuilder(p.enabled?(p.multiFeature?"多特征 · 最多一个笔尖":"仅大小模式"):"保护暂停");
        out.append(" · 触点 ").append(active.size()).append(" · 阈值 ").append(p.threshold).append(" dp");
        float density=getResources().getDisplayMetrics().density;
        int n=0;
        for(Map.Entry<Integer,Stroke> entry:active.entrySet()) {
            if(n++>=2){out.append("\n其余触点略");break;}
            Stroke s=entry.getValue();
            out.append(String.format(Locale.CHINA,"\n#%d · %.1f dp · %s%s",entry.getKey(),s.major/density,s.reason,
                multi()?String.format(Locale.CHINA," · 评分 %.1f · 窗 %d",s.score,recognizer.windowSamples(entry.getKey())):""));
        }
        if(multi())out.append("\n240 ms 窗口 / 20 ms 采样 · 手掌记忆区 ").append(recognizer.palmRegions(android.os.SystemClock.uptimeMillis()).size())
            .append("\n绿：笔尖  橙：待确认  灰：忽略；评分不是准确率");
        if(samples>=MAX_SAMPLES)out.append("\n画布已满，请清空");
        status.setText(out);status.setTextColor(Ui.DEEP);
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
