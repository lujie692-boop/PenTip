package cn.bijian.assistant;

import org.junit.Test;
import java.io.*;
import static org.junit.Assert.*;

public class CalibrationEngineTest {
    @Test public void multiFeatureOverlapOffersProvisionalTrialWithoutClaimingSizeSeparation() {
        CalibrationEngine.Result result=CalibrationEngine.analyzeForRecognition(dataset(5,8,6),dataset(5,10,2),true);
        assertTrue(result.message,result.ready());
        assertFalse(result.sizeSeparated);
        assertTrue(result.threshold>=result.pen95);
        assertEquals(CalibrationEngine.Status.NOT_SEPARABLE,
            CalibrationEngine.analyzeForRecognition(dataset(5,8,6),dataset(5,10,2),false).status);
    }
    @Test public void provisionalTrialCannotBypassMissingDataOrRangeChecks() {
        assertEquals(CalibrationEngine.Status.NEED_MORE_DATA,
            CalibrationEngine.analyzeForRecognition(dataset(5,8,6),new CalibrationEngine.Dataset(),true).status);
        assertFalse(CalibrationEngine.analyzeForRecognition(dataset(130,140,6),dataset(130,140,2),true).ready());
    }
    @Test public void separatedMultiFeatureCalibrationKeepsExistingRecommendation() {
        CalibrationEngine.Result result=CalibrationEngine.analyzeForRecognition(dataset(4,8,6),dataset(25,40,2),true);
        assertTrue(result.ready());assertTrue(result.sizeSeparated);
        assertEquals(CalibrationEngine.analyze(dataset(4,8,6),dataset(25,40,2)).threshold,result.threshold);
    }
    private CalibrationEngine.Dataset dataset(float low,float high,int contacts) {
        CalibrationEngine.Dataset data=new CalibrationEngine.Dataset();
        for(int c=0;c<contacts;c++) {
            float[] values=new float[40];
            for(int i=0;i<values.length;i++)values[i]=low+(high-low)*i/(values.length-1);
            data.recordContact(values,1000);
        }
        return data;
    }
    @Test public void separatedContactsRecommendThresholdBetweenPenAndPalm() {
        CalibrationEngine.Result r=CalibrationEngine.analyze(dataset(4,8,6),dataset(25,45,2));
        assertTrue(r.message,r.ready());
        assertTrue(r.threshold>8&&r.threshold<25);
        assertTrue(r.samplePenKept>=0.95);
        assertTrue(r.samplePalmRejected>=0.90);
        assertEquals(TouchFilter.Decision.ACCEPT,TouchFilter.decide(8,r.threshold,1,false,true));
        assertEquals(TouchFilter.Decision.REJECT,TouchFilter.decide(25,r.threshold,1,false,true));
    }
    @Test public void penAloneCannotGenerateRecommendation() {
        CalibrationEngine.Result r=CalibrationEngine.analyze(dataset(4,8,6),new CalibrationEngine.Dataset());
        assertEquals(CalibrationEngine.Status.NEED_MORE_DATA,r.status);
        assertEquals(0,r.threshold);
    }
    @Test public void sameConstantHardwareValueDoesNotClaimSuccess() {
        assertEquals(CalibrationEngine.Status.NOT_SEPARABLE,
            CalibrationEngine.analyze(dataset(5,5,6),dataset(5,5,2)).status);
    }
    @Test public void distinctQuantizedValuesCanStillBeUseful() {
        assertTrue(CalibrationEngine.analyze(dataset(3,3,6),dataset(20,20,2)).ready());
    }
    @Test public void missingSizeAndNonfiniteSizeAreRejected() {
        CalibrationEngine.Dataset data=new CalibrationEngine.Dataset();
        float[] values=new float[40];
        for(int i=0;i<40;i++)values[i]=i%2==0?Float.NaN:0;
        data.recordContact(values,4000);
        assertEquals(CalibrationEngine.Status.NO_SIZE_DATA,CalibrationEngine.validate(data,true).status);
        assertEquals(0,data.validCount());
    }
    @Test public void excessiveMissingSamplesCannotProduceConfidentResult() {
        CalibrationEngine.Dataset palm=new CalibrationEngine.Dataset();
        for(int c=0;c<2;c++) {
            float[] samples=new float[40];
            for(int i=0;i<40;i++)samples[i]=i<10?0:30;
            palm.recordContact(samples,1000);
        }
        assertEquals(CalibrationEngine.Status.NO_SIZE_DATA,
            CalibrationEngine.analyze(dataset(4,6,6),palm).status);
    }
    @Test public void overlappingAndReversedDistributionsAreRejected() {
        assertEquals(CalibrationEngine.Status.NOT_SEPARABLE,
            CalibrationEngine.analyze(dataset(5,18,6),dataset(10,25,2)).status);
        assertEquals(CalibrationEngine.Status.NOT_SEPARABLE,
            CalibrationEngine.analyze(dataset(15,20,6),dataset(3,8,2)).status);
    }
    @Test public void tooFewContactsOrTooShortCaptureCannotPass() {
        assertEquals(CalibrationEngine.Status.NEED_MORE_DATA,
            CalibrationEngine.validate(dataset(4,6,1),true).status);
        CalibrationEngine.Dataset data=new CalibrationEngine.Dataset();
        for(int i=0;i<6;i++)data.recordContact(new float[]{4,5,6,5,4,5},10);
        assertEquals(CalibrationEngine.Status.NEED_MORE_DATA,CalibrationEngine.validate(data,true).status);
    }
    @Test public void isolatedExtremeOutlierDoesNotDominateRecommendation() {
        CalibrationEngine.Dataset pen=dataset(4,6,6),palm=dataset(30,40,2);
        pen.recordContact(new float[]{999},20);
        palm.recordContact(new float[]{0.1f},20);
        CalibrationEngine.Result r=CalibrationEngine.analyze(pen,palm);
        assertTrue(r.message,r.ready());
        assertTrue(r.threshold>6&&r.threshold<30);
    }
    @Test public void supportsSmallContactsWithoutClampingToOldFourDpMinimum() {
        CalibrationEngine.Result r=CalibrationEngine.analyze(dataset(0.2f,0.5f,6),dataset(2,3,2));
        assertTrue(r.message,r.ready());
        assertEquals(1,r.threshold);
    }
    @Test public void unsupportedRangeCannotSilentlyClampToBadThreshold() {
        assertEquals(CalibrationEngine.Status.OUT_OF_RANGE,
            CalibrationEngine.analyze(dataset(130,140,6),dataset(200,250,2)).status);
    }
    @Test public void captureMemoryIsBoundedAndRejectedGesturesDoNotCount() {
        CalibrationEngine.Dataset data=new CalibrationEngine.Dataset();
        data.discardContact();
        assertEquals(0,data.contacts());assertEquals(1,data.discarded());
        for(int i=0;i<100;i++)data.recordContact(new float[100],100);
        assertEquals(CalibrationEngine.MAX_SAMPLES,data.observed());
    }
    @Test public void rotationSnapshotRetainsCompletedSamplesAndStage() throws Exception {
        CalibrationEngine.Session session=new CalibrationEngine.Session("id","笔");
        session.pen=dataset(4,8,6);session.palm=dataset(25,40,2);session.phase=2;
        session.result=CalibrationEngine.analyze(session.pen,session.palm);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ObjectOutputStream out=new ObjectOutputStream(bytes)){out.writeObject(session);}
        CalibrationEngine.Session restored;
        try(ObjectInputStream in=new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored=(CalibrationEngine.Session)in.readObject();
        }
        assertEquals(2,restored.phase);assertEquals("id",restored.profileId);
        assertEquals(240,restored.pen.observed());
        assertEquals(session.result.threshold,CalibrationEngine.analyze(restored.pen,restored.palm).threshold);
    }
}