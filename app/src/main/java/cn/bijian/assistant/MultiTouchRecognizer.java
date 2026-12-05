package cn.bijian.assistant;

import java.util.*;

/**
 * Deterministic, experimental touch classifier. Scores are heuristic evidence, NOT probabilities.
 * Coordinates and contact axes are in dp. All pointers in a timestamp are scored together.
 * At most one track is accepted; pending input must remain buffered by the drawing view.
 */
public final class MultiTouchRecognizer {
    public static final int NONE=-1;
    public enum Decision { PENDING, ACCEPT, REJECT }
    public static final class Config {
        public final float threshold,pen95;
        public final int strength,confirmationMs;
        public final boolean leftHand;
        public Config(int threshold,int strength,int confirmationMs,boolean leftHand,double pen95) {
            this.strength=Math.max(0,Math.min(2,strength));
            this.threshold=Math.max(1,Math.min(120,threshold))*(this.strength==0?1.2f:this.strength==2?0.8f:1f);
            this.confirmationMs=Math.max(40,Math.min(160,confirmationMs));
            this.leftHand=leftHand;
            this.pen95=Double.isFinite(pen95)&&pen95>0?(float)pen95:0;
        }
    }
    public static final class Input {
        public final int id;
        public final float x,y,major,minor;
        public final boolean stylus;
        public Input(int id,float x,float y,float major,float minor,boolean stylus) {
            this.id=id;this.x=x;this.y=y;this.major=major;this.minor=minor;this.stylus=stylus;
        }
    }
    private static final class Track {
        int id,neighbors,coMoving;
        long start,last=-1,largeSince=-1,weakSince=-1;
        float x,y,startX,startY,major,minor,vx,vy,path,maxDisplacement,smooth=.5f,score;
        boolean stylus,blocked,knownSize;
        Decision decision=Decision.PENDING;
        String reason="等待轨迹";
    }
    private static final class PalmMemory {
        float x,y;long time;
        PalmMemory(float x,float y,long time){this.x=x;this.y=y;this.time=time;}
    }
    private final Config config;
    private final TreeMap<Integer,Track> tracks=new TreeMap<>();
    private final ArrayDeque<PalmMemory> palms=new ArrayDeque<>();
    private int owner=NONE;
    private long lastFrame=-1,previousEnd=-1;
    private float previousX,previousY;
    public MultiTouchRecognizer(Config config){this.config=config;}
    public int owner(){return owner;}
    public int activeCount(){return tracks.size();}
    public Decision decision(int id){Track t=tracks.get(id);return t==null?Decision.PENDING:t.decision;}
    public String reason(int id){Track t=tracks.get(id);return t==null?"等待接触":t.reason;}
    public float score(int id){Track t=tracks.get(id);return t==null?0:t.score;}
    public boolean knownSize(int id){Track t=tracks.get(id);return t!=null&&t.knownSize;}
    public void reset(){tracks.clear();palms.clear();owner=NONE;lastFrame=-1;previousEnd=-1;}

