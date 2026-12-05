package cn.bijian.assistant;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class PalmRegionTrackerTest {
    private PalmRegionTracker tracker(){return new PalmRegionTracker(24,700);}
    @Test public void ordinaryFragmentsCannotSeedRegion(){
        PalmRegionTracker p=tracker();assertFalse(p.observe(1,0,100,100,8,8,false));
        assertTrue(p.regions(0).isEmpty());
    }
    @Test public void strongContactSeedsCoreAndOuterEvidence(){
        PalmRegionTracker p=tracker();assertTrue(p.observe(1,0,100,100,40,40,true));
        assertEquals(1,p.regions(0).size());
        assertEquals(1,p.evidence(100,100,0),0);
        assertEquals(.25,p.evidence(140,100,0),.001);
        assertEquals(0,p.evidence(200,100,0),0);
    }
    @Test public void nearbyFragmentsExtendCoreButCannotFormUnboundedChain(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        assertTrue(p.observe(2,50,140,100,8,8,false));
        assertTrue(p.regions(50).get(0).right>=148);
        assertFalse(p.observe(3,60,170,100,8,8,false));
        assertEquals(1,p.regions(60).size());
    }
    @Test public void weakFragmentsNeverRenewSeedLifetime(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        p.observe(2,500,140,100,8,8,false);
        assertEquals(1-500f/700,p.regions(500).get(0).weight,.001);
        assertTrue(p.regions(700).isEmpty());
    }
    @Test public void continuedStrongContactRefreshesLifetime(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        p.observe(1,500,102,100,40,40,true);
        assertFalse(p.regions(900).isEmpty());assertTrue(p.regions(1200).isEmpty());
    }
    @Test public void compatibleSeedsMergeAndCancellationRecomputesBounds(){
        PalmRegionTracker p=tracker();
        p.observe(1,0,100,100,30,30,true);p.observe(2,0,150,100,30,30,true);
        assertEquals(1,p.regions(0).size());assertTrue(p.regions(0).get(0).right>160);
        p.cancel(2);assertEquals(1,p.regions(0).size());assertTrue(p.regions(0).get(0).right<130);
    }
    @Test public void cancellationRemovesDependentWeakPatches(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        p.observe(2,40,140,100,8,8,false);p.cancel(1);
        assertTrue(p.regions(40).isEmpty());assertEquals(0,p.patchCount());
    }
    @Test public void newSeedCannotCoverProtectedPen(){
        PalmRegionTracker p=tracker();p.protect(100,100,true);
        assertFalse(p.observe(1,0,100,100,40,40,true));assertTrue(p.regions(0).isEmpty());
    }
    @Test public void mergingCannotBridgeAcrossProtectedPen(){
        PalmRegionTracker p=new PalmRegionTracker(40,700);p.protect(130,100,true);
        assertTrue(p.observe(1,0,100,100,20,20,true));
        assertTrue(p.observe(2,0,160,100,20,20,true));
        assertEquals(2,p.regions(0).size());
    }
    @Test public void oversizedContactsAndManySourcesRemainBounded(){
        PalmRegionTracker p=tracker();
        for(int i=0;i<150;i++)p.observe(i,0,i*300,100,1000,1000,true);
        assertTrue(p.patchCount()<=PalmRegionTracker.MAX_PATCHES);
        List<PalmRegionTracker.Region> regions=p.regions(0);
        assertTrue(regions.size()<=PalmRegionTracker.MAX_REGIONS);
        for(PalmRegionTracker.Region r:regions){assertTrue(r.right-r.left<=160);assertTrue(r.bottom-r.top<=160);}
    }
    @Test public void regionDecayIsLinearAndExpiredRegionsDisappear(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        assertEquals(.5,p.regions(350).get(0).weight,.001);assertTrue(p.regions(701).isEmpty());
    }
    @Test public void fragmentsWithoutSurvivingAnchorsCannotAppearAsGhostRegions(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);
        p.observe(2,600,140,100,8,8,false);
        assertTrue(p.regions(710).isEmpty());
    }
    @Test public void resetClearsMemoryAndProtection(){
        PalmRegionTracker p=tracker();p.observe(1,0,100,100,40,40,true);p.protect(200,200,true);
        p.reset();assertTrue(p.regions(0).isEmpty());
        assertTrue(p.observe(2,0,200,200,40,40,true));
    }
    @Test public void invalidDataDoesNotCreateARegion(){
        PalmRegionTracker p=tracker();assertFalse(p.observe(1,0,Float.NaN,100,40,40,true));
        assertTrue(p.regions(0).isEmpty());
    }
}
