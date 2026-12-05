package cn.bijian.assistant;

import java.util.*;

/**
 * Palm contact regions with source provenance and linear decay. Only strong evidence seeds a region;
 * weak fragments cannot renew its life or create a chain of unbounded growth.
 * This class is an independent implementation of the region-memory idea, not upstream source.
 */
public final class PalmRegionTracker {
    public static final int MAX_PATCHES=64,MAX_REGIONS=16;
    public static final float MAX_SPAN=160;
    public static final class Region {
        public final float left,top,right,bottom,weight,margin;
        Region(float l,float t,float r,float b,float weight,float margin){
            left=l;top=t;right=r;bottom=b;this.weight=weight;this.margin=margin;
        }
        public boolean contains(float x,float y){return x>=left&&x<=right&&y>=top&&y<=bottom;}
        public boolean near(float x,float y){return x>=left-margin&&x<=right+margin&&y>=top-margin&&y<=bottom+margin;}
    }
    private static final class Patch {
        long id,anchor,time;boolean strong;
        float l,t,r,b;
    }
    private static final class Group {
        float l,t,r,b,weight;
        final Set<Long> seeds=new HashSet<>();
        Group(Patch p,float weight){l=p.l;t=p.t;r=p.r;b=p.b;this.weight=weight;seeds.add(p.id);}
        void include(float ll,float tt,float rr,float bb){l=Math.min(l,ll);t=Math.min(t,tt);r=Math.max(r,rr);b=Math.max(b,bb);}
        boolean fits(float ll,float tt,float rr,float bb){
            return Math.max(r,rr)-Math.min(l,ll)<=MAX_SPAN&&Math.max(b,bb)-Math.min(t,tt)<=MAX_SPAN;
        }
    }
    private final TreeMap<Long,Patch> patches=new TreeMap<>();
    private final float margin;
    private final int memoryMs;
    private boolean protectedPoint;
    private float penX,penY;
    public PalmRegionTracker(int marginDp,int memoryMs){
        margin=Math.max(8,Math.min(40,marginDp));this.memoryMs=Math.max(300,Math.min(1500,memoryMs));
    }
    public void protect(float x,float y,boolean enabled){penX=x;penY=y;protectedPoint=enabled&&Float.isFinite(x)&&Float.isFinite(y);}
    public void reset(){patches.clear();protectedPoint=false;}
    public void cancel(long source){patches.remove(source);patches.values().removeIf(p->!p.strong&&p.anchor==source);}
    public int patchCount(){return patches.size();}
    public void advance(long time){patches.values().removeIf(p->time-p.time>=memoryMs);}
    public boolean observe(long source,long time,float x,float y,float major,float minor,boolean strong) {
        advance(time);
        if(!Float.isFinite(x)||!Float.isFinite(y))return false;
        float w=valid(major)?Math.min(MAX_SPAN-8,major):8;
        float h=valid(minor)?Math.min(MAX_SPAN-8,minor):w;
        Patch next=new Patch();next.id=source;next.time=time;
        next.l=x-w/2-4;next.r=x+w/2+4;next.t=y-h/2-4;next.b=y+h/2+4;
        if(overlapsPen(next.l,next.t,next.r,next.b))return false;
        Patch old=patches.get(source);
        next.strong=strong||(old!=null&&old.strong);
        if(!next.strong) {
            // Associate with a live strong seed, never with another weak fragment.
            Patch seed=null;
            for(Patch p:patches.values())if(p.strong&&x>=p.l-margin&&x<=p.r+margin&&y>=p.t-margin&&y<=p.b+margin) {
                if(seed==null||p.time>seed.time)seed=p;
            }
            if(seed==null)return false;
            next.anchor=seed.id;
            if(!fits(seed.l,seed.t,seed.r,seed.b,next.l,next.t,next.r,next.b))return false;
        }
        patches.put(source,next);
        while(patches.size()>MAX_PATCHES) {
            Patch oldest=null;
            for(Patch p:patches.values())if(oldest==null||p.time<oldest.time)oldest=p;
            cancel(oldest.id);
        }
        return true;
    }
    public List<Region> regions(long time) {
        advance(time);
        ArrayList<Group> groups=new ArrayList<>();
        for(Patch p:patches.values())if(p.strong)groups.add(new Group(p,weight(p,time)));
        boolean merged;
        do {
            merged=false;
            outer:for(int i=0;i<groups.size();i++)for(int j=i+1;j<groups.size();j++) {
                Group a=groups.get(i),b=groups.get(j);
                boolean near=a.l<=b.r+margin&&a.r>=b.l-margin&&a.t<=b.b+margin&&a.b>=b.t-margin;
                if(near&&a.fits(b.l,b.t,b.r,b.b)&&!overlapsPen(Math.min(a.l,b.l),Math.min(a.t,b.t),Math.max(a.r,b.r),Math.max(a.b,b.b))) {
                    a.include(b.l,b.t,b.r,b.b);a.weight=Math.max(a.weight,b.weight);a.seeds.addAll(b.seeds);
                    groups.remove(j);merged=true;break outer;
                }
            }
        } while(merged);
        for(Patch p:patches.values())if(!p.strong)for(Group g:groups)if(g.seeds.contains(p.anchor)) {
            if(g.fits(p.l,p.t,p.r,p.b)&&!overlapsPen(Math.min(g.l,p.l),Math.min(g.t,p.t),Math.max(g.r,p.r),Math.max(g.b,p.b)))
                g.include(p.l,p.t,p.r,p.b);
            break;
        }
        groups.sort((a,b)->Float.compare(b.weight,a.weight));
        ArrayList<Region> result=new ArrayList<>();
        for(Group g:groups) {
            if(result.size()>=MAX_REGIONS)break;
            result.add(new Region(g.l,g.t,g.r,g.b,g.weight,margin));
        }
        return Collections.unmodifiableList(result);
    }
    public float evidence(float x,float y,long time) {
        float result=0;
        for(Region r:regions(time))if(r.near(x,y))result=Math.max(result,r.weight*(r.contains(x,y)?1:.25f));
        return result;
    }
    private float weight(Patch p,long time){return Math.max(0,1-Math.max(0,time-p.time)/(float)memoryMs);}
    private boolean overlapsPen(float l,float t,float r,float b){
        return protectedPoint&&penX>=l-8&&penX<=r+8&&penY>=t-8&&penY<=b+8;
    }
    private static boolean fits(float l,float t,float r,float b,float ll,float tt,float rr,float bb){
        return Math.max(r,rr)-Math.min(l,ll)<=MAX_SPAN&&Math.max(b,bb)-Math.min(t,tt)<=MAX_SPAN;
    }
    private static boolean valid(float n){return Float.isFinite(n)&&n>0;}
}
