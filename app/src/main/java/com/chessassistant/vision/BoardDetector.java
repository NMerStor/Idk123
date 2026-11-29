package com.chessassistant.vision;

import android.graphics.Bitmap;
import android.graphics.Rect;

/**
 * Board location for one capture stream. Wraps {@link BoardGridFinder} (pure Java, unit-tested)
 * and adds tracking between frames. All coordinates are in capture-bitmap pixels.
 */
public class BoardDetector {

    public static class Board {
        public final float left, top, side, square;
        public final float score;
        public final boolean manual;

        public Board(float left, float top, float side, float score, boolean manual) {
            this.left = left; this.top = top; this.side = side;
            this.square = side / 8f;
            this.score = score; this.manual = manual;
        }
    }

    private BoardGridFinder.Result last;
    private int[] pixels;
    private long lastFullSearchMs = 0;

    /** Forget tracking (e.g. after the user changed mode or the screen content changed a lot). */
    public void reset() { last = null; lastFullSearchMs = 0; }

    /**
     * Automatic detection. Returns null when no board is visible. A full-screen search is rate limited
     * to once every 1.2 s while nothing is tracked, so a screen without a board costs almost nothing.
     */
    public Board locate(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return null;
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (last == null) {
            long now = System.currentTimeMillis();
            if (now - lastFullSearchMs < 1200) return null;
            lastFullSearchMs = now;
        }
        if (pixels == null || pixels.length != w * h) pixels = new int[w * h];
        bmp.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] gray = BoardGridFinder.toGray(pixels, w * h);
        BoardGridFinder.Result r = BoardGridFinder.find(gray, w, h, last);
        last = r;
        if (r == null) return null;
        return new Board(r.x, r.y, r.side(), r.score, false);
    }

    /** Board from a user-adjusted rectangle given in real screen pixels. */
    public static Board fromScreenRect(Rect screen, float capToScreenX, float capToScreenY) {
        float l = screen.left / capToScreenX;
        float t = screen.top / capToScreenY;
        float sideX = screen.width() / capToScreenX;
        float sideY = screen.height() / capToScreenY;
        return new Board(l, t, (sideX + sideY) * 0.5f, 100f, true);
    }
}
