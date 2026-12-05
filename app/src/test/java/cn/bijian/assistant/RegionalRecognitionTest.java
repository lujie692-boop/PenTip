package cn.bijian.assistant;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RegionalRecognitionTest {
    private MultiTouchRecognizer r(boolean enabled,int margin,int ttl){
        return new MultiTouchRecognizer(new MultiTouchRecognizer.Config(16,1,80,false,0,enabled,margin,ttl));
    }
    private MultiTouchRecognizer r(){return r(true,24,700);}
    private MultiTouchRecognizer.Input p(int id,float x,float y,float size){
        return new MultiTouchRecognizer.Input(id,x,y,size,size,false);
    }
    private void f(MultiTouchRecognizer r,long time,MultiTouchRecognizer.Input... inputs){
        r.frame(time,Arrays.asList(inputs),-1);
        int accepted=0;
        for(MultiTouchRecognizer.Input p:inputs)if(r.decision(p.id)==MultiTouchRecognizer.Decision.ACCEPT)accepted++;
        assertTrue(accepted<=1);
    }
    private void seed(MultiTouchRecognizer r){
        f(r,0,p(0,100,100,40));f(r,40,p(0,100,100,40));r.end(0,40,false);
        assertEquals(1,r.palmRegions(40).size());
    }
    @Test public void recentPalmRegionSuppressesSameSizedIntermittentDot(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,p(1,100,100,8));r.frame(130,Collections.singletonList(p(1,100,100,8)),1);
        assertEquals(-1,r.owner());
    }
    @Test public void oldRegionExpiresAndAllowsNewDot(){
        MultiTouchRecognizer r=r();seed(r);
        assertTrue(r.palmRegions(800).isEmpty());
        f(r,800,p(1,100,100,8));r.frame(830,Collections.singletonList(p(1,100,100,8)),1);
        assertEquals(1,r.owner());
    }
    @Test public void independentPenCanEscapeOldPalmCore(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,p(1,100,100,8));f(r,180,p(1,108,100,8));
        assertEquals(1,r.owner()); // Memory is evidence, not a hard no-writing rectangle.
    }
    @Test public void dotOutsideRegionIsStillAccepted(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,p(1,0,0,8));r.frame(130,Collections.singletonList(p(1,0,0,8)),1);
        assertEquals(1,r.owner());
    }
    @Test public void pendingDotNearOuterRingDoesNotExpandItsOwnRejectionCore(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,p(1,140,100,8));r.frame(160,Collections.singletonList(p(1,140,100,8)),1);
        assertEquals(1,r.owner());
        assertTrue(r.palmRegions(160).get(0).right<140);
    }
    @Test public void cancelledSeedLeavesNoGhostSuppression(){
        MultiTouchRecognizer r=r();
        f(r,0,p(0,100,100,40));f(r,40,p(0,100,100,40));
        r.end(0,40,true);assertTrue(r.palmRegions(40).isEmpty());
        f(r,100,p(1,100,100,8));r.frame(130,Collections.singletonList(p(1,100,100,8)),1);
        assertEquals(1,r.owner());
    }
    @Test public void disabledRegionMemoryDoesNotCreateZones(){
        MultiTouchRecognizer r=r(false,24,700);
        f(r,0,p(0,100,100,40));f(r,40,p(0,100,100,40));r.end(0,40,false);
        assertTrue(r.palmRegions(100).isEmpty());
        f(r,100,p(1,100,100,8));r.frame(130,Collections.singletonList(p(1,100,100,8)),1);
        assertEquals(1,r.owner());
    }
    @Test public void memoryDurationSettingChangesExpiryWithoutChangingPenThreshold(){
        MultiTouchRecognizer fast=r(true,24,350),slow=r(true,24,1200);
        seed(fast);seed(slow);
        for(MultiTouchRecognizer r:Arrays.asList(fast,slow)){
            f(r,500,p(1,100,100,8));r.frame(530,Collections.singletonList(p(1,100,100,8)),1);
        }
        assertEquals(1,fast.owner());assertEquals(-1,slow.owner());
    }
    @Test public void ignoredSmallCompetitorAloneCannotSeedPalmMemory(){
        MultiTouchRecognizer r=r();
        f(r,0,p(0,0,0,8));f(r,80,p(0,10,0,8),p(1,200,200,8));
        f(r,200,p(0,20,0,8),p(1,200,200,8));r.end(1,200,false);r.end(0,200,false);
        assertTrue(r.palmRegions(200).isEmpty());
    }
    @Test public void stableMovingClusterCanSeedRegionWithoutLargeIndividualTouches(){
        MultiTouchRecognizer r=r();
        f(r,0,p(0,0,0,8),p(1,20,0,8),p(2,40,0,8));
        f(r,80,p(0,12,0,8),p(1,32,0,8),p(2,52,0,8));
        assertEquals(-1,r.owner());assertFalse(r.palmRegions(80).isEmpty());
    }
    @Test public void stationaryAmbiguousPointsCannotCreateFalseRegionSeeds(){
        MultiTouchRecognizer r=r();
        f(r,0,p(0,0,0,8),p(1,20,0,8),p(2,40,0,8));
        f(r,200,p(0,0,0,8),p(1,20,0,8),p(2,40,0,8));
        assertEquals(-1,r.owner());assertTrue(r.palmRegions(200).isEmpty());
    }
    @Test public void lockedPenRemainsAcceptedWhenItMovesIntoRememberedArea(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,p(1,0,0,8));f(r,180,p(1,10,0,8));assertEquals(1,r.owner());
        f(r,220,p(1,100,100,8));assertEquals(1,r.owner());
    }
    @Test public void hardwarePenWinsEvenInsideRegionAndWithReusedPointerId(){
        MultiTouchRecognizer r=r();seed(r);
        f(r,100,new MultiTouchRecognizer.Input(0,100,100,80,80,true));
        assertEquals(0,r.owner());assertEquals(1,r.palmRegions(100).size());
    }
    @Test public void edgeLocationAloneDoesNotRejectSmallPen(){
        MultiTouchRecognizer r=r();r.setBounds(500,500);
        f(r,0,p(0,1,1,8));f(r,80,p(0,10,1,8));assertEquals(0,r.owner());
    }
    @Test public void differentPointerOrderingHasSameOwnerAndRegionBounds(){
        MultiTouchRecognizer a=r(),b=r();
        List<MultiTouchRecognizer.Input> first=Arrays.asList(p(0,100,100,40),p(1,0,0,8));
        List<MultiTouchRecognizer.Input> reverse=new ArrayList<>(first);Collections.reverse(reverse);
        a.frame(0,first,-1);b.frame(0,reverse,-1);
        List<MultiTouchRecognizer.Input> next=Arrays.asList(p(0,100,100,40),p(1,10,0,8));
        reverse=new ArrayList<>(next);Collections.reverse(reverse);
        a.frame(80,next,-1);b.frame(80,reverse,-1);
        assertEquals(1,a.owner());assertEquals(a.owner(),b.owner());
        assertEquals(a.palmRegions(80).size(),b.palmRegions(80).size());
        assertEquals(a.palmRegions(80).get(0).left,b.palmRegions(80).get(0).left,0);
    }
    @Test public void longUnobservedGapCannotProveContinuousLargeContact(){
        MultiTouchRecognizer r=r();f(r,0,p(0,100,100,40));f(r,500,p(0,100,100,40));
        assertTrue(r.palmRegions(500).isEmpty());
        f(r,540,p(0,100,100,40));assertEquals(1,r.palmRegions(540).size());
    }
    @Test public void highAndLowReportRatesBothChooseMovingPen(){
        for(int interval:new int[]{8,16}){
            MultiTouchRecognizer r=r();
            for(int t=0;t<=240;t+=interval)f(r,t,p(0,t*.1f,0,8));
            assertEquals(0,r.owner());assertEquals(13,r.windowSamples(0));
        }
    }
    @Test public void resetClearsRegionsAndDoesNotPromoteExistingContacts(){
        MultiTouchRecognizer r=r();seed(r);r.reset();
        assertTrue(r.palmRegions(100).isEmpty());assertEquals(-1,r.owner());
    }
}