    /** Call once per full historical/current frame. endingId is only used to preserve short dots. */
    public void frame(long time,List<Input> inputs,int endingId) {
        if(time<lastFrame)return;
        lastFrame=time;
        while(!palms.isEmpty()&&time-palms.peekFirst().time>700)palms.removeFirst();
        for(Input input:inputs) {
            if(!Float.isFinite(input.x)||!Float.isFinite(input.y))continue;
            Track t=tracks.get(input.id);
            if(t==null) {
                t=new Track();t.id=input.id;t.start=time;t.startX=input.x;t.startY=input.y;
                t.blocked=owner!=NONE;tracks.put(t.id,t);
            }
            update(t,input,time);
        }
        for(Track t:tracks.values())score(t,time,t.id==endingId);
        // A hardware-identified pen takes priority, but still only one is selected.
        Track nativePen=null;
        for(Track t:tracks.values())if(t.stylus&&(nativePen==null||t.id==owner))nativePen=t;
        if(nativePen!=null) {
            if(owner!=NONE&&owner!=nativePen.id)reject(tracks.get(owner),"硬件笔优先");
            accept(nativePen);return;
        }
        Track locked=tracks.get(owner);
        if(locked!=null) {
            boolean strongPalm=locked.largeSince>=0&&time-locked.largeSince>=40;
            boolean groupPalm=locked.coMoving>=2&&locked.score<cutoff()-.7f;
            if(groupPalm) {if(locked.weakSince<0)locked.weakSince=time;}
            else locked.weakSince=-1;
            if(strongPalm||(locked.weakSince>=0&&time-locked.weakSince>=config.confirmationMs)) {
                reject(locked,"后续证据为手掌，撤回本笔");owner=NONE;
            } else {
                locked.decision=Decision.ACCEPT;locked.reason="笔尖已锁定";
            }
            return; // No automatic handoff to contacts already on screen.
        }
        Track best=null;float runner=-Float.MAX_VALUE;
        for(Track t:tracks.values()) {
            if(t.decision==Decision.REJECT||t.blocked)continue;
            if(t.largeSince>=0&&time-t.largeSince>=40) {reject(t,"接触持续过大");continue;}
            if(best==null||t.score>best.score) {
                if(best!=null)runner=Math.max(runner,best.score);
                best=t;
            } else runner=Math.max(runner,t.score);
        }
        if(best==null)return;
        long age=time-best.start;
        boolean dot=best.id==endingId&&age>=20&&age<=450&&best.knownSize&&
            best.major<=config.threshold&&aspect(best)<2.4f&&best.maxDisplacement<2;
        boolean motion=best.maxDisplacement>=2&&best.path>=2&&age>=config.confirmationMs;
        float margin=config.strength==0?.45f:config.strength==2?.85f:.65f;
        boolean shortStroke=best.id==endingId&&age>=20&&best.maxDisplacement>=2;
        if((dot||motion||shortStroke)&&best.score>=cutoff()&&best.score-runner>=margin)accept(best);
        else best.reason=best.score-runner<margin?"多个候选接近，暂缓落笔":
            !best.knownSize?"大小缺失，等待独立运动证据":"证据不足，暂缓落笔";
    }
    private void update(Track t,Input p,long time) {
        t.stylus=p.stylus;
        if(time<=t.last)return; // Duplicate timestamps must not manufacture motion or confidence.
        if(t.last>=0) {
            long dt=time-t.last;
            float dx=p.x-t.x,dy=p.y-t.y;
            float vx=dx*1000f/dt,vy=dy*1000f/dt;
            float oldSpeed=(float)Math.hypot(t.vx,t.vy),speed=(float)Math.hypot(vx,vy);
            if(oldSpeed>5&&speed>5) {
                float dot=(t.vx*vx+t.vy*vy)/(oldSpeed*speed);
                t.smooth=.65f*t.smooth+.35f*Math.max(0,dot);
            }
            t.vx=vx;t.vy=vy;t.path+=(float)Math.hypot(dx,dy);
        }
        t.x=p.x;t.y=p.y;t.last=time;
        t.maxDisplacement=Math.max(t.maxDisplacement,distance(t.x,t.y,t.startX,t.startY));
        t.knownSize=Float.isFinite(p.major)&&p.major>0;
        if(t.knownSize) {
            t.major=t.major<=0?p.major:.65f*t.major+.35f*p.major;
            // Require sustained raw evidence; one large sensor spike cannot erase a stroke.
            if(p.major>config.threshold*1.65f) {if(t.largeSince<0)t.largeSince=time;}
            else t.largeSince=-1;
        } else {t.major=0;t.largeSince=-1;}
        t.minor=Float.isFinite(p.minor)&&p.minor>0?p.minor:0;
    }
    private void score(Track t,long time,boolean ending) {
        t.neighbors=0;t.coMoving=0;
        float handX=0;
        for(Track other:tracks.values()) {
            if(other==t||distance(t.x,t.y,other.x,other.y)>90)continue;
            t.neighbors++;handX+=other.x;
            float a=(float)Math.hypot(t.vx,t.vy),b=(float)Math.hypot(other.vx,other.vy);
            if(a>15&&b>15&&Math.hypot(t.vx-other.vx,t.vy-other.vy)<Math.max(a,b)*.4)t.coMoving++;
        }
        float s=.5f;
        if(t.knownSize) {
            float ratio=t.major/config.threshold;
            s+=ratio<=1?1.5f:-.8f-2*(ratio-1);
            if(config.pen95>0)s+=t.major<=config.pen95*1.2f?.6f:t.major>config.pen95*1.8f?-.4f:0;
        }
        if(aspect(t)>2.4f)s-=.65f;
        if(t.maxDisplacement>=2&&t.path>=2)s+=1.1f;
        if(t.maxDisplacement>=6)s+=.6f;
        if(t.path>=3)s+=.35f*t.smooth; // Direction changes never directly reject a stroke.
        if(t.maxDisplacement<2&&time-t.start>160)s-=.8f;
        // A single neighbor is common for a real pen; a cluster/co-motion is stronger evidence.
        if(t.neighbors>=2)s-=Math.min(3,t.neighbors)*.55f;
        s-=Math.min(2,t.coMoving)*.9f;
        for(PalmMemory palm:palms)if(distance(t.x,t.y,palm.x,palm.y)<24) {s-=.6f;break;}
        if(previousEnd>=0&&time-previousEnd<900&&distance(t.x,t.y,previousX,previousY)<80)s+=.3f;
        if(t.neighbors>0) {
            float dx=t.x-handX/t.neighbors;
            if(config.leftHand?dx>15:dx< -15)s+=.15f; // Weak preference only, never an exclusion zone.
        }
        if(ending&&time-t.start>=20&&time-t.start<=450&&t.knownSize&&
                t.major<=config.threshold&&aspect(t)<2.4f&&t.maxDisplacement<2&&noDotCompetitor(t))s+=1.1f;
        t.score=s;
        if(t.blocked) {
            if(t.decision!=Decision.REJECT)t.reason="已有笔尖，本触点不接替";
            t.decision=Decision.REJECT;
        }
    }
    private boolean noDotCompetitor(Track t) {
        for(Track other:tracks.values())if(other!=t&&!other.blocked&&other.decision!=Decision.REJECT&&
            other.knownSize&&other.major<=config.threshold)return false;
        return true;
    }
    private float cutoff(){return config.strength==0?2.1f:config.strength==2?2.9f:2.5f;}
    private static float aspect(Track t){return t.major>0&&t.minor>0?Math.max(t.major,t.minor)/Math.min(t.major,t.minor):1;}
    private static float distance(float x,float y,float xx,float yy){return(float)Math.hypot(x-xx,y-yy);}
    private void accept(Track t) {
        owner=t.id;t.blocked=false;t.decision=Decision.ACCEPT;t.reason=t.stylus?"硬件笔尖":"笔尖已锁定";
        for(Track other:tracks.values())if(other!=t) {
            other.blocked=true;other.decision=Decision.REJECT;other.reason="已有笔尖，本触点不接替";
        }
    }
    private void reject(Track t,String why) {
        if(t==null)return;
        t.decision=Decision.REJECT;t.blocked=true;t.reason=why;
    }
    /** Remove lifted/cancelled contact. IDs can be reused only after this call. */
    public void end(int id,long time,boolean cancelled) {
        Track t=tracks.remove(id);if(t==null)return;
        if(owner==id) {
            owner=NONE;
            if(!cancelled){previousEnd=time;previousX=t.x;previousY=t.y;}
        } else if(!cancelled&&(t.blocked||t.largeSince>=0)) {
            palms.addLast(new PalmMemory(t.x,t.y,time));
            while(palms.size()>32)palms.removeFirst();
        }
    }
}
