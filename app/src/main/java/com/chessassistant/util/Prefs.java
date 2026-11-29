package com.chessassistant.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;

public class Prefs {

    private static final String FILE = "chess_assistant";
    public  static final String KEY_USER_SIDE = "user_side";
    public  static final String KEY_THINK_MS  = "think_ms";
    public  static final String KEY_MULTIPV   = "multipv";
    public  static final String KEY_BOARD_MODE = "board_mode";      // "auto" | "manual"
    public  static final String KEY_MANUAL_RECT = "manual_rect";    // "l,t,r,b" in real screen pixels
    public  static final String KEY_BUBBLE_X = "bubble_x";
    public  static final String KEY_BUBBLE_Y = "bubble_y";
    public  static final String KEY_BUBBLE_ON = "bubble_on";

    public static SharedPreferences get(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String userSide(Context c) { return get(c).getString(KEY_USER_SIDE, "w"); }
    public static void setUserSide(Context c, String side) { get(c).edit().putString(KEY_USER_SIDE, side).apply(); }

    public static int thinkMs(Context c) { return get(c).getInt(KEY_THINK_MS, 1500); }
    public static int multiPv(Context c) { return get(c).getInt(KEY_MULTIPV, 3); }

    /** "auto": the detector runs first, a saved manual rectangle is only a fallback. "manual": only the saved rectangle is used. */
    public static boolean manualOnly(Context c) { return "manual".equals(get(c).getString(KEY_BOARD_MODE, "auto")); }
    public static void setManualOnly(Context c, boolean on) {
        get(c).edit().putString(KEY_BOARD_MODE, on ? "manual" : "auto").apply();
    }

    /** Saved manual board rectangle in real screen pixels, or null. */
    public static Rect manualRect(Context c) {
        String s = get(c).getString(KEY_MANUAL_RECT, null);
        if (s == null) return null;
        try {
            String[] p = s.split(",");
            Rect r = new Rect(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            return r.width() > 40 && r.height() > 40 ? r : null;
        } catch (Exception e) { return null; }
    }

    public static void setManualRect(Context c, Rect r) {
        get(c).edit().putString(KEY_MANUAL_RECT, r == null ? null : r.left + "," + r.top + "," + r.right + "," + r.bottom).apply();
    }

    public static boolean bubbleOn(Context c) { return get(c).getBoolean(KEY_BUBBLE_ON, false); }
    public static void setBubbleOn(Context c, boolean on) { get(c).edit().putBoolean(KEY_BUBBLE_ON, on).apply(); }
}
