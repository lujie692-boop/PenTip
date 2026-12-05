package cn.bijian.assistant;

import org.json.JSONException;
import org.json.JSONObject;

public final class Profile {
    public String id;
    public String name;
    public int threshold = 32;
    public int strength = 1;
    public boolean leftHand;
    public boolean enabled = true;
    public boolean multiFeature=true;
    public int confirmationMs=80;
    public boolean regionMemory=true,showPalmRegions=true;
    public int regionMarginDp=24,regionMemoryMs=700;
    public boolean calibrationSizeSeparated=true;
    public long calibratedAt;
    public int calibratedThreshold;
    public double calibrationPen95,calibrationPalm10;
    public String calibrationDevice="";

    public Profile(String id, String name) { this.id = id; this.name = name; }
    public Profile copy() {
        Profile p = new Profile(id, name);
        p.threshold = threshold; p.strength = strength;
        p.leftHand = leftHand; p.enabled = enabled;
        p.multiFeature=multiFeature;p.confirmationMs=confirmationMs;
        p.regionMemory=regionMemory;p.showPalmRegions=showPalmRegions;
        p.regionMarginDp=regionMarginDp;p.regionMemoryMs=regionMemoryMs;p.calibrationSizeSeparated=calibrationSizeSeparated;
        p.calibratedAt=calibratedAt;p.calibratedThreshold=calibratedThreshold;
        p.calibrationPen95=calibrationPen95;p.calibrationPalm10=calibrationPalm10;
        p.calibrationDevice=calibrationDevice;
        return p;
    }
    public JSONObject toJson() {
        JSONObject j = new JSONObject();
        try {
            j.put("id", id); j.put("name", name); j.put("threshold", threshold);
            j.put("strength", strength); j.put("leftHand", leftHand); j.put("enabled", enabled);
            j.put("regionMemory",regionMemory);j.put("showPalmRegions",showPalmRegions);
            j.put("regionMarginDp",regionMarginDp);j.put("regionMemoryMs",regionMemoryMs);
            j.put("multiFeature",multiFeature);j.put("confirmationMs",confirmationMs);
            j.put("calibrationSizeSeparated",calibrationSizeSeparated);
            j.put("calibratedAt",calibratedAt);j.put("calibratedThreshold",calibratedThreshold);
            j.put("calibrationPen95",calibrationPen95);j.put("calibrationPalm10",calibrationPalm10);
            j.put("calibrationDevice",calibrationDevice);
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return j;
    }
    public static Profile fromJson(JSONObject j) {
        Profile p = new Profile(j.optString("id", "default"), j.optString("name", "通用电容笔"));
        p.threshold = Math.max(CalibrationEngine.MIN_THRESHOLD, Math.min(CalibrationEngine.MAX_THRESHOLD, j.optInt("threshold", 32)));
        p.strength = Math.max(0, Math.min(2, j.optInt("strength", 1)));
        p.leftHand = j.optBoolean("leftHand", false);
        p.enabled = j.optBoolean("enabled", true);
        p.regionMemory=j.optBoolean("regionMemory",true);p.showPalmRegions=j.optBoolean("showPalmRegions",true);
        p.regionMarginDp=Math.max(8,Math.min(40,j.optInt("regionMarginDp",24)));
        p.regionMemoryMs=Math.max(300,Math.min(1500,j.optInt("regionMemoryMs",700)));
        p.multiFeature=j.optBoolean("multiFeature",true);
        p.confirmationMs=Math.max(40,Math.min(160,j.optInt("confirmationMs",80)));
        p.calibrationSizeSeparated=j.optBoolean("calibrationSizeSeparated",true);
        p.calibratedAt=Math.max(0,j.optLong("calibratedAt",0));
        p.calibratedThreshold=j.optInt("calibratedThreshold",0);
        p.calibrationPen95=j.optDouble("calibrationPen95",0);
        p.calibrationPalm10=j.optDouble("calibrationPalm10",0);
        p.calibrationDevice=j.optString("calibrationDevice","");
        return p;
    }
    public String strengthName() { return new String[]{"轻度", "均衡", "严格"}[strength]; }
}