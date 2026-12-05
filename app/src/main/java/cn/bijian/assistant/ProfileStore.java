package cn.bijian.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;

public final class ProfileStore {
    public final SharedPreferences prefs;
    public ProfileStore(Context c) { prefs = c.getSharedPreferences("pen_tip_v1", Context.MODE_PRIVATE); }
    public List<Profile> list() {
        List<Profile> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("profiles", "[]"));
            for (int i = 0; i < a.length(); i++) list.add(Profile.fromJson(a.getJSONObject(i)));
        } catch (JSONException ignored) { /* Fall back to a safe, usable profile. */ }
        if (list.isEmpty()) list.add(new Profile("default", "通用电容笔"));
        return list;
    }
    public Profile find(String id) {
        for(Profile p:list())if(p.id.equals(id))return p.copy();
        return null;
    }
    public Profile active() {
        List<Profile> all = list();
        String id = prefs.getString("active", "default");
        for (Profile p : all) if (p.id.equals(id)) return p.copy();
        return all.get(0).copy();
    }
    public boolean save(Profile profile, boolean activate) {
        List<Profile> all = list();
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(profile.id)) { all.set(i, profile.copy()); found = true; break; }
        }
        if (!found) all.add(profile.copy());
        JSONArray data = new JSONArray();
        for (Profile p : all) data.put(p.toJson());
        SharedPreferences.Editor edit = prefs.edit().putString("profiles", data.toString());
        if (activate) edit.putString("active", profile.id);
        return edit.commit();
    }
    public boolean activate(Profile p) { return save(p, true); }
    public boolean delete(String id) {
        List<Profile> all = list();
        if (all.size() <= 1) return false;
        boolean wasActive = active().id.equals(id);
        all.removeIf(p -> p.id.equals(id));
        if (all.isEmpty()) return false;
        JSONArray data = new JSONArray();
        for (Profile p : all) data.put(p.toJson());
        SharedPreferences.Editor edit = prefs.edit().putString("profiles", data.toString());
        if (wasActive) edit.putString("active", all.get(0).id);
        return edit.commit();
    }
}