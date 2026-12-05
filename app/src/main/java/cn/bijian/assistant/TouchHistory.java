package cn.bijian.assistant;

import java.util.ArrayList;
import java.util.ArrayDeque;

/** Bounded 240 ms history, sampled on a 20 ms grid. Long gaps never invent intermediate motion. */
public final class TouchHistory {
    public static final int WINDOW_MS=240,STEP_MS=20,MAX_RAW_SAMPLES=64,MAX_GAP_MS=100;
    private static final class Sample {
        long time;float x,y,major,minor;
        Sample(long time,float x,float y,float major,float minor){
            this.time=time;this.x=x;this.y=y;this.major=major;this.minor=minor;
        }
    }
    public static final class Summary {
        public int samples;
        public long duration;
        public float coverage,sizeCoverage,meanMajor,majorStd,meanMinor;
        public float pathLength,netDistance,vx,vy,meanX,meanY,meanStep,stationaryFraction;
        public boolean usable(){return samples>=3&&duration>=40&&coverage>=.7f;}
    }
    private final ArrayDeque<Sample> raw=new ArrayDeque<>();
    private long first=-1,last=-1;
    public int rawCount(){return raw.size();}
    public boolean add(long time,float x,float y,float major,float minor) {
        if(time<=last||!Float.isFinite(x)||!Float.isFinite(y))return false;
        if(first<0)first=time;
        last=time;raw.addLast(new Sample(time,x,y,positive(major)?major:0,positive(minor)?minor:0));
        while(raw.size()>MAX_RAW_SAMPLES)raw.removeFirst();
        // Keep one sample before the window boundary for interpolation.
        while(raw.size()>2) {
            Sample firstSample=raw.removeFirst();
            if(raw.peekFirst().time<=time-WINDOW_MS)continue;
            raw.addFirst(firstSample);break;
        }
        return true;
    }
    public Summary summary() {
        Summary out=new Summary();if(raw.isEmpty())return out;
        ArrayList<Sample> data=new ArrayList<>(raw);
        long start=Math.max(Math.max(first,last-WINDOW_MS),data.get(0).time);
        // Grid is anchored at the latest time, independent of touch controller report frequency.
        long gridStart=last-((last-start)/STEP_MS)*STEP_MS;
        int requested=(int)((last-gridStart)/STEP_MS)+1,index=0,validSizes=0,validMinors=0,steps=0,stationary=0;
        double sumMajor=0,squaredMajor=0,sumMinor=0;
        Sample previous=null,firstValid=null,lastValid=null;
        for(long time=gridStart;time<=last;time+=STEP_MS) {
            while(index+1<data.size()&&data.get(index+1).time<=time)index++;
            Sample a=data.get(index),p=null;
            if(a.time==time)p=a;
            else if(index+1<data.size()) {
                Sample b=data.get(index+1);
                if(b.time-a.time<=MAX_GAP_MS) {
                    float f=(time-a.time)/(float)(b.time-a.time);
                    p=new Sample(time,lerp(a.x,b.x,f),lerp(a.y,b.y,f),
                        positive(a.major)&&positive(b.major)?lerp(a.major,b.major,f):0,
                        positive(a.minor)&&positive(b.minor)?lerp(a.minor,b.minor,f):0);
                }
            }
            if(p==null){previous=null;continue;}
            out.samples++;out.meanX+=p.x;out.meanY+=p.y;
            if(positive(p.major)){validSizes++;sumMajor+=p.major;squaredMajor+=p.major*p.major;}
            if(positive(p.minor)){validMinors++;sumMinor+=p.minor;}
            if(previous!=null) {
                float step=(float)Math.hypot(p.x-previous.x,p.y-previous.y);
                out.pathLength+=step;steps++;if(step<.3f)stationary++;
            }
            if(firstValid==null)firstValid=p;
            lastValid=p;previous=p;
        }
        out.coverage=out.samples/(float)requested;
        out.sizeCoverage=out.samples==0?0:validSizes/(float)out.samples;
        if(validSizes>0) {
            out.meanMajor=(float)(sumMajor/validSizes);
            out.majorStd=(float)Math.sqrt(Math.max(0,squaredMajor/validSizes-out.meanMajor*out.meanMajor));
        }
        if(validMinors>0)out.meanMinor=(float)(sumMinor/validMinors);
        if(out.samples>0){out.meanX/=out.samples;out.meanY/=out.samples;}
        if(firstValid!=null&&lastValid!=null) {
            out.duration=lastValid.time-firstValid.time;
            out.netDistance=(float)Math.hypot(lastValid.x-firstValid.x,lastValid.y-firstValid.y);
            if(out.duration>0) {
                out.vx=(lastValid.x-firstValid.x)*1000f/out.duration;
                out.vy=(lastValid.y-firstValid.y)*1000f/out.duration;
            }
        }
        if(steps>0){out.meanStep=out.pathLength/steps;out.stationaryFraction=stationary/(float)steps;}
        return out;
    }
    private static float lerp(float a,float b,float fraction){return a+(b-a)*fraction;}
    private static boolean positive(float n){return Float.isFinite(n)&&n>0;}
}
