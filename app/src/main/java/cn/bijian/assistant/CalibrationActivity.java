package cn.bijian.assistant;

import android.app.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public final class CalibrationActivity extends Activity {
    private ProfileStore store;
    private CalibrationEngine.Session session;
    private LinearLayout root;
    private TextView progress;
    private CalibrationCanvas capture;
    private TestCanvas trial;
    private Button next;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);store=new ProfileStore(this);
        if(saved!=null) {
            saved.setClassLoader(CalibrationEngine.Session.class.getClassLoader());
            try {
                if(Build.VERSION.SDK_INT>=33)session=saved.getSerializable("session",CalibrationEngine.Session.class);
                else session=(CalibrationEngine.Session)saved.getSerializable("session");
            } catch(RuntimeException ignored){session=null;}
        }
        if(session==null) {
            Profile p=store.active();session=new CalibrationEngine.Session(p.id,p.name);session.multiFeature=p.multiFeature;
        }
        if(session.phase<0||session.phase>3)session.phase=0;
        if(session.phase==2&&(session.result==null||!session.result.ready()))session.phase=1;
        render();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putSerializable("session",session);super.onSaveInstanceState(out);
    }
    private int dp(float n){return Ui.dp(this,n);}
    private void render() {
        capture=null;trial=null;progress=null;next=null;
        FrameLayout outer=new FrameLayout(this);outer.setBackgroundColor(Ui.BG);
        root=Ui.col(this);root.setPadding(dp(20),dp(6),dp(20),dp(12));
        int width=Math.min(dp(720),getResources().getDisplayMetrics().widthPixels);
        outer.addView(root,new FrameLayout.LayoutParams(width,-1,Gravity.CENTER_HORIZONTAL));setContentView(outer);
        LinearLayout bar=Ui.row(this);
        bar.addView(Ui.iconButton(this,"back","返回设置",this::requestExit),new LinearLayout.LayoutParams(dp(44),dp(52)));
        bar.addView(Ui.heading(this,"自动校准",23),new LinearLayout.LayoutParams(0,-2,1));
        root.addView(bar);Ui.gap(root,8);
        if(session.phase==3)showProblem();
        else if(session.phase==2)showTrial();
        else showCapture();
    }
    private LinearLayout scrollBody() {
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=Ui.col(this);body.setPadding(0,0,0,dp(12));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));return body;
    }
    private void showCapture() {
        boolean pen=session.phase==0;
        CalibrationEngine.Dataset data=pen?session.pen:session.palm;
        LinearLayout body=scrollBody();
        body.addView(Ui.badge(this,pen?"第 1 / 3 步 · 采集笔尖":"第 2 / 3 步 · 采集手掌",false));
        Ui.gap(body,12);
        body.addView(Ui.heading(this,pen?"只用笔尖正常写字":"放下手掌，轻轻挪动",25));
        body.addView(Ui.text(this,pen?
            "先不放手掌，写几行字，包含点、短横和连续笔画。\n至少 6 次落笔，累计接触 3 秒。":
            "先移开笔，只放下手掌并轻轻挪动，再抬起重放。\n至少 2 次完整接触，累计 2 秒。",13,Ui.MUTED));
        Ui.gap(body,8);
        progress=Ui.text(this,"",12,Ui.DEEP);
        progress.setPadding(dp(12),dp(8),dp(12),dp(8));
        progress.setBackground(Ui.shape(this,Ui.PALE,12,0));body.addView(progress);
        Ui.gap(body,8);
        TextView readout=Ui.text(this,"采集阶段不会过滤触点，抬起后记录本次样本。",12,Ui.MUTED);
        body.addView(readout);Ui.gap(body,8);
        capture=new CalibrationCanvas(this,pen,data,readout,this::updateProgress);
        capture.setBackground(Ui.shape(this,Ui.CARD,14,Ui.BORDER));
        int canvasHeight=Math.max(dp(220),getResources().getDisplayMetrics().heightPixels-dp(430));
        body.addView(capture,new LinearLayout.LayoutParams(-1,canvasHeight));Ui.gap(root,10);
        LinearLayout controls=Ui.row(this);
        addButton(controls,Ui.button(this,"重采本步",false,this::resetCurrent),true);
        next=Ui.button(this,pen?"下一步":"生成推荐参数",true,this::advance);
        addButton(controls,next,false);root.addView(controls);
        Ui.gap(root,8);
        TextView back=Ui.text(this,pen?"配置："+session.profileName:"‹ 返回笔尖采集",12,Ui.MUTED);
        back.setGravity(Gravity.CENTER);back.setMinHeight(dp(36));
        if(!pen)back.setOnClickListener(v->{session.phase=0;session.result=null;render();});
        root.addView(back);
        updateProgress();
    }
    private void updateProgress() {
        if(progress==null||session.phase>1)return;
        CalibrationEngine.Dataset data=session.phase==0?session.pen:session.palm;
        CalibrationEngine.Result check=CalibrationEngine.validate(data,session.phase==0);
        String tail=check.ready()?"样本已足够，请抬起后继续":
            check.status==CalibrationEngine.Status.NO_SIZE_DATA?"接触大小数据不可用": "继续采集，抬起后更新";
        progress.setText(String.format(Locale.CHINA,"有效样本 %d · 完整接触 %d 次 · 累计 %.1f 秒\n%s",
            data.validCount(),data.contacts(),data.millis()/1000f,tail));
        progress.setTextColor(check.status==CalibrationEngine.Status.NO_SIZE_DATA?0xFF936820:Ui.DEEP);
        if(next!=null)next.setText(check.status==CalibrationEngine.Status.NO_SIZE_DATA?"查看检测结果":
            session.phase==0?"下一步":"生成推荐参数");
    }
    private void advance() {
        if(capture!=null&&capture.hasActiveContacts()) {
            Toast.makeText(this,"请先抬起屏幕上的笔和手掌，再继续。",Toast.LENGTH_LONG).show();return;
        }
        CalibrationEngine.Dataset data=session.phase==0?session.pen:session.palm;
        CalibrationEngine.Result check=CalibrationEngine.validate(data,session.phase==0);
        if(check.status==CalibrationEngine.Status.NO_SIZE_DATA) {
            session.result=check;session.phase=3;render();return;
        }
        if(!check.ready()) {
            new AlertDialog.Builder(this).setTitle("再采集一点").setMessage(check.message)
                .setPositiveButton("继续采集",null).show();return;
        }
        if(session.phase==0)session.phase=1;
        else {
            session.result=CalibrationEngine.analyzeForRecognition(session.pen,session.palm,session.multiFeature);
            session.phase=session.result.ready()?2:3;
        }
        render();
    }
    private void resetCurrent() {
        if(capture!=null&&capture.hasActiveContacts()) {
            Toast.makeText(this,"请先抬起笔和手掌。",Toast.LENGTH_SHORT).show();return;
        }
        if(session.phase==0)session.pen=new CalibrationEngine.Dataset();
        else session.palm=new CalibrationEngine.Dataset();
        session.result=null;render();
    }
    private void showTrial() {
        CalibrationEngine.Result result=session.result;
        LinearLayout body=scrollBody();
        body.addView(Ui.badge(this,"第 3 / 3 步 · 手掌贴屏试写",false));Ui.gap(body,10);
        body.addView(Ui.heading(this,"按平时的姿势试写",25));
        body.addView(Ui.text(this,"放下手掌，同时用笔写字。目视确认笔画完整、手掌没有留下笔迹后，再应用设置。",13,Ui.MUTED));Ui.gap(body,8);
        body.addView(Ui.badge(this,(result.sizeSeparated?"推荐阈值 ":"大小重叠 · 参考阈值 ")+result.threshold+" dp · 均衡",!result.sizeSeparated));
        body.addView(Ui.text(this,result.message,12,Ui.MUTED));
        Ui.gap(body,8);
        TextView readout=Ui.text(this,"这里只临时预览推荐参数，原配置尚未修改。橙色待确认，绿色笔尖，灰色忽略。",12,Ui.DEEP);
        body.addView(readout);Ui.gap(body,8);
        Profile temporary=store.find(session.profileId);
        if(temporary==null)temporary=new Profile(session.profileId,session.profileName);
        temporary.threshold=result.threshold;temporary.strength=1;temporary.enabled=true;
        temporary.multiFeature=session.multiFeature;temporary.calibrationPen95=result.pen95;
        trial=new TestCanvas(this,readout,temporary);
        trial.setBackground(Ui.shape(this,Ui.CARD,14,Ui.BORDER));
        int canvasHeight=Math.max(dp(220),getResources().getDisplayMetrics().heightPixels-dp(360));
        body.addView(trial,new LinearLayout.LayoutParams(-1,canvasHeight));Ui.gap(root,10);
        LinearLayout buttons=Ui.row(this);
        addButton(buttons,Ui.button(this,"返回重采",false,()->{session.phase=1;render();}),true);
        addButton(buttons,Ui.button(this,"合适，应用并保存",true,this::applyResult),false);
        root.addView(buttons);Ui.gap(root,8);
        root.addView(Ui.text(this,"自动校准只建立大小基线；形状、轨迹规则为固定启发式。本次仅在此画布预览。",11,Ui.MUTED));
    }
    private void applyResult() {
        if(session.result==null||!session.result.ready()||trial==null)return;
        if(trial.hasActiveContacts()) {
            Toast.makeText(this,"请先抬起笔和手掌，再保存。",Toast.LENGTH_LONG).show();return;
        }
        if(!trial.hasCompletedAcceptedStroke()) {
            Toast.makeText(this,"请先在画布中试写，确认笔画与手掌过滤效果。",Toast.LENGTH_LONG).show();return;
        }
        Profile profile=store.find(session.profileId);
        if(profile==null) {
            new AlertDialog.Builder(this).setTitle("原配置已不存在")
                .setMessage("请返回设置选择配置后重新校准，本次没有修改其他配置。")
                .setPositiveButton("返回设置",(d,w)->finish()).show();return;
        }
        profile.threshold=session.result.threshold;profile.strength=1;profile.enabled=true;
        profile.multiFeature=session.multiFeature;profile.calibrationSizeSeparated=session.result.sizeSeparated;
        profile.calibratedAt=System.currentTimeMillis();
        profile.calibratedThreshold=session.result.threshold;
        profile.calibrationPen95=session.result.pen95;
        profile.calibrationPalm10=session.result.palm10;
        profile.calibrationDevice=Build.MANUFACTURER+" "+Build.MODEL;
        if(!store.save(profile,true)) {
            Toast.makeText(this,"参数保存失败，请重试；校准结果仍保留在此页面。",Toast.LENGTH_LONG).show();return;
        }
        Toast.makeText(this,"自动校准已保存，之后仍可微调。",Toast.LENGTH_LONG).show();finish();
    }
    private void showProblem() {
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=Ui.col(this);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body.addView(Ui.badge(this,"未修改原参数",true));Ui.gap(body,18);
        body.addView(Ui.heading(this,"暂时无法自动校准",26));Ui.gap(body,12);
        body.addView(Ui.text(this,session.result==null?"请重新采集。":session.result.message,16,Ui.TEXT));Ui.gap(body,18);
        if(session.result!=null&&Double.isFinite(session.result.pen95)) {
            LinearLayout card=Ui.card(body);
            card.addView(Ui.text(this,String.format(Locale.CHINA,"笔尖较大值（P95） %.1f dp\n手掌较小值（P10） %.1f dp",
                session.result.pen95,session.result.palm10),15,Ui.DEEP));
        }
        body.addView(Ui.text(this,"可以重新采集或返回手动微调。若设备无法上报有效大小，单靠面积阈值无法可靠区分笔尖和手掌。",13,Ui.MUTED));
        Ui.gap(root,12);
        root.addView(Ui.button(this,"重新采集",true,()->{
            boolean multi=session.multiFeature;
            session=new CalibrationEngine.Session(session.profileId,session.profileName);session.multiFeature=multi;render();
        }));Ui.gap(root,8);
        root.addView(Ui.button(this,"返回设置",false,this::finish));
    }
    private void addButton(LinearLayout row,View button,boolean margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(margin)p.rightMargin=dp(8);row.addView(button,p);
    }
    private void requestExit() {
        if(session.pen.observed()==0&&session.palm.observed()==0){finish();return;}
        new AlertDialog.Builder(this).setTitle("退出本次校准？")
            .setMessage("尚未应用的采样将丢弃，原配置保持不变。")
            .setPositiveButton("退出",(d,w)->finish()).setNegativeButton("继续校准",null).show();
    }
    @Override public void onBackPressed(){requestExit();}
}