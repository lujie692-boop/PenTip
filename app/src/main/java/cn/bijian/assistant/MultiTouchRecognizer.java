package cn.bijian.assistant;

import java.util.*;

/**
 * Experimental fixed-rule classifier. Scores are evidence, not probabilities.
 * Independently implemented temporal/neighbor features and decaying palm-region memory.
 * Coordinates and axes are dp. Frame inputs must include all active contacts.
 */
public final class MultiTouchRecognizer {
    public static final int NONE=-1;
    public enum Decision { PENDING, ACCEPT, REJECT }
    public static final class Config {
        public final float threshold,pen95;
        public final int strength,confirmationMs,regionMarginDp,regionMemoryMs;
        public final boolean leftHand,regionMemory;
        public Config(int threshold,int strength,int confirmationMs,boolean leftHand,double pen95) {
            this(threshold,strength,confirmationMs,leftHand,pen95,true,24,700);
        }
        public Config(int threshold,int strength,int confirmationMs,boolean leftHand,double pen95,
                boolean regionMemory,int regionMarginDp,int regionMemoryMs) {
            this.strength=Math.max(0,Math.min(2,strength));
            this.threshold=Math.max(1,Math.min(120,threshold))*(this.strength==0?1.2f:this.strength==2?.8f:1f);
            this.confirmationMs=Math.max(40,Math.min(160,confirmationMs));
            this.leftHand=leftHand;this.pen95=Double.isFinite(pen95)&&pen95>0?(float)pen95:0;
            this.regionMemory=regionMemory;this.regionMarginDp=Math.max(8,Math.min(40,regionMarginDp));
            this.regionMemoryMs=Math.max(300,Math.min(1500,regionMemoryMs));
        }
    }
    public static final class Input {
        public final int id;public final float x,y,major,minor;public final boolean stylus;
        public Input(int id,float x,float y,float major,float minor,boolean stylus){
            this.id=id;this.x=x;this.y=y;this.major=major;this.minor=minor;this.stylus=stylus;
        }
    }
    private static final class Track {
        int id,neighbors,coMoving;
        long source,start,last=-1,largeSince=-1,weakSince=-1;
        float x,y,startX,startY,major,minor,vx,vy,path,maxDisplacement,smooth=.5f,score;
        float nearest=Float.POSITIVE_INFINITY,largest,regionEvidence;
        boolean stylus,blocked,knownSize,palmConfirmed;
        final TouchHistory history=new TouchHistory();
        TouchHistory.Summary window=new TouchHistory.Summary();
        Decision decision=Decision.PENDING;
        String reason="等待轨迹";
    }
    private final Config config;
    private final TreeMap<Integer,Track> tracks=new TreeMap<>();
    private final PalmRegionTracker regions;
    private List<PalmRegionTracker.Region> regionFrame=Collections.emptyList();
    private int owner=NONE,sessionContacts;
    private long lastFrame=-1,previousEnd=-1,nextSource=1;
    private float previousX,previousY,boundsWidth,boundsHeight;
    public MultiTouchRecognizer(Config config){
        this.config=config;regions=new PalmRegionTracker(config.regionMarginDp,config.regionMemoryMs);
    }
    public int owner(){return owner;}
    public int activeCount(){return tracks.size();}
    public Decision decision(int id){Track t=tracks.get(id);return t==null?Decision.PENDING:t.decision;}
    public String reason(int id){Track t=tracks.get(id);return t==null?"等待接触":t.reason;}
    public float score(int id){Track t=tracks.get(id);return t==null?0:t.score;}
    public boolean knownSize(int id){Track t=tracks.get(id);return t!=null&&t.knownSize;}
    public int windowSamples(int id){Track t=tracks.get(id);return t==null?0:t.window.samples;}
    public float nearestNeighbor(int id){Track t=tracks.get(id);return t==null?Float.POSITIVE_INFINITY:t.nearest;}
    public float largestNeighbor(int id){Track t=tracks.get(id);return t==null?0:t.largest;}
    public List<PalmRegionTracker.Region> palmRegions(long time){
        return config.regionMemory?regions.regions(time):Collections.emptyList();
    }
    public void setBounds(float width,float height){
        boundsWidth=Float.isFinite(width)?Math.max(0,width):0;
        boundsHeight=Float.isFinite(height)?Math.max(0,height):0;
    }
    public void reset(){
        tracks.clear();regions.reset();regionFrame=Collections.emptyList();
        owner=NONE;lastFrame=-1;previousEnd=-1;sessionContacts=0;
    }

