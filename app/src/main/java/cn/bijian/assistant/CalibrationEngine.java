package cn.bijian.assistant;

import java.io.Serializable;
import java.util.Arrays;

/** Size-only calibration. Sample separation is not an accuracy claim for future input. */
public final class CalibrationEngine {
    public static final int MIN_THRESHOLD=1, MAX_THRESHOLD=120;
    public static final int MAX_SAMPLES=2048;
    private CalibrationEngine() {}

    public enum Status { READY, NEED_MORE_DATA, NO_SIZE_DATA, NOT_SEPARABLE, OUT_OF_RANGE }

    public static final class Dataset implements Serializable {
        private static final long serialVersionUID=1L;
        private final float[] values=new float[MAX_SAMPLES];
        private int size, contacts, discarded;
        private long contactMillis;

        /** Only complete, uncancelled contacts are committed by the input view. */
        public void recordContact(float[] samples,long durationMillis) {
            if(samples==null||samples.length==0||size>=MAX_SAMPLES)return;
            int n=Math.min(samples.length,MAX_SAMPLES-size);
            System.arraycopy(samples,0,values,size,n);
            size+=n;contacts++;
            contactMillis+=Math.max(0,Math.min(durationMillis,30000L));
        }
        public void discardContact(){discarded++;}
        public int observed(){return size;}
        public int contacts(){return contacts;}
        public int discarded(){return discarded;}
        public long millis(){return contactMillis;}
        public int validCount() {
            int n=0;for(int i=0;i<size;i++)if(valid(values[i]))n++;
            return n;
        }
        private float[] sortedValid() {
            float[] out=new float[validCount()];int n=0;
            for(int i=0;i<size;i++)if(valid(values[i]))out[n++]=values[i];
            Arrays.sort(out);return out;
        }
        private double kept(int threshold) {
            int n=0;
            // Unknown size is passed through by TouchFilter, rather than silently rejected.
            for(int i=0;i<size;i++)if(!valid(values[i])||values[i]<=threshold)n++;
            return size==0?0:n/(double)size;
        }
        private double rejected(int threshold) {
            int n=0;for(int i=0;i<size;i++)if(valid(values[i])&&values[i]>threshold)n++;
            return size==0?0:n/(double)size;
        }
    }
    public static final class Result implements Serializable {
        private static final long serialVersionUID=1L;
        public final Status status;
        public final String message;
        public final int threshold;
        public final double pen95,palm10;
        public final double samplePenKept,samplePalmRejected;
        public final boolean sizeSeparated;
        private Result(Status status,String message,int threshold,double pen95,double palm10,double keep,double reject) {
            this(status,message,threshold,pen95,palm10,keep,reject,true);
        }
        private Result(Status status,String message,int threshold,double pen95,double palm10,double keep,double reject,boolean separated) {
            sizeSeparated=separated;
            this.status=status;this.message=message;this.threshold=threshold;
            this.pen95=pen95;this.palm10=palm10;samplePenKept=keep;samplePalmRejected=reject;
        }
        public boolean ready(){return status==Status.READY;}
    }
    public static final class Session implements Serializable {
        private static final long serialVersionUID=1L;
        public Dataset pen=new Dataset(),palm=new Dataset();
        public int phase;
        public boolean multiFeature=true;
        public String profileId,profileName;
        public Result result;
        public Session(String id,String name){profileId=id;profileName=name;}
    }
    private static boolean valid(float n){return Float.isFinite(n)&&n>0;}
    private static Result problem(Status s,String message) {
        return new Result(s,message,0,Double.NaN,Double.NaN,0,0);
    }
    public static Result validate(Dataset data,boolean pen) {
        String subject=pen?"笔尖":"手掌";
        int valid=data.validCount();
        if(data.observed()>=12 && valid/(double)data.observed()<0.95) {
            return problem(Status.NO_SIZE_DATA,subject+"样本缺少有效的接触大小，暂时不能自动校准。原参数不会被修改。");
        }
        int requiredContacts=pen?6:2;
        int requiredSamples=pen?30:24;
        long requiredMillis=pen?3000:2000;
        if(valid<requiredSamples||data.contacts()<requiredContacts||data.millis()<requiredMillis) {
            String action=pen?"请只用笔尖写几行字，包含点、短横和连续笔画。":"请只放下手掌，轻轻挪动，并抬起再放下。";
            return problem(Status.NEED_MORE_DATA,action+"\n需要至少 "+requiredContacts+" 次完整接触、"+
                requiredSamples+" 个有效样本和累计 "+(requiredMillis/1000)+" 秒接触。完成后先抬起笔和手掌。");
        }
        return problem(Status.READY,subject+"采样已足够，可以继续。");
    }
    public static Result analyze(Dataset pen,Dataset palm) {
        Result penCheck=validate(pen,true);if(!penCheck.ready())return penCheck;
        Result palmCheck=validate(palm,false);if(!palmCheck.ready())return palmCheck;
        double pen95=quantile(pen.sortedValid(),0.95);
        double palm10=quantile(palm.sortedValid(),0.10);
        double gap=palm10-pen95;
        if(gap<Math.max(0.5,pen95*0.15)) {
            return new Result(Status.NOT_SEPARABLE,
                "笔尖与手掌的大小样本重叠较多，无法推荐可靠的面积阈值。请检查采集姿势后重试；原参数未改变。",
                0,pen95,palm10,0,0);
        }
        int low=Math.max(MIN_THRESHOLD,(int)Math.ceil(pen95));
        int high=Math.min(MAX_THRESHOLD,(int)Math.ceil(palm10)-1);
        if(low>high) {
            return new Result(Status.OUT_OF_RANGE,
                "本次样本没有位于可调范围内的合适整数阈值，未自动修改设置。",
                0,pen95,palm10,0,0);
        }
        int threshold=Math.max(low,Math.min(high,(int)Math.round((pen95+palm10)/2)));
        double kept=pen.kept(threshold),rejected=palm.rejected(threshold);
        if(kept<0.95||rejected<0.90) {
            return new Result(Status.NOT_SEPARABLE,
                "推荐阈值仍会漏掉较多笔尖样本或放过手掌样本，请重新采集。原参数未改变。",
                0,pen95,palm10,kept,rejected);
        }
        return new Result(Status.READY,
            "本次样本存在可用的大小间隔。接下来请让手掌贴着屏幕试写，并目视确认效果。",
            threshold,pen95,palm10,kept,rejected);
    }
    /** Overlap only enables a provisional trial, not successful size separation. */
    public static Result analyzeForRecognition(Dataset pen,Dataset palm,boolean multiFeature) {
        Result result=analyze(pen,palm);
        if(!multiFeature||result.status!=Status.NOT_SEPARABLE)return result;
        int baseline=(int)Math.ceil(result.pen95*1.25);
        if(!Double.isFinite(result.pen95)||baseline<MIN_THRESHOLD||baseline>MAX_THRESHOLD)return result;
        return new Result(Status.READY,
            "大小样本重叠，无法只靠阈值区分。本次仅按笔尖大小建立参考，需用多特征模式贴掌试写并人工确认。",
            baseline,result.pen95,result.palm10,pen.kept(baseline),palm.rejected(baseline),false);
    }
    private static double quantile(float[] values,double q) {
        double pos=q*(values.length-1);int lo=(int)Math.floor(pos),hi=(int)Math.ceil(pos);
        return values[lo]+(values[hi]-values[lo])*(pos-lo);
    }
}