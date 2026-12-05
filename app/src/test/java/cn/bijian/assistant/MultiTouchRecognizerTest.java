package cn.bijian.assistant;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class MultiTouchRecognizerTest {
    private MultiTouchRecognizer engine(){return engine(80);}
    private MultiTouchRecognizer engine(int ms){return new MultiTouchRecognizer(new MultiTouchRecognizer.Config(16,1,ms,false,0));}
    private MultiTouchRecognizer.Input p(int id,float x,float y,float size) {
        return new MultiTouchRecognizer.Input(id,x,y,size,size,false);
    }
    private void frame(MultiTouchRecognizer r,long time,MultiTouchRecognizer.Input... points) {
        r.frame(time,Arrays.asList(points),-1);
        int accepted=0;
        for(MultiTouchRecognizer.Input point:points)if(r.decision(point.id)==MultiTouchRecognizer.Decision.ACCEPT)accepted++;
        assertTrue("At most one accepted pointer",accepted<=1);
    }
    @Test public void buffersBeforeConfirmationThenAcceptsWholeTrack() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(1,0,0,8));frame(r,40,p(1,4,0,8));
        assertEquals(-1,r.owner());
        frame(r,80,p(1,10,0,8));assertEquals(1,r.owner());
    }
    @Test public void confirmationSettingChangesStartLatency() {
        MultiTouchRecognizer fast=engine(40),slow=engine(120);
        for(MultiTouchRecognizer r:Arrays.asList(fast,slow)){
            frame(r,0,p(1,0,0,8));frame(r,40,p(1,6,0,8));
        }
        assertEquals(1,fast.owner());assertEquals(-1,slow.owner());
        frame(slow,120,p(1,12,0,8));assertEquals(1,slow.owner());
    }
    @Test public void largePalmAndPenCanCoexist() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,90,90,45));frame(r,20,p(0,90,90,45),p(1,0,0,8));
        frame(r,100,p(0,90,90,45),p(1,10,0,8));
        assertEquals(1,r.owner());assertEquals(MultiTouchRecognizer.Decision.REJECT,r.decision(0));
    }
    @Test public void equalSizedPalmFragmentsLoseToIndependentMovingPen() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,65,80,8),p(2,85,80,8),p(1,20,20,8));
        frame(r,80,p(0,65,80,8),p(2,85,80,8),p(1,30,20,8));
        assertEquals(1,r.owner());
    }
    @Test public void coMovingClusterDoesNotBecomePen() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8),p(1,20,0,8),p(2,40,0,8));
        for(int i=1;i<=5;i++)frame(r,i*80,p(0,i*12,0,8),p(1,20+i*12,0,8),p(2,40+i*12,0,8));
        assertEquals(-1,r.owner());
    }
    @Test public void similarIndependentCandidatesStayUncertainEvenWhenOneLifts() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8),p(1,200,200,8));
        frame(r,80,p(0,10,0,8),p(1,190,200,8));
        assertEquals(-1,r.owner());
        r.frame(100,Arrays.asList(p(0,12,0,8),p(1,188,200,8)),0);
        assertEquals(-1,r.owner());
    }
    @Test public void lockedPenDoesNotSwitchToAnotherSmallMovingPoint() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));
        frame(r,100,p(0,11,0,8),p(1,150,150,4));
        frame(r,200,p(0,11,0,8),p(1,170,150,4));
        assertEquals(0,r.owner());assertEquals(MultiTouchRecognizer.Decision.REJECT,r.decision(1));
    }
    @Test public void noHandoffAfterPenLiftEvenIfPalmStartsMoving() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8),p(1,100,100,8));
        frame(r,80,p(0,10,0,8),p(1,100,100,8));
        assertEquals(0,r.owner());r.end(0,90,false);
        frame(r,200,p(1,130,100,8));
        assertEquals(-1,r.owner());assertEquals(MultiTouchRecognizer.Decision.REJECT,r.decision(1));
        frame(r,220,p(1,130,100,8),p(2,0,20,8));
        frame(r,300,p(1,130,100,8),p(2,10,20,8));
        assertEquals(2,r.owner());
    }
    @Test public void shortDotIsDecidedOnLiftAndNotLostToConfirmationWindow() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));
        r.frame(30,Collections.singletonList(p(0,0,0,8)),0);
        assertEquals(0,r.owner());
    }
    @Test public void shortDotWithObviousPalmIsPreserved() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(1,80,80,50));frame(r,100,p(1,80,80,50),p(0,0,0,8));
        r.frame(130,Arrays.asList(p(1,80,80,50),p(0,0,0,8)),0);
        assertEquals(0,r.owner());
    }
    @Test public void ambiguousStationaryDotIsNotForcedIntoPen() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8),p(1,40,0,8));
        r.frame(30,Arrays.asList(p(0,0,0,8),p(1,40,0,8)),0);
        assertEquals(-1,r.owner());
    }
    @Test public void shortMovingStrokeCanFinishBeforeConfirmationWindow() {
        MultiTouchRecognizer r=engine(120);
        frame(r,0,p(0,0,0,8));
        r.frame(30,Collections.singletonList(p(0,4,0,8)),0);
        assertEquals(0,r.owner());
    }
    @Test public void longStationaryContactDoesNotAutomaticallyWrite() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,1000,p(0,0,0,8));
        r.frame(1100,Collections.singletonList(p(0,0,0,8)),0);
        assertEquals(-1,r.owner());
    }
    @Test public void singleSizeSpikeCannotEraseLockedPenButSustainedSizeCan() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));
        frame(r,100,p(0,11,0,100));assertEquals(0,r.owner());
        frame(r,120,p(0,12,0,8));assertEquals(0,r.owner());
        frame(r,140,p(0,13,0,100));frame(r,180,p(0,14,0,100));
        assertEquals(-1,r.owner());assertEquals(MultiTouchRecognizer.Decision.REJECT,r.decision(0));
    }
    @Test public void hardwarePenTakesPriorityWithoutDelay() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));
        frame(r,90,p(0,10,0,8),new MultiTouchRecognizer.Input(1,5,5,80,80,true));
        assertEquals(1,r.owner());assertEquals(MultiTouchRecognizer.Decision.REJECT,r.decision(0));
    }
    @Test public void hardwarePensStillHaveOnlyOneOwner() {
        MultiTouchRecognizer r=engine();
        frame(r,0,new MultiTouchRecognizer.Input(0,0,0,8,8,true),new MultiTouchRecognizer.Input(1,5,5,8,8,true));
        assertTrue(r.owner()>=0);
    }
    @Test public void cancellingPenDoesNotPromoteExistingPalm() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8),p(1,30,30,8));
        r.end(0,90,true);frame(r,200,p(1,40,30,8));assertEquals(-1,r.owner());
    }
    @Test public void liftedPointerIdCanBeReusedForNewStroke() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));r.end(0,90,false);
        frame(r,100,p(0,20,20,8));assertEquals(-1,r.owner());
        frame(r,180,p(0,30,20,8));assertEquals(0,r.owner());
    }
    @Test public void previousStrokePredictionDoesNotForbidNewLineOrDistantDrawing() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));r.end(0,90,false);
        frame(r,100,p(1,900,900,8));frame(r,180,p(1,910,900,8));assertEquals(1,r.owner());
    }
    @Test public void unknownSizeDoesNotForceStationaryContactOrPreventLongIndependentMotion() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,0));r.frame(30,Collections.singletonList(p(0,0,0,0)),0);
        assertEquals(-1,r.owner());r.end(0,30,false);
        frame(r,100,p(1,0,0,Float.NaN));
        for(int i=1;i<=12;i++)frame(r,100+i*40,p(1,i*5,0,Float.NaN));
        assertEquals(1,r.owner());
    }
    @Test public void missingShapeAxisIsNeutralRatherThanFakePalmEvidence() {
        MultiTouchRecognizer r=engine();
        frame(r,0,new MultiTouchRecognizer.Input(0,0,0,8,0,false));
        frame(r,80,new MultiTouchRecognizer.Input(0,10,0,8,0,false));
        assertEquals(0,r.owner());
    }
    @Test public void duplicateAndOutOfOrderFramesDoNotManufactureMotion() {
        MultiTouchRecognizer r=engine();
        frame(r,100,p(0,0,0,8));frame(r,100,p(0,100,0,8));frame(r,0,p(0,200,0,8));
        frame(r,180,p(0,0,0,8));assertEquals(-1,r.owner());
    }
    @Test public void invalidPositionNeverCreatesTrack() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,Float.NaN,0,8));assertEquals(0,r.activeCount());
    }
    @Test public void resetDropsLockAndHistory() {
        MultiTouchRecognizer r=engine();
        frame(r,0,p(0,0,0,8));frame(r,80,p(0,10,0,8));r.reset();
        assertEquals(-1,r.owner());assertEquals(0,r.activeCount());
        frame(r,100,p(1,0,0,8));assertEquals(-1,r.owner());
    }
    @Test public void bothHandPreferencesPermitEitherSideOfPalm() {
        for(boolean left:new boolean[]{false,true}) {
            MultiTouchRecognizer r=new MultiTouchRecognizer(new MultiTouchRecognizer.Config(16,1,80,left,0));
            frame(r,0,p(0,0,0,8),p(1,50,50,60));
            frame(r,80,p(0,10,0,8),p(1,50,50,60));
            assertEquals(0,r.owner());
        }
    }
    @Test public void elongatedGroupedContactGetsLessEvidenceThanRoundIndependentPen() {
        MultiTouchRecognizer r=engine();
        frame(r,0,new MultiTouchRecognizer.Input(0,0,0,12,2,false),p(1,15,0,8),p(2,200,200,8));
        frame(r,80,new MultiTouchRecognizer.Input(0,8,0,12,2,false),p(1,23,0,8),p(2,210,200,8));
        assertEquals(2,r.owner());
    }
}