    public void frame(long time,List<Input> inputs,int endingId) {
        if(time<lastFrame)return;
        if(tracks.isEmpty()&&lastFrame>=0&&time-lastFrame>900)sessionContacts=0;
        lastFrame=time;
        // Sort new IDs as well, so source allocation/group construction does not depend on input order.
        TreeMap<Integer,Input> ordered=new TreeMap<>();
        for(Input p:inputs)if(p.id>=0&&Float.isFinite(p.x)&&Float.isFinite(p.y))ordered.put(p.id,p);
        for(Input input:ordered.values()) {
            Track t=tracks.get(input.id);
            if(t==null) {
                t=new Track();t.id=input.id;t.source=nextSource++;t.start=time;t.startX=input.x;t.startY=input.y;
                t.blocked=owner!=NONE;tracks.put(t.id,t);sessionContacts++;
            }
            update(t,input,time);t.window=t.history.summary();
        }
        for(Track t:tracks.values())neighborhood(t);
        Track nativePen=null;
        for(Track t:tracks.values())if(t.stylus&&(nativePen==null||t.id==owner))nativePen=t;
        updateRegions(time,nativePen);
        for(Track t:tracks.values())score(t,time,t.id==endingId);
        if(nativePen!=null) {
            if(owner!=NONE&&owner!=nativePen.id)reject(tracks.get(owner),"硬件笔优先");
            accept(nativePen);return;
        }
        Track locked=tracks.get(owner);
        if(locked!=null) {
            boolean strongPalm=locked.largeSince>=0&&time-locked.largeSince>=40;
            boolean groupPalm=locked.coMoving>=2&&locked.window.usable()&&locked.score<cutoff()-.7f;
            if(groupPalm){if(locked.weakSince<0)locked.weakSince=time;}else locked.weakSince=-1;
            if(strongPalm||(locked.weakSince>=0&&time-locked.weakSince>=config.confirmationMs)) {
                reject(locked,"后续证据为手掌，撤回本笔");locked.palmConfirmed=true;owner=NONE;
            } else {locked.decision=Decision.ACCEPT;locked.reason="笔尖已锁定";}
            return;
        }
        Track best=null;float runner=-Float.MAX_VALUE;
        for(Track t:tracks.values()) {
            if(t.palmConfirmed){reject(t,"持续手掌证据");continue;}
            if(t.decision==Decision.REJECT||t.blocked)continue;
            if(best==null||t.score>best.score){
                if(best!=null)runner=Math.max(runner,best.score);best=t;
            } else runner=Math.max(runner,t.score);
        }
        if(best==null)return;
        long age=time-best.start;
        boolean dot=best.id==endingId&&age>=20&&age<=450&&best.knownSize&&
            best.major<=config.threshold&&aspect(best)<2.4f&&best.maxDisplacement<2;
        boolean motion=best.maxDisplacement>=2&&best.path>=2&&age>=config.confirmationMs;
        boolean shortStroke=best.id==endingId&&age>=20&&best.maxDisplacement>=2;
        float margin=config.strength==0?.45f:config.strength==2?.85f:.65f;
        if((dot||motion||shortStroke)&&best.score>=cutoff()&&best.score-runner>=margin)accept(best);
        else best.reason=best.score-runner<margin?"多个候选接近，暂缓落笔":
            best.regionEvidence>.3f?"邻近手掌记忆区，等待独立轨迹":
            !best.knownSize?"大小缺失，等待独立运动证据":"证据不足，暂缓落笔";
    }
    private void update(Track t,Input p,long time) {
        if(time<=t.last)return;
        t.stylus=p.stylus;
        if(t.last>=0) {
            long dt=time-t.last;float dx=p.x-t.x,dy=p.y-t.y;
            float vx=dx*1000f/dt,vy=dy*1000f/dt;
            float oldSpeed=(float)Math.hypot(t.vx,t.vy),speed=(float)Math.hypot(vx,vy);
            if(oldSpeed>5&&speed>5){
                float dot=(t.vx*vx+t.vy*vy)/(oldSpeed*speed);
                t.smooth=.65f*t.smooth+.35f*Math.max(0,dot);
            }
            t.vx=vx;t.vy=vy;t.path+=(float)Math.hypot(dx,dy);
        }
        t.knownSize=Float.isFinite(p.major)&&p.major>0;
        if(t.knownSize) {
            t.major=t.major<=0?p.major:.65f*t.major+.35f*p.major;
            if(p.major>config.threshold*1.65f) {
                if(t.largeSince<0||(t.last>=0&&time-t.last>TouchHistory.MAX_GAP_MS))t.largeSince=time;
            } else t.largeSince=-1;
        } else {t.major=0;t.largeSince=-1;}
        t.minor=Float.isFinite(p.minor)&&p.minor>0?p.minor:0;
        t.x=p.x;t.y=p.y;t.last=time;
        t.maxDisplacement=Math.max(t.maxDisplacement,distance(t.x,t.y,t.startX,t.startY));
        t.history.add(time,p.x,p.y,p.major,p.minor);
    }
    private void neighborhood(Track t) {
        t.neighbors=0;t.coMoving=0;t.nearest=Float.POSITIVE_INFINITY;t.largest=0;
        for(Track other:tracks.values()) {
            if(other==t)continue;
            float d=distance(t.x,t.y,other.x,other.y);t.nearest=Math.min(t.nearest,d);
            if(d>90)continue;
            t.neighbors++;t.largest=Math.max(t.largest,other.major);
            boolean windows=t.window.usable()&&other.window.usable();
            float vx=windows?t.window.vx:t.vx,vy=windows?t.window.vy:t.vy;
            float ox=windows?other.window.vx:other.vx,oy=windows?other.window.vy:other.vy;
            float a=(float)Math.hypot(vx,vy),b=(float)Math.hypot(ox,oy);
            if(a>15&&b>15&&Math.hypot(vx-ox,vy-oy)<Math.max(a,b)*.4)t.coMoving++;
        }
    }
    private void updateRegions(long time,Track nativePen) {
        Track protectedTrack=nativePen!=null?nativePen:tracks.get(owner);
        regions.protect(protectedTrack==null?0:protectedTrack.x,protectedTrack==null?0:protectedTrack.y,protectedTrack!=null);
        regions.advance(time);
        for(Track t:tracks.values()) {
            if(t.stylus||t.id==owner)continue;
            boolean large=t.largeSince>=0&&time-t.largeSince>=40;
            boolean cluster=t.coMoving>=2&&t.window.usable()&&time-t.start>=Math.max(80,config.confirmationMs);
            if(large||cluster)t.palmConfirmed=true;
            if(config.regionMemory&&t.palmConfirmed)
                regions.observe(t.source,time,t.x,t.y,t.major,t.minor,true);
        }
        if(config.regionMemory)for(Track t:tracks.values()) {
            if(t.stylus||t.id==owner||t.palmConfirmed)continue;
            // Short dots and moving pen-like tracks cannot expand the memory zone.
            if(t.blocked&&t.knownSize&&time-t.start>=40&&t.maxDisplacement<2)
                regions.observe(t.source,time,t.x,t.y,t.major,t.minor,false);
        }
        regionFrame=config.regionMemory?regions.regions(time):Collections.emptyList();
    }
    private void score(Track t,long time,boolean ending) {
        float s=.5f,major=t.major;TouchHistory.Summary w=t.window;
        if(t.knownSize) {
            if(w.usable()&&w.sizeCoverage>=.8f)major=(major+w.meanMajor)/2;
            float ratio=major/config.threshold;s+=ratio<=1?1.5f:-.8f-2*(ratio-1);
            if(config.pen95>0)s+=major<=config.pen95*1.2f?.6f:major>config.pen95*1.8f?-.4f:0;
        }
        if(aspect(t)>2.4f)s-=.65f;
        if(t.maxDisplacement>=2&&t.path>=2)s+=1.1f;
        if(t.maxDisplacement>=6)s+=.6f;
        if(t.path>=3)s+=.35f*t.smooth;
        if(t.maxDisplacement<2&&time-t.start>160)s-=.8f;
        if(t.neighbors>=2)s-=Math.min(3,t.neighbors)*.55f;
        s-=Math.min(2,t.coMoving)*.9f;
        if(w.usable()) {
            if(w.pathLength>=2&&w.stationaryFraction<.6f)s+=.15f;
            if(w.meanMajor>0&&w.majorStd/w.meanMajor>.4f&&(t.neighbors>=2||t.maxDisplacement<2))s-=.35f;
            if(w.pathLength>3&&w.netDistance<1&&t.maxDisplacement<2)s-=.3f;
        }
        // An edge or a large neighbor alone never excludes writing.
        float edge=boundsWidth>0&&boundsHeight>0?Math.min(Math.min(t.x,boundsWidth-t.x),Math.min(t.y,boundsHeight-t.y)):Float.POSITIVE_INFINITY;
        if(edge<12&&(major>config.threshold||aspect(t)>2.4f))s-=.2f;
        if(t.nearest<35&&t.largest>config.threshold*1.65f&&t.coMoving>0)s-=.2f;
        t.regionEvidence=0;
        if(t.id!=owner&&!t.stylus)for(PalmRegionTracker.Region r:regionFrame)if(r.near(t.x,t.y))
            t.regionEvidence=Math.max(t.regionEvidence,r.weight*(r.contains(t.x,t.y)?1:.25f));
        float regionPenalty=t.regionEvidence*1.4f;
        boolean independent=t.knownSize&&major<=config.threshold&&aspect(t)<2.4f&&t.maxDisplacement>=4&&t.coMoving==0;
        if(independent)regionPenalty=Math.min(.35f,regionPenalty);
        s-=regionPenalty;
        if(sessionContacts>6&&t.regionEvidence>.5f&&!independent)s-=.15f;
        if(previousEnd>=0&&time-previousEnd<900&&distance(t.x,t.y,previousX,previousY)<80)s+=.3f;
        if(t.neighbors>0) {
            float handX=0;int n=0;
            for(Track other:tracks.values())if(other!=t&&distance(t.x,t.y,other.x,other.y)<=90){handX+=other.x;n++;}
            float dx=t.x-handX/n;
            if(config.leftHand?dx>15:dx< -15)s+=.15f;
        }
        if(ending&&time-t.start>=20&&time-t.start<=450&&t.knownSize&&
                t.major<=config.threshold&&aspect(t)<2.4f&&t.maxDisplacement<2&&noDotCompetitor(t))s+=1.1f;
        t.score=s;
        if(t.blocked){if(t.decision!=Decision.REJECT)t.reason="已有笔尖，本触点不接替";t.decision=Decision.REJECT;}
    }
    private boolean noDotCompetitor(Track t) {
        for(Track other:tracks.values())if(other!=t&&!other.blocked&&other.decision!=Decision.REJECT&&
                !other.palmConfirmed&&other.knownSize&&other.major<=config.threshold)return false;
        return true;
    }
    private float cutoff(){return config.strength==0?2.1f:config.strength==2?2.9f:2.5f;}
    private static float aspect(Track t){return t.major>0&&t.minor>0?Math.max(t.major,t.minor)/Math.min(t.major,t.minor):1;}
    private static float distance(float x,float y,float xx,float yy){return(float)Math.hypot(x-xx,y-yy);}
    private void accept(Track t) {
        owner=t.id;t.blocked=false;t.palmConfirmed=false;t.decision=Decision.ACCEPT;t.reason=t.stylus?"硬件笔尖":"笔尖已锁定";
        regions.cancel(t.source);
        for(Track other:tracks.values())if(other!=t){other.blocked=true;other.decision=Decision.REJECT;other.reason="已有笔尖，本触点不接替";}
    }
    private void reject(Track t,String why){if(t!=null){t.decision=Decision.REJECT;t.blocked=true;t.reason=why;}}
    public void end(int id,long time,boolean cancelled) {
        Track t=tracks.remove(id);if(t==null)return;
        if(cancelled)regions.cancel(t.source);
        if(owner==id){
            owner=NONE;if(!cancelled){previousEnd=time;previousX=t.x;previousY=t.y;}
        }
    }
}
