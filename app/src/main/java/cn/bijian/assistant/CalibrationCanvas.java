package cn.bijian.assistant;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.util.*;

/** Collects explicitly labeled, complete contacts; no existing threshold is applied. */
final class CalibrationCanvas extends View {
    private static final int MAX_CONTACT_SAMPLES=256;
    private static final class Contact {
        final Path path=new Path();
        final float[] sizes=new float[MAX_CONTACT_SAMPLES];
        int sampleCount,points;
        long start,lastSample=-1;
        float x,y,major,minor;
        boolean contaminated;
    }
    private final CalibrationEngine.Dataset data;
    private final boolean penOnly;
    private final TextView readout;
    private final Runnable updated;
    private final Map<Integer,Contact> active=new HashMap<>();
    private final List<Contact> completed=new ArrayList<>();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private long lastReadout;
    public CalibrationCanvas(Context c) {
        this(c,true,new CalibrationEngine.Dataset(),new TextView(c),()->{});
    }
    CalibrationCanvas(Context c,boolean penOnly,CalibrationEngine.Dataset data,TextView readout,Runnable updated) {
        super(c);this.penOnly=penOnly;this.data=data;this.readout=readout;this.updated=updated;
        setContentDescription(penOnly?"笔尖校准采集区，只用笔尖写字，先不要放下手掌":"手掌校准采集区，只放下手掌，轻轻挪动并抬放两次");
    }
    boolean hasActiveContacts(){return !active.isEmpty();}
    private float dp(float value){return Ui.dp(getContext(),value);}
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(0.6f));paint.setColor(0xFFE8E5DB);
        for(float y=dp(34);y<getHeight();y+=dp(34))c.drawLine(0,y,getWidth(),y,paint);
        for(Contact contact:completed)drawContact(c,contact);
        for(Contact contact:active.values())drawContact(c,contact);
        if(completed.isEmpty()&&active.isEmpty()) {
            paint.setStyle(Paint.Style.FILL);paint.setColor(Ui.MUTED);paint.setTextSize(dp(13));
            c.drawText(penOnly?"请在这里正常写字":"请在这里放下手掌并轻轻挪动",dp(16),dp(28),paint);
        }
    }
    private void drawContact(Canvas c,Contact contact) {
        paint.setColor(contact.contaminated?0xFFB39B78:penOnly?Ui.TEXT:0xFF9EA394);
        paint.setStrokeWidth(dp(penOnly?2.1f:1.1f));paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        if(penOnly) {
            if(contact.points<=1){paint.setStyle(Paint.Style.FILL);c.drawCircle(contact.x,contact.y,dp(1.5f),paint);}
            else{paint.setStyle(Paint.Style.STROKE);c.drawPath(contact.path,paint);}
        } else {
            paint.setStyle(Paint.Style.STROKE);
            float rx=Math.max(dp(5),contact.major/2),ry=Math.max(dp(5),contact.minor/2);
            c.drawOval(contact.x-rx,contact.y-ry,contact.x+rx,contact.y+ry,paint);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL) {
            for(Contact contact:active.values())data.discardContact();
            active.clear();readout.setText("本次接触被系统取消，请重新落笔或放下手掌。");updated.run();invalidate();return true;
        }
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN) {
            Contact contact=new Contact();contact.start=e.getEventTime();
            active.put(e.getPointerId(e.getActionIndex()),contact);
        }
        if(penOnly&&e.getPointerCount()>1)for(Contact contact:active.values())contact.contaminated=true;
        for(int h=0;h<e.getHistorySize();h++) {
            for(int i=0;i<e.getPointerCount();i++) {
                Contact contact=active.get(e.getPointerId(i));if(contact==null)continue;
                sample(contact,e.getHistoricalEventTime(h),e.getHistoricalX(i,h),e.getHistoricalY(i,h),
                    e.getHistoricalTouchMajor(i,h),e.getHistoricalTouchMinor(i,h));
            }
        }
        for(int i=0;i<e.getPointerCount();i++) {
            Contact contact=active.get(e.getPointerId(i));if(contact==null)continue;
            // Lift events can report zero size even on capable hardware; they are not contact samples.
            boolean lifting=(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)&&i==e.getActionIndex();
            if(!lifting)sample(contact,e.getEventTime(),e.getX(i),e.getY(i),e.getTouchMajor(i),e.getTouchMinor(i));
        }
        boolean discardedContact=false;
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP) {
            Contact contact=active.remove(e.getPointerId(e.getActionIndex()));
            boolean cancelled=Build.VERSION.SDK_INT>=33&&(e.getFlags()&MotionEvent.FLAG_CANCELED)!=0;
            if(contact!=null) {
                if(contact.contaminated||cancelled){data.discardContact();discardedContact=true;}
                else {
                    data.recordContact(Arrays.copyOf(contact.sizes,contact.sampleCount),e.getEventTime()-contact.start);
                    completed.add(contact);if(completed.size()>80)completed.remove(0);
                }
            }
            updated.run();
            if(action==MotionEvent.ACTION_UP)performClick();
        }
        if(e.getEventTime()-lastReadout>=100||action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_DOWN) {
            if(discardedContact)readout.setText("本次接触因混入触点或系统取消而未计入，请重新采集。");
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)readout.setText("本次样本已记录，进度已更新。");
            else if(penOnly&&e.getPointerCount()>1)readout.setText("检测到多个触点：请移开手掌后重新落笔，本次接触不计入笔尖样本。");
            else {
                int i=Math.min(e.getActionIndex(),e.getPointerCount()-1);
                float major=e.getTouchMajor(i)/getResources().getDisplayMetrics().density;
                readout.setText(Float.isFinite(major)&&major>0?
                    String.format(Locale.CHINA,"当前长轴 %.1f dp · 抬起后计入采样",major):
                    "未读到有效接触大小 · 请继续写几笔以确认");
            }
            lastReadout=e.getEventTime();
        }
        invalidate();return true;
    }
    private void sample(Contact contact,long time,float x,float y,float major,float minor) {
        contact.x=x;contact.y=y;contact.major=Float.isFinite(major)?Math.max(0,major):0;
        contact.minor=Float.isFinite(minor)?Math.max(0,minor):0;
        if(contact.points<2400) {
            if(contact.points==0)contact.path.moveTo(x,y);else contact.path.lineTo(x,y);
            contact.points++;
        }
        if(contact.sampleCount<MAX_CONTACT_SAMPLES&&(contact.lastSample<0||time-contact.lastSample>=16)) {
            contact.sizes[contact.sampleCount++]=major/getResources().getDisplayMetrics().density;
            contact.lastSample=time;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
}