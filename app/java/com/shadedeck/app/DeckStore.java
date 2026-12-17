package com.shadedeck.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Persistent, app-local configuration. No network and no telemetry. */
final class DeckStore {
    static final int LAYOUT_FOUR = 0;
    static final int LAYOUT_SIX = 1;
    static final int LAYOUT_FILL = 2;
    static final int MAX_APPS = 6;

    private static final String PREFS = "deck_state_v1";
    private static final String K_ENTRIES = "entries";
    private static final String K_LAYOUT = "layout";
    private static final String K_FOCUS = "focus_id";
    private static final String K_ENABLED = "enabled";

    private DeckStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized List<DeckEntry> entries(Context c) {
        List<DeckEntry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(K_ENTRIES, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String pkg = o.optString("pkg");
                String act = o.optString("activity");
                String label = o.optString("label", pkg);
                if (pkg.isEmpty() || act.isEmpty()) continue;
                out.add(new DeckEntry(o.optInt("id", i + 1), pkg, label, act));
                if (out.size() >= MAX_APPS) break;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static synchronized void saveEntries(Context c, List<DeckEntry> list) {
        JSONArray a = new JSONArray();
        for (DeckEntry e : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("pkg", e.pkg);
                o.put("label", e.label);
                o.put("activity", e.activity);
                a.put(o);
            } catch (Throwable ignored) {
            }
        }
        prefs(c).edit().putString(K_ENTRIES, a.toString()).apply();
    }

    static List<DeckEntry> copyOf(List<DeckEntry> src) {
        List<DeckEntry> out = new ArrayList<>();
        for (DeckEntry e : src) out.add(e.copy());
        return out;
    }

    static int nextId(List<DeckEntry> list) {
        int max = 0;
        for (DeckEntry e : list) max = Math.max(max, e.id);
        return max + 1;
    }

    static int layout(Context c) {
        int v = prefs(c).getInt(K_LAYOUT, LAYOUT_FOUR);
        return v < LAYOUT_FOUR || v > LAYOUT_FILL ? LAYOUT_FOUR : v;
    }

    static void setLayout(Context c, int value) {
        prefs(c).edit().putInt(K_LAYOUT, Math.max(LAYOUT_FOUR, Math.min(LAYOUT_FILL, value))).apply();
    }

    static int visibleSlots(int layout) {
        if (layout == LAYOUT_SIX) return 6;
        if (layout == LAYOUT_FILL) return 1;
        return 4;
    }

    static String layoutLabel(int layout) {
        if (layout == LAYOUT_SIX) return "六格";
        if (layout == LAYOUT_FILL) return "铺满";
        return "四格";
    }

    static int focusId(Context c, List<DeckEntry> entries) {
        int id = prefs(c).getInt(K_FOCUS, -1);
        for (DeckEntry e : entries) if (e.id == id) return id;
        return entries.isEmpty() ? -1 : entries.get(0).id;
    }

    static void setFocusId(Context c, int id) {
        prefs(c).edit().putInt(K_FOCUS, id).apply();
    }

    static boolean isEnabled(Context c) {
        return prefs(c).getBoolean(K_ENABLED, false);
    }

    static void setEnabled(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(K_ENABLED, enabled).apply();
    }

    static void move(Context c, int id, int delta) {
        List<DeckEntry> list = entries(c);
        int index = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).id == id) index = i;
        if (index < 0) return;
        int to = Math.max(0, Math.min(list.size() - 1, index + delta));
        if (to == index) return;
        Collections.swap(list, index, to);
        saveEntries(c, list);
    }

    static void remove(Context c, int id) {
        List<DeckEntry> list = entries(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id == id) list.remove(i);
        saveEntries(c, list);
        if (prefs(c).getInt(K_FOCUS, -1) == id) {
            setFocusId(c, list.isEmpty() ? -1 : list.get(0).id);
        }
    }
}
