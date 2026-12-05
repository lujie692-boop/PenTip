package cn.bijian.assistant;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.content.res.Configuration;
import java.util.Locale;

public final class FloatingService extends Service implements android.content.SharedPreferences.OnSharedPreferenceChangeListener {
    public static volatile boolean running;
    private static final String CHANNEL="floating_controls";
    private static final int NOTIFICATION=10;
    private WindowManager manager;
    private View overlay;
    private WindowManager.LayoutParams params;
    private ProfileStore store;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int bubbleX,bubbleY;
    private boolean expanded;
    private TextView panelState;
    private Button pause;

    private float startX,startY;
    private int originalX,originalY;
    private boolean dragging,moved;
    private Runnable holdTask;
    private final Runnable refreshTask=()->{
        if(expanded) {
            // Rebuild only when another screen changes the profile, never during slider dragging.
            showPanel();
        } else if(overlay!=null) overlay.setAlpha(store.active().enabled?1f:0.7f);
        updateNotification();
    };

    @Override public void onCreate() {
        super.onCreate();store=new ProfileStore(this);
        manager=(WindowManager)getSystemService(WINDOW_SERVICE);
        store.prefs.registerOnSharedPreferenceChangeListener(this);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"笔尖浮标",NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("浮标运行状态与停止入口");
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        String action=intent==null?null:intent.getAction();
        if("stop".equals(action)) {stopSelf();return START_NOT_STICKY;}
        if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        try {
            if(Build.VERSION.SDK_INT>=34)startForeground(NOTIFICATION,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NOTIFICATION,notification());
            if(overlay==null) {
                int[] area=screen();
                int size=OverlayGeometry.bubbleSize(area[0],area[1],density());
                bubbleX=OverlayGeometry.clamp(store.prefs.getInt("bubble_x",area[0]-size-dp(12)),size,area[0]);
                bubbleY=OverlayGeometry.clamp(store.prefs.getInt("bubble_y",area[1]/3),size,area[1]);
                showBubble();
            }
            running=overlay!=null;
        } catch(RuntimeException e) {failAndStop();}
        return START_NOT_STICKY;
    }
    private float density(){return getResources().getDisplayMetrics().density;}
    private int dp(float v){return Ui.dp(this,v);}
    private int[] screen() {
        android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(metrics);
        return new int[]{metrics.widthPixels,metrics.heightPixels};
    }
    @android.annotation.SuppressLint("RtlHardcoded") // Saved positions use physical left-origin pixels.
    private WindowManager.LayoutParams boundedParams(int width,int height) {
        // Deliberately NO MATCH_PARENT, no transparent full-screen capture window.
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
            PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT; return p;
    }
    private void removeOverlay() {
        if(overlay!=null) {
            try {manager.removeView(overlay);}catch(IllegalArgumentException ignored){}
            overlay=null;
        }
        panelState=null;pause=null;
    }
    private void install(View view,WindowManager.LayoutParams layout) {
        removeOverlay();overlay=view;params=layout;
        try {manager.addView(overlay,params);running=true;}
        catch(RuntimeException e) {overlay=null;failAndStop();}
    }
    private void showBubble() {
        expanded=false;int[] area=screen();
        int size=OverlayGeometry.bubbleSize(area[0],area[1],density());
        bubbleX=OverlayGeometry.clamp(bubbleX,size,area[0]);
        bubbleY=OverlayGeometry.clamp(bubbleY,size,area[1]);
        FrameLayout bubble=new FrameLayout(this) {
            @Override public boolean performClick() { return super.performClick(); }
        };
        bubble.setPadding(dp(7),dp(7),dp(7),dp(7));
        bubble.setBackground(Ui.shape(this,Ui.GREEN,26,0));bubble.setElevation(dp(4));
        Ui.Icon shield=new Ui.Icon(this,"shield",Color.WHITE);
        bubble.addView(shield,new FrameLayout.LayoutParams(-1,-1));
        bubble.setContentDescription("笔尖浮标，点击展开，长按拖动");
        bubble.setFocusable(true);bubble.setOnClickListener(v->showPanel());
        bubble.setAlpha(store.active().enabled?1f:0.7f);
        bubble.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX=e.getRawX();startY=e.getRawY();originalX=bubbleX;originalY=bubbleY;
                    dragging=false;moved=false;
                    holdTask=()->{dragging=true;v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);};
                    handler.postDelayed(holdTask,ViewConfiguration.getLongPressTimeout());return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getRawX()-startX,dy=e.getRawY()-startY;
                    if(Math.hypot(dx,dy)>ViewConfiguration.get(this).getScaledTouchSlop())moved=true;
                    if(dragging&&overlay==bubble) {
                        int[] bounds=screen();
                        bubbleX=OverlayGeometry.clamp(originalX+Math.round(dx),size,bounds[0]);
                        bubbleY=OverlayGeometry.clamp(originalY+Math.round(dy),size,bounds[1]);
                        params.x=bubbleX;params.y=bubbleY;
                        try{manager.updateViewLayout(bubble,params);}catch(RuntimeException ex){failAndStop();}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if(holdTask!=null)handler.removeCallbacks(holdTask);
                    if(dragging)store.prefs.edit().putInt("bubble_x",bubbleX).putInt("bubble_y",bubbleY).apply();
                    else if(!moved)v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if(holdTask!=null)handler.removeCallbacks(holdTask);return true;
                default:return true;
            }
        });
        WindowManager.LayoutParams layout=boundedParams(size,size);layout.x=bubbleX;layout.y=bubbleY;
        install(bubble,layout);
    }
    private void showPanel() {
        if(!Settings.canDrawOverlays(this)){stopSelf();return;}
        expanded=true;Profile current=store.active();int[] area=screen();
        LinearLayout content=Ui.col(this);content.setPadding(dp(16),dp(12),dp(16),dp(12));
        content.setBackground(Ui.shape(this,Ui.CARD,18,Ui.BORDER));
        LinearLayout header=Ui.row(this);
        header.addView(Ui.heading(this,"笔尖",21),new LinearLayout.LayoutParams(0,-2,1));
        View close=Ui.iconButton(this,"down","收起面板",this::showBubble);
        header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));content.addView(header);
        content.addView(Ui.text(this,"快捷调参 · 其他 App 尚未过滤",11,Ui.MUTED));
        content.addView(Ui.text(this,current.multiFeature?"多特征 · "+current.confirmationMs+" ms"+(current.regionMemory?" · 区域记忆":""):"仅大小模式",12,Ui.DEEP));Ui.gap(content,12);
        content.addView(Ui.bold(this,"接触大小阈值",14,Ui.TEXT));
        content.addView(Ui.slider(this,current.threshold,(value,end)->{
            if(!end){if(panelState!=null)panelState.setText("松手后保存");return;}
            Profile p=store.active();p.threshold=value;saveFromPanel(p);
        }));
        Ui.gap(content,8);
        content.addView(Ui.segments(this,new String[]{"轻度","均衡","严格"},current.strength,i->{
            Profile p=store.active();p.strength=i;saveFromPanel(p);
        }));Ui.gap(content,10);
        panelState=Ui.text(this,"参数已保存",12,Ui.DEEP);content.addView(panelState);
        Ui.gap(content,12);
        pause=Ui.button(this,current.enabled?"暂停试写保护":"恢复试写保护",false,()->{
            Profile p=store.active();p.enabled=!p.enabled;
            if(saveFromPanel(p)&&pause!=null)pause.setText(p.enabled?"暂停试写保护":"恢复试写保护");
        });
        content.addView(pause);Ui.gap(content,8);
        LinearLayout actions=Ui.row(this);
        Button settings=Ui.button(this,"打开设置",true,()->{
            showBubble();
            startActivity(new Intent(this,MainActivity.class).putExtra("open_settings",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        });
        LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(0,-2,1);first.rightMargin=dp(8);
        actions.addView(settings,first);
        actions.addView(Ui.button(this,"停止浮标",false,this::stopSelf),new LinearLayout.LayoutParams(0,-2,1));
        content.addView(actions);
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(Ui.shape(this,Ui.CARD,18,Ui.BORDER));scroll.setElevation(dp(4));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        int width=OverlayGeometry.panelWidth(area[0],density());
        int maxHeight=Math.max(1,area[1]-dp(32));
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight,View.MeasureSpec.AT_MOST));
        int height=Math.min(maxHeight,scroll.getMeasuredHeight());
        WindowManager.LayoutParams layout=boundedParams(width,height);
        layout.x=OverlayGeometry.clamp(bubbleX,width,area[0]);
        layout.y=OverlayGeometry.clamp(bubbleY,height,area[1]);
        install(scroll,layout);
        // install clears references belonging to the previous panel only.
        panelState=findPanelStatus(content);
        pause=findPauseButton(content);
    }
    private TextView findPanelStatus(LinearLayout content) {
        for(int i=0;i<content.getChildCount();i++) {
            View v=content.getChildAt(i);
            if(v instanceof TextView && !(v instanceof Button) && ((TextView)v).getText().toString().equals("参数已保存"))return(TextView)v;
        }
        return null;
    }
    private Button findPauseButton(LinearLayout content) {
        for(int i=0;i<content.getChildCount();i++) {
            View v=content.getChildAt(i);
            if(v instanceof Button && ((Button)v).getText().toString().contains("试写保护"))return(Button)v;
        }
        return null;
    }
    private boolean panelSaving;
    private boolean saveFromPanel(Profile p) {
        panelSaving=true;
        boolean saved=store.save(p,true);
        panelSaving=false;
        if(panelState!=null)panelState.setText(saved?"参数已保存":"保存失败，请重试");
        if(!saved)Toast.makeText(this,"参数未能保存",Toast.LENGTH_LONG).show();
        updateNotification();return saved;
    }
    private Notification notification() {
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).putExtra("open_settings",true),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,FloatingService.class).setAction("stop"),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("笔尖浮标正在运行")
            .setContentText("快捷调参可用；跨应用触摸过滤未启用")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(new Notification.Action.Builder(R.drawable.ic_notification,"停止浮标",stop).build()).build();
    }
    private void updateNotification() {
        if(running && (Build.VERSION.SDK_INT<33 ||
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
        }
    }
    @Override public void onSharedPreferenceChanged(android.content.SharedPreferences prefs,String key) {
        if(!panelSaving && ("profiles".equals(key)||"active".equals(key))) {
            handler.removeCallbacks(refreshTask);handler.post(refreshTask);
        }
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if(holdTask!=null)handler.removeCallbacks(holdTask);
        if(overlay!=null){if(expanded)showPanel();else showBubble();}
    }
    private void failAndStop() {
        Toast.makeText(this,"浮标已停止，请检查悬浮窗权限",Toast.LENGTH_LONG).show();stopSelf();
    }
    @Override public void onDestroy() {
        running=false;handler.removeCallbacksAndMessages(null);
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(this);
        removeOverlay();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}