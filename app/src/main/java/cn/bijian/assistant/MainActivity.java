package cn.bijian.assistant;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.util.UUID;

public final class MainActivity extends Activity {
    private ProfileStore store;
    private Profile draft;
    private boolean dirty;
    private boolean pendingMinimize;
    private boolean askedNotification;
    private String page="settings";
    private LinearLayout root;
    private TextView saveState;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        store=new ProfileStore(this); draft=store.active();
        if(saved!=null) {
            page=saved.getString("page","settings");
            dirty=saved.getBoolean("dirty"); pendingMinimize=saved.getBoolean("pendingMinimize");
            askedNotification=saved.getBoolean("askedNotification");
            try { draft=Profile.fromJson(new org.json.JSONObject(saved.getString("draft","{}"))); }
            catch(org.json.JSONException ignored) {}
        }
        render();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if(intent.getBooleanExtra("open_settings",false) && !page.equals("settings")) {
            navigate("settings");
        }
    }
    @Override protected void onResume() {
        super.onResume();
        if(pendingMinimize) {
            pendingMinimize=false;
            if(Settings.canDrawOverlays(this)) startBubble();
            else Toast.makeText(this,"未获得悬浮窗权限，仍可使用设置与试写。",Toast.LENGTH_LONG).show();
        } else {
            if(!dirty) draft=store.active();
            render();
        }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("page",page); out.putString("draft",draft.toJson().toString());
        out.putBoolean("dirty",dirty); out.putBoolean("pendingMinimize",pendingMinimize);
        out.putBoolean("askedNotification",askedNotification);
        super.onSaveInstanceState(out);
    }
    private int dp(float n) { return Ui.dp(this,n); }
    private void render() {
        FrameLayout outer=new FrameLayout(this); outer.setBackgroundColor(Ui.BG);
        root=Ui.col(this); root.setPadding(dp(20),dp(6),dp(20),dp(12));
        int maxWidth=Math.min(dp(720),getResources().getDisplayMetrics().widthPixels);
        FrameLayout.LayoutParams center=new FrameLayout.LayoutParams(maxWidth,-1,Gravity.CENTER_HORIZONTAL);
        outer.addView(root,center); setContentView(outer);
        if(page.equals("profiles")) showProfiles();
        else if(page.equals("test")) showTest();
        else showSettings();
    }
    private void toolbar(String title) {
        LinearLayout bar=Ui.row(this);
        View back=Ui.iconButton(this,page.equals("settings")?"pen":"back",
            page.equals("settings")?"笔尖":"返回",()->{ if(!page.equals("settings")) navigate("settings"); });
        bar.addView(back,new LinearLayout.LayoutParams(dp(44),dp(52)));
        TextView label=Ui.heading(this,title,23);
        LinearLayout.LayoutParams weight=new LinearLayout.LayoutParams(0,-2,1); weight.leftMargin=dp(6);
        bar.addView(label,weight);
        View menu=Ui.iconButton(this,"menu","更多选项",this::showMenu);
        bar.addView(menu,new LinearLayout.LayoutParams(dp(44),dp(52)));
        root.addView(bar); Ui.gap(root,12);
    }
    private LinearLayout scrollBody() {
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=Ui.col(this); content.setPadding(dp(2),0,dp(2),dp(12));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2)); return content;
    }
    private void markDirty() {
        dirty=true;
        if(saveState!=null) {
            saveState.setText("有未保存的调整");
            saveState.setTextColor(0xFF936820);
            saveState.setBackground(Ui.shape(this,0xFFF5E9CB,20,0));
        }
    }
    private boolean saveDraft() {
        if(!store.save(draft,true)) {
            Toast.makeText(this,"保存失败，请保留当前界面后重试。",Toast.LENGTH_LONG).show(); return false;
        }
        dirty=false;
        if(saveState!=null) {
            saveState.setText("参数已保存到本机"); saveState.setTextColor(Ui.DEEP);
            saveState.setBackground(Ui.shape(this,Ui.PALE,20,0));
        }
        return true;
    }
    private void navigate(String next) {
        leaveDraft(()->{page=next;draft=store.active();dirty=false;render();});
    }
    private void leaveDraft(Runnable next) {
        if(!dirty) { next.run(); return; }
        new AlertDialog.Builder(this).setTitle("保存当前调整？")
            .setMessage("当前参数还没有保存。")
            .setPositiveButton("保存",(d,w)->{if(saveDraft())next.run();})
            .setNegativeButton("不保存",(d,w)->{dirty=false;next.run();})
            .setNeutralButton("取消",null).show();
    }
    private void showSettings() {
        toolbar("笔尖");
        LinearLayout body=scrollBody();
        body.addView(Ui.heading(this,"防误触设置",29)); Ui.gap(body,8);
        body.addView(Ui.text(this,"当前配置：" + draft.name,14,Ui.MUTED)); Ui.gap(body,10);
        saveState=Ui.badge(this,dirty?"有未保存的调整":"参数已保存到本机",dirty);
        if(!dirty && !store.prefs.contains("profiles")) saveState.setText("默认配置 · 尚未保存");
        body.addView(saveState); Ui.gap(body,18);

        LinearLayout protection=Ui.card(body);
        LinearLayout protectionRow=Ui.row(this);
        LinearLayout protectionText=Ui.col(this);
        protectionText.addView(Ui.bold(this,"试写防误触",17,Ui.TEXT));
        protectionText.addView(Ui.text(this,"仅在本应用试写页生效",12,Ui.MUTED));
        protectionRow.addView(protectionText,new LinearLayout.LayoutParams(0,-2,1));
        Switch enabled=new Switch(this);enabled.setChecked(draft.enabled);
        enabled.setContentDescription("试写防误触");
        enabled.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.GREEN));
        enabled.setOnCheckedChangeListener((b,value)->{draft.enabled=value;markDirty();});
        protectionRow.addView(enabled);protection.addView(protectionRow);

        LinearLayout recognition=Ui.card(body);
        Ui.sectionTitle(recognition,"shield","识别策略","多特征会结合大小、形状、轨迹和触点关系");Ui.gap(recognition,12);
        recognition.addView(Ui.segments(this,new String[]{"多特征","仅大小"},draft.multiFeature?0:1,
            i->{draft.multiFeature=i==0;markDirty();render();}));
        if(draft.multiFeature) {
            Ui.gap(recognition,12);
            recognition.addView(Ui.text(this,"起笔确认时间：更长可多观察几帧，也会增加延迟。短点在抬笔时单独判断。",12,Ui.MUTED));
            int selected=draft.confirmationMs<=40?0:draft.confirmationMs<=80?1:2;
            recognition.addView(Ui.segments(this,new String[]{"40 ms","80 ms","120 ms"},selected,
                i->{draft.confirmationMs=new int[]{40,80,120}[i];markDirty();}));
            Ui.gap(recognition,8);
            recognition.addView(Ui.text(this,"最多放行一个笔尖；模糊时暂缓，抬笔后已有触点不接替。轨迹预测只是辅助。",12,Ui.MUTED));
        }

        if(draft.multiFeature) {
            LinearLayout region=Ui.card(body);
            Ui.sectionTitle(region,"hand","手掌区域记忆","持续手掌证据建立区域，断续小触点可关联");Ui.gap(region,10);
            Switch memory=new Switch(this);memory.setText("启用手掌区域记忆");memory.setChecked(draft.regionMemory);
            memory.setOnCheckedChangeListener((b,on)->{draft.regionMemory=on;markDirty();render();});region.addView(memory);
            if(draft.regionMemory) {
                Ui.gap(region,10);region.addView(Ui.text(this,"外围关联范围：较大会覆盖更多断续触点，也更容易影响邻近笔尖。",12,Ui.MUTED));
                int margin=draft.regionMarginDp<=12?0:draft.regionMarginDp<=24?1:2;
                region.addView(Ui.segments(this,new String[]{"12 dp","24 dp","36 dp"},margin,
                    i->{draft.regionMarginDp=new int[]{12,24,36}[i];markDirty();}));
                Ui.gap(region,10);region.addView(Ui.text(this,"手掌证据消失后的保留时间",12,Ui.MUTED));
                int memoryTime=draft.regionMemoryMs<=350?0:draft.regionMemoryMs<=700?1:2;
                region.addView(Ui.segments(this,new String[]{"350 ms","700 ms","1200 ms"},memoryTime,
                    i->{draft.regionMemoryMs=new int[]{350,700,1200}[i];markDirty();}));
                Switch debug=new Switch(this);debug.setText("试写时显示区域");debug.setChecked(draft.showPalmRegions);
                debug.setOnCheckedChangeListener((b,on)->{draft.showPalmRegions=on;markDirty();});region.addView(debug);
                region.addView(Ui.text(this,"灰色实框是记忆核心，虚框是关联范围；区域只提供判断依据。短点与缓慢起笔仍可能漏判。",12,Ui.MUTED));
            }
        }

        LinearLayout calibration=Ui.card(body);
        String calibrationInfo=draft.calibratedAt>0?
            (draft.calibrationSizeSeparated?"上次推荐 ":"大小重叠 · 参考 ")+draft.calibratedThreshold+" dp"+((draft.threshold!=draft.calibratedThreshold||draft.strength!=1)?" · 已微调":"")+
                "\n"+android.text.format.DateFormat.format("MM-dd HH:mm",draft.calibratedAt)+" · "+draft.calibrationDevice:
            "采集大小基线，再手掌贴屏验证识别效果";
        Ui.sectionTitle(calibration,"pen","自动校准",calibrationInfo);Ui.gap(calibration,12);
        calibration.addView(Ui.button(this,draft.calibratedAt>0?"重新自动校准":"开始自动校准",true,this::launchCalibration));

        LinearLayout threshold=Ui.card(body);
        Ui.sectionTitle(threshold,"sliders","接触大小阈值","多特征模式作为评分参考 · 单位 dp");
        Ui.gap(threshold,10);
        threshold.addView(Ui.slider(this,draft.threshold,(v,end)->{
            if(draft.threshold!=v) {draft.threshold=v;markDirty();}
        }));

        LinearLayout strength=Ui.card(body);
        Ui.sectionTitle(strength,"sliders","过滤强度","严格模式更容易漏掉较粗的笔尖"); Ui.gap(strength,12);
        strength.addView(Ui.segments(this,new String[]{"轻度","均衡","严格"},draft.strength,
            i->{draft.strength=i;markDirty();}));

        LinearLayout hand=Ui.card(body);
        Ui.sectionTitle(hand,"hand","书写习惯","多特征模式中作为较弱的位置参考");Ui.gap(hand,12);
        hand.addView(Ui.segments(this,new String[]{"右手","左手"},draft.leftHand?1:0,
            i->{draft.leftHand=i==1;markDirty();}));

        LinearLayout bubble=Ui.card(body);
        Ui.sectionTitle(bubble,"shield","最小化浮标",FloatingService.running?"浮标正在运行 · 可长按拖动":"点击下方按钮启用浮标");
        Ui.gap(bubble,10);
        bubble.addView(Ui.text(this,Settings.canDrawOverlays(this)?"悬浮窗权限已允许":"首次使用需要允许“显示在其他应用上层”",12,Ui.MUTED));
        if(FloatingService.running) {
            Ui.gap(bubble,10);
            bubble.addView(Ui.button(this,"停止浮标",false,()->{
                stopService(new Intent(this,FloatingService.class));FloatingService.running=false;render();
            }));
        }

        LinearLayout profiles=Ui.card(body);
        Ui.sectionTitle(profiles,"folder","我的配置","保存不同平板、不同笔的参数"); Ui.gap(profiles,10);
        profiles.addView(Ui.button(this,"管理配置",false,()->navigate("profiles")));

        LinearLayout test=Ui.card(body);
        Ui.sectionTitle(test,"pen","试写与触点检测","观察触点状态、大小与识别评分"); Ui.gap(test,10);
        test.addView(Ui.button(this,"进入试写",false,()->navigate("test")));
        Ui.gap(body,2);
        body.addView(Ui.text(this,"v0.4 时序与手掌区域体验版\n多特征识别与大小过滤仅在本应用画布生效。浮标可以在其他 App 上调参，但本版尚未过滤其他 App 的触摸。",12,Ui.MUTED));

        Ui.gap(root,10);
        TextView note=Ui.text(this,"保存后，下次打开恢复上次配置",12,Ui.MUTED);
        note.setGravity(Gravity.CENTER);root.addView(note);Ui.gap(root,8);
        LinearLayout actions=Ui.row(this);
        Button save=Ui.button(this,"保存参数",false,()->{if(saveDraft())Toast.makeText(this,"参数已保存",Toast.LENGTH_SHORT).show();});
        LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(0,-2,1);first.rightMargin=dp(8);
        actions.addView(save,first);
        actions.addView(Ui.button(this,"保存并最小化",true,()->{if(saveDraft())requestBubble();}),
            new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions);
    }
    private void showProfiles() {
        saveState=null;toolbar("我的配置");
        LinearLayout body=scrollBody();
        TextView status=Ui.badge(this,"配置保存在本机",false);body.addView(status);Ui.gap(body,18);
        String active=store.active().id;
        for(Profile p:store.list()) {
            LinearLayout card=Ui.card(body);
            LinearLayout title=Ui.row(this);
            title.addView(Ui.heading(this,p.name,22),new LinearLayout.LayoutParams(0,-2,1));
            if(p.id.equals(active)) title.addView(Ui.badge(this,"当前使用",false));
            card.addView(title);Ui.gap(card,16);
            detail(card,"接触大小阈值",p.threshold+" dp");
            detail(card,"过滤强度",p.strengthName());
            detail(card,"识别策略",p.multiFeature?"多特征 · "+p.confirmationMs+" ms":"仅大小");
            if(p.calibratedAt>0)detail(card,"上次校准推荐",p.calibratedThreshold+" dp");
            if(p.multiFeature)detail(card,"手掌区域",p.regionMemory?p.regionMarginDp+" dp / "+p.regionMemoryMs+" ms":"关闭");
            detail(card,"书写习惯",p.leftHand?"左手":"右手");Ui.gap(card,14);
            LinearLayout actions=Ui.row(this);
            addWeighted(actions,Ui.button(this,"重命名",false,()->nameDialog("重命名",p.name,name->{
                p.name=name;if(store.save(p,false))render();else saveError();
            })),true);
            addWeighted(actions,Ui.button(this,"复制",false,()->nameDialog("复制配置",p.name+" 副本",name->{
                Profile copy=p.copy();copy.id=UUID.randomUUID().toString();copy.name=name;
                if(store.save(copy,false))render();else saveError();
            })),true);
            addWeighted(actions,Ui.button(this,p.id.equals(active)?"已使用":"使用",true,()->{
                if(store.activate(p)){draft=store.active();render();}else saveError();
            }),false);
            card.addView(actions);
            card.setOnLongClickListener(v->{
                if(store.list().size()<=1) {Toast.makeText(this,"至少保留一套配置",Toast.LENGTH_SHORT).show();return true;}
                new AlertDialog.Builder(this).setTitle("删除“"+p.name+"”？")
                    .setMessage("只删除这套本机参数配置。")
                    .setPositiveButton("删除",(d,w)->{if(store.delete(p.id)){draft=store.active();render();}else saveError();})
                    .setNegativeButton("取消",null).show(); return true;
            });
        }
        body.addView(Ui.button(this,"＋ 新建配置",false,()->nameDialog("新建配置","新配置",name->{
            if(store.save(new Profile(UUID.randomUUID().toString(),name),false))render();else saveError();
        })));Ui.gap(body,18);
        body.addView(Ui.text(this,"关闭界面后保留设置。长按配置卡片可删除。\n清除应用数据或卸载应用会删除这些本机配置。",12,Ui.MUTED));
    }
    private void detail(LinearLayout card,String key,String value) {
        LinearLayout line=Ui.row(this);line.setPadding(0,dp(8),0,dp(8));
        line.addView(Ui.text(this,key,15,Ui.TEXT),new LinearLayout.LayoutParams(0,-2,1));
        line.addView(Ui.bold(this,value,16,Ui.DEEP));card.addView(line);
    }
    private void addWeighted(LinearLayout row,View button,boolean margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(margin)p.rightMargin=dp(7);
        row.addView(button,p);
    }
    interface NameResult { void done(String name); }
    private void nameDialog(String title,String initial,NameResult result) {
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(initial);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});input.selectAll();
        LinearLayout wrap=Ui.col(this);wrap.setPadding(dp(24),dp(8),dp(24),0);wrap.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(wrap)
            .setPositiveButton("保存",null).setNegativeButton("取消",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String name=input.getText().toString().trim();
            if(name.isEmpty()){input.setError("请输入配置名称");return;}
            result.done(name);dialog.dismiss();
        }));dialog.show();
    }
    private void saveError() {Toast.makeText(this,"未能保存，请重试",Toast.LENGTH_LONG).show();}
    private void requestBubble() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED && !askedNotification) {
            askedNotification=true;requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},101);return;
        }
        if(!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this).setTitle("允许显示小浮标")
                .setMessage("仅显示可拖动的小浮标或快捷面板。浮标之外不设置触摸遮罩。")
                .setPositiveButton("去允许",(d,w)->{
                    pendingMinimize=true;
                    try {startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
                    catch(ActivityNotFoundException e) {
                        pendingMinimize=false;
                        Toast.makeText(this,"请在系统设置中为笔尖开启悬浮窗权限",Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton("稍后",null).show();
            return;
        }
        startBubble();
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(requestCode==101)requestBubble();
    }
    private void startBubble() {
        try {
            startForegroundService(new Intent(this,FloatingService.class));
            moveTaskToBack(true);
        } catch(RuntimeException e) {
            Toast.makeText(this,"浮标启动失败，可在系统设置检查权限后重试",Toast.LENGTH_LONG).show();
        }
    }
    private void showTest() {
        saveState=null;toolbar("试写与触点检测");
        TextView note=Ui.text(this,"本页使用保存的识别策略；不会控制其他 App。参数改变会取消当前接触。",12,Ui.MUTED);
        root.addView(note);Ui.gap(root,8);
        TextView data=Ui.text(this,"用笔尖、手指或手掌接触画布，查看数据",13,Ui.DEEP);
        data.setPadding(dp(12),dp(8),dp(12),dp(8));data.setBackground(Ui.shape(this,Ui.PALE,12,0));root.addView(data);Ui.gap(root,8);
        TestCanvas canvas=new TestCanvas(this,data);
        canvas.setBackground(Ui.shape(this,Ui.CARD,12,Ui.BORDER));
        root.addView(canvas,new LinearLayout.LayoutParams(-1,0,1));Ui.gap(root,10);
        LinearLayout controls=Ui.row(this);
        addWeighted(controls,Ui.button(this,"撤销",false,canvas::undo),true);
        addWeighted(controls,Ui.button(this,"清空",false,()->new AlertDialog.Builder(this).setTitle("清空试写内容？")
            .setMessage("试写画布不作为正式笔记保存。")
            .setPositiveButton("清空",(d,w)->canvas.clear()).setNegativeButton("取消",null).show()),true);
        addWeighted(controls,Ui.button(this,"调整参数",true,()->navigate("settings")),false);
        root.addView(controls);
        Ui.gap(root,8);root.addView(Ui.text(this,"试写内容不保存。灰框为手掌记忆区，虚框为关联区；橙色暂缓，绿色笔尖。区域会消退。",11,Ui.MUTED));
    }
    private void launchCalibration() {
        leaveDraft(()->startActivity(new Intent(this,CalibrationActivity.class)));
    }
    private void showMenu() {
        String[] actions={"试写与触点检测","我的配置","停止浮标","关于此版本","自动校准"};
        new AlertDialog.Builder(this).setItems(actions,(d,i)->{
            if(i==0)navigate("test");
            if(i==1)navigate("profiles");
            if(i==2){stopService(new Intent(this,FloatingService.class));FloatingService.running=false;Toast.makeText(this,"浮标已停止",Toast.LENGTH_SHORT).show();render();}
            if(i==4)launchCalibration();
            if(i==3)new AlertDialog.Builder(this).setTitle("笔尖 0.4.0 · 时序与区域记忆体验版")
                .setMessage("已实现：240 ms 时序窗口、统一采样、邻近触点特征、可衰减手掌区域记忆、笔画内锁定、待确认笔迹缓存与撤回、三步大小基线校准、本机参数保存、配置管理和浮标。\n\n防误触范围：只在本应用试写与校准预览画布中生效。多特征策略为实验性规则，不保证所有设备和触控笔均能区分。其他笔记 App 的触摸尚未过滤。\n\n不会创建全屏触摸遮罩。浮标可以从通知栏停止；本版不申请无障碍、网络或存储权限。")
                .setPositiveButton("知道了",null).show();
        }).show();
    }
    @Override public void onBackPressed() {
        if(!page.equals("settings"))navigate("settings");
        else leaveDraft(this::finish);
    }
}