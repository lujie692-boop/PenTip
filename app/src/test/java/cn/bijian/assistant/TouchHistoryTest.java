package cn.bijian.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class TouchHistoryTest {
    private TouchHistory line(int interval){
        TouchHistory h=new TouchHistory();
        for(int t=0;t<=240;t+=interval)h.add(t,t*.1f,10,8,6);
        return h;
    }
    @Test public void uniformGridProducesEquivalentFeaturesAtDifferentReportRates(){
        TouchHistory.Summary a=line(8).summary(),b=line(16).summary();
        assertEquals(13,a.samples);assertEquals(a.samples,b.samples);
        assertEquals(24,a.pathLength,.001);assertEquals(a.pathLength,b.pathLength,.001);
        assertEquals(100,a.vx,.001);assertEquals(a.vx,b.vx,.001);
        assertEquals(8,a.meanMajor,.001);assertTrue(a.usable());
    }
    @Test public void largeGapDoesNotInventIntermediateSamplesOrMotion(){
        TouchHistory h=new TouchHistory();h.add(0,0,0,8,8);h.add(1000,100,0,8,8);
        TouchHistory.Summary s=h.summary();
        assertFalse(s.usable());assertTrue(s.coverage<.7f);assertEquals(0,s.pathLength,.001);
    }
    @Test public void duplicateAndReversedTimestampsAreIgnored(){
        TouchHistory h=new TouchHistory();assertTrue(h.add(100,1,2,8,8));
        assertFalse(h.add(100,100,100,8,8));assertFalse(h.add(99,200,200,8,8));
        assertEquals(1,h.rawCount());assertEquals(1,h.summary().meanX,0);
    }
    @Test public void oldSizeSpikeFallsOutOfWindow(){
        TouchHistory h=new TouchHistory();h.add(0,0,0,100,100);
        for(int t=20;t<=600;t+=20)h.add(t,t,0,8,8);
        TouchHistory.Summary s=h.summary();assertEquals(8,s.meanMajor,.001);assertEquals(0,s.majorStd,.001);
        assertTrue(s.duration<=TouchHistory.WINDOW_MS);
    }
    @Test public void rawStorageIsBoundedEvenWithHighRateInput(){
        TouchHistory h=new TouchHistory();
        for(int t=0;t<10000;t++)h.add(t,t,0,8,8);
        assertTrue(h.rawCount()<=TouchHistory.MAX_RAW_SAMPLES);
        assertTrue(h.summary().samples<=13);
    }
    @Test public void missingSizeIsNotConvertedToValidShapeData(){
        TouchHistory h=new TouchHistory();
        for(int t=0;t<=80;t+=20)h.add(t,t,0,t%40==0?0:Float.NaN,0);
        TouchHistory.Summary s=h.summary();assertEquals(0,s.sizeCoverage,0);
        assertEquals(0,s.meanMajor,0);assertEquals(0,s.meanMinor,0);assertTrue(s.usable());
    }
    @Test public void capturesSizeVariationAndLoopMotionWithoutConfusingNetAndPath(){
        TouchHistory h=new TouchHistory();
        h.add(0,0,0,4,4);h.add(40,4,0,12,6);h.add(80,0,0,4,4);
        TouchHistory.Summary s=h.summary();assertTrue(s.majorStd>0);
        assertEquals(0,s.netDistance,.001);assertEquals(8,s.pathLength,.001);
    }
    @Test public void invalidPositionsAreNotAdded(){
        TouchHistory h=new TouchHistory();assertFalse(h.add(0,Float.NaN,0,8,8));
        assertFalse(h.add(0,0,Float.POSITIVE_INFINITY,8,8));assertEquals(0,h.rawCount());
    }
}
