package com.chessassistant.vision;

/**
 * Pure-Java chessboard grid finder (no Android dependency, so it can be unit-tested on a desktop JVM).
 *
 * Why this replaces the old detector
 * ----------------------------------
 * The old detector quantised the square size to whole pixels on a 360 px thumbnail and its
 * "refine" step could never change the size (integer division), so the box it returned was
 * 3-6 % too small and often sat part of a square away from the real board.
 *
 * This detector fits the 8x8 grid directly:
 *  1. Stage 1 (cheap, global): the classic "corner sampled checker contrast" search picks a handful
 *     of rough candidates. It is only used to know where to look, never for the final answer.
 *  2. Stage 2 (precise): every candidate is refined with a *signed edge* score. Along every internal
 *     grid line the brightness step between neighbouring squares alternates in sign
 *     (light->dark, dark->light, ...). We sum the signed gradient across the 7 vertical and 7
 *     horizontal internal lines with exactly that alternating polarity. This only reaches a high
 *     value when the candidate lines sit exactly on the real square borders, so it locks onto the
 *     true origin and the true square size (sub-pixel in size, +-0.5 px in position).
 *  3. Tracking: once a board is known, later frames only refine locally (fast, no global search).
 *
 * All coordinates are in the pixel space of the gray image that is passed in.
 */
public final class BoardGridFinder {

    /** Result of a successful detection. {@code x,y} is the top-left of the 8x8 grid. */
    public static final class Result {
        public final float x, y, cell, score;
        public Result(float x, float y, float cell, float score) {
            this.x = x; this.y = y; this.cell = cell; this.score = score;
        }
        public float side() { return cell * 8f; }
        @Override public String toString() {
            return String.format("Result(x=%.1f y=%.1f side=%.1f cell=%.2f score=%.1f)", x, y, side(), cell, score);
        }
    }

    /** Minimum mean gray-level step per grid-line pixel (0..255 scale) to accept a board. */
    public static final float ACCEPT_SCORE = 6.0f;
    private static final int TOP_K = 8;
    private static final int CLIP = 40;

    // ---- image data --------------------------------------------------------------------------
    private final int W, H;
    private final int[] gray;
    private Layer fine, sharp;         // lazily built, for stage 2
    private final Layer[] coarseCache = new Layer[12];

    /** Signed-gradient prefix sums. {@code pv}: down columns for vertical lines, {@code ph}: along rows. */
    private static final class Layer {
        final int[] pv;   // (H+1) * W
        final int[] ph;   // H * (W+1)
        Layer(int[] pv, int[] ph) { this.pv = pv; this.ph = ph; }
    }

    private BoardGridFinder(int[] gray, int w, int h) {
        this.gray = gray; this.W = w; this.H = h;
    }

    // ---- public API --------------------------------------------------------------------------

    /**
     * Find the board.
     *
     * @param gray luminance 0..255, row-major, W*H
     * @param hint last known board (tracking) or null for a full search
     */
    public static Result find(int[] gray, int w, int h, Result hint) {
        if (gray == null || w < 64 || h < 64 || gray.length < w * h) return null;
        BoardGridFinder f = new BoardGridFinder(gray, w, h);
        if (hint != null) {
            Result t = f.refine(hint.x, hint.y, hint.cell, 0.45f, 0.05f);
            if (t != null && t.score >= ACCEPT_SCORE * 0.8f) return t;
        }
        Result r = f.fullSearch();
        if (r != null) {
            // One more local pass: the global result is on a coarser grid, this pins it down.
            Result p = f.refine(r.x, r.y, r.cell, 0.12f, 0.02f);
            if (p != null && p.score >= r.score * 0.97f) return p;
        }
        return r;
    }

    /** Convenience for callers that only have ARGB pixels. */
    public static int[] toGray(int[] argb, int n) {
        int[] g = new int[n];
        for (int i = 0; i < n; i++) {
            int p = argb[i];
            g[i] = (((p >> 16) & 0xFF) * 299 + ((p >> 8) & 0xFF) * 587 + (p & 0xFF) * 114) / 1000;
        }
        return g;
    }

    // ---- stage 1: rough global candidates -----------------------------------------------------

    /**
     * Global search on a half-resolution copy using the same alternating-edge score, but with a wide
     * (plateau) edge window so a coarse position/size grid is enough. Only the best few distinct
     * candidates are refined at full resolution.
     */
    private Result fullSearch() {
        int hw = W / 2, hh = H / 2;
        int[] half = new int[hw * hh];
        for (int y = 0; y < hh; y++) {
            int r0 = 2 * y * W, r1 = r0 + W;
            for (int x = 0; x < hw; x++) {
                int i = 2 * x;
                half[y * hw + x] = (gray[r0 + i] + gray[r0 + i + 1] + gray[r1 + i] + gray[r1 + i + 1]) >> 2;
            }
        }
        BoardGridFinder g = new BoardGridFinder(half, hw, hh);

        int minDim = Math.min(hw, hh);
        float cMin = Math.max(5f, minDim / 17.5f);  // board >= ~45 % of the short edge
        float cMax = minDim / 8f * 1.04f;           // board <= whole short edge

        int cap = 40000;
        float[] cx = new float[cap], cy = new float[cap], cc = new float[cap], cs = new float[cap];
        int n = 0;
        float c = cMin;
        while (c <= cMax) {
            // Edge plateau grows with the cell size so the position / size grid can stay coarse:
            // worst-case misalignment (position step/2 + 7 * size step/2) stays inside the plateau.
            int pw = Math.max(2, Math.min(9, Math.round(c * 0.25f)));
            Layer L = g.layer(pw);
            int step = Math.max(2, Math.round(pw * 0.75f));
            float cStep = Math.max(0.2f, pw / 9f);
            float side = c * 8f;
            for (int y = (int) (-c * 0.4f); y + side <= hh + c * 0.4f; y += step) {
                for (int x = (int) (-c * 0.4f); x + side <= hw + c * 0.4f; x += step) {
                    if (g.quickReject(L, x, y, c)) continue;
                    float sc = g.eval(L, x, y, c, null, false);
                    if (sc > 4.0f && n < cap) { cx[n] = x; cy[n] = y; cc[n] = c; cs[n] = sc; n++; }
                }
            }
            c += cStep;
        }
        if (n == 0) return null;

        Result best = null;
        boolean[] used = new boolean[n];
        for (int k = 0; k < TOP_K; k++) {
            int bi = -1;
            float bs = -1f;
            for (int i = 0; i < n; i++) if (!used[i] && cs[i] > bs) { bs = cs[i]; bi = i; }
            if (bi < 0) break;
            for (int i = 0; i < n; i++) {
                if (used[i]) continue;
                float tol = cc[bi] * 1.6f;
                if (Math.abs(cx[i] - cx[bi]) < tol && Math.abs(cy[i] - cy[bi]) < tol
                        && Math.abs(cc[i] - cc[bi]) < cc[bi] * 0.12f) used[i] = true;
            }
            used[bi] = true;
            // back to full-resolution coordinates
            Result r = refine(cx[bi] * 2f, cy[bi] * 2f, cc[bi] * 2f, 1.15f, 0.08f);
            if (r != null && (best == null || r.score > best.score)) best = r;
        }
        return best != null && best.score >= ACCEPT_SCORE ? best : null;
    }

    /** Cheap pre-test on the first two vertical + horizontal lines. */
    private boolean quickReject(Layer L, float x0, float y0, float c) {
        float m = c * 0.14f;
        int wp = W + 1;
        double t = 0;
        long len = 0;
        for (int k = 1; k <= 2; k++) {
            int xl = Math.round(x0 + k * c), yl = Math.round(y0 + k * c);
            if (xl < 0 || xl >= W || yl < 0 || yl >= H) return true;
            for (int r = 0; r < 8; r++) {
                int ya = Math.round(y0 + r * c + m), yb = Math.round(y0 + (r + 1) * c - m);
                int xa = Math.round(x0 + r * c + m), xb = Math.round(x0 + (r + 1) * c - m);
                if (ya < 0 || yb > H || xa < 0 || xb > W) return true;
                int v = L.pv[yb * W + xl] - L.pv[ya * W + xl];
                int h = L.ph[yl * wp + xb] - L.ph[yl * wp + xa];
                t += ((k + r) & 1) == 0 ? (v + h) : -(v + h);
                len += (yb - ya) + (xb - xa);
            }
        }
        return len <= 0 || Math.abs(t) / (len * 2.0) < 2.0;
    }

    // ---- stage 2: precise alternating-edge fit ------------------------------------------------

    private Layer layer(int halfWidth) {
        if (halfWidth < 0) { if (sharp == null) sharp = buildLayer(0, true); return sharp; }
        if (halfWidth <= 1) { if (fine == null) fine = buildLayer(1, false); return fine; }
        int idx = Math.min(halfWidth, coarseCache.length - 1);
        if (coarseCache[idx] == null) coarseCache[idx] = buildLayer(idx, false);
        return coarseCache[idx];
    }

    /**
     * @param hw    half width of the smoothing window across the line (plateau tolerance)
     * @param sharp true: single-pixel forward difference, meant to be sampled with linear interpolation
     */
    private Layer buildLayer(int hw, boolean sharp) {
        int[] gx = new int[W * H];
        int[] gy = new int[W * H];
        for (int y = 0; y < H; y++) {
            int row = y * W;
            int up = Math.max(0, y - 1) * W, dn = Math.min(H - 1, y + 1) * W;
            for (int x = 0; x < W; x++) {
                int a, b;
                if (sharp) {
                    a = x + 1 < W ? gray[row + x + 1] - gray[row + x] : 0;
                    b = y + 1 < H ? gray[row + W + x] - gray[row + x] : 0;
                } else {
                    int xl = Math.max(0, x - 1), xr = Math.min(W - 1, x + 1);
                    a = gray[row + xr] - gray[row + xl];
                    b = gray[dn + x] - gray[up + x];
                }
                // Clip: only the *sign pattern* matters. Without this the very strong outlines of
                // pieces (black/white vs. a pale square) outweigh the faint square-to-square step.
                gx[row + x] = Math.max(-CLIP, Math.min(CLIP, a));
                gy[row + x] = Math.max(-CLIP, Math.min(CLIP, b));
            }
        }
        // Prefix sums of the horizontal gradient down each column, smoothed over (2*hw+1) columns.
        int[] pv = new int[(H + 1) * W];
        for (int y = 0; y < H; y++) {
            int row = y * W;
            for (int x = 0; x < W; x++) {
                int a = Math.max(0, x - hw), b = Math.min(W - 1, x + hw);
                int sum = 0;
                for (int i = a; i <= b; i++) sum += gx[row + i];
                pv[(y + 1) * W + x] = pv[y * W + x] + sum;
            }
        }
        // Prefix sums of the vertical gradient along each row, smoothed over (2*hw+1) rows.
        int wp = W + 1;
        int[] ph = new int[H * wp];
        for (int y = 0; y < H; y++) {
            int a = Math.max(0, y - hw), b = Math.min(H - 1, y + hw);
            int acc = 0;
            for (int x = 0; x < W; x++) {
                int sum = 0;
                for (int j = a; j <= b; j++) sum += gy[j * W + x];
                acc += sum;
                ph[y * wp + x + 1] = acc;
            }
        }
        return new Layer(pv, ph);
    }

    /**
     * Signed score: mean absolute brightness step (gray levels) across the 14 internal grid lines when
     * the polarity alternates exactly like a checkerboard. Returns 0 when the candidate does not fit.
     * {@code out[0]}/{@code out[1]} receive the vertical / horizontal share (for sanity checks).
     *
     * @param interp sample the line position with linear interpolation (use with the sharp layer)
     */
    private final double[] ev = new double[16];

    private float eval(Layer L, float x0, float y0, float c, float[] out, boolean interp) {
        float m = c * 0.14f;
        double sv = 0, sh = 0;
        java.util.Arrays.fill(ev, 0.0);
        long len = 0;
        int wp = W + 1;
        for (int k = 1; k <= 7; k++) {
            float px = x0 + k * c, py = y0 + k * c;
            int ix, iy;
            float tx = 0f, ty = 0f;
            if (interp) {
                float fx = px - 1f, fy = py - 1f;
                ix = (int) Math.floor(fx); iy = (int) Math.floor(fy);
                tx = fx - ix; ty = fy - iy;
                if (ix < 0 || ix + 1 >= W || iy < 0 || iy + 1 >= H) return 0f;
            } else {
                ix = Math.round(px); iy = Math.round(py);
                if (ix < 0 || ix >= W || iy < 0 || iy >= H) return 0f;
            }
            for (int r = 0; r < 8; r++) {
                int ya = Math.round(y0 + r * c + m), yb = Math.round(y0 + (r + 1) * c - m);
                int xa = Math.round(x0 + r * c + m), xb = Math.round(x0 + (r + 1) * c - m);
                if (ya < 0 || yb > H || xa < 0 || xb > W) return 0f;
                double vSeg, hSeg;
                if (interp) {
                    int v0 = L.pv[yb * W + ix] - L.pv[ya * W + ix];
                    int v1 = L.pv[yb * W + ix + 1] - L.pv[ya * W + ix + 1];
                    int h0 = L.ph[iy * wp + xb] - L.ph[iy * wp + xa];
                    int h1 = L.ph[(iy + 1) * wp + xb] - L.ph[(iy + 1) * wp + xa];
                    vSeg = v0 + (v1 - v0) * tx;
                    hSeg = h0 + (h1 - h0) * ty;
                } else {
                    vSeg = L.pv[yb * W + ix] - L.pv[ya * W + ix];
                    hSeg = L.ph[iy * wp + xb] - L.ph[iy * wp + xa];
                }
                len += (yb - ya) + (xb - xa);
                if (((k + r) & 1) == 0) { sv += vSeg; sh += hSeg; ev[r] += vSeg; ev[8 + r] += hSeg; }
                else { sv -= vSeg; sh -= hSeg; ev[r] -= vSeg; ev[8 + r] -= hSeg; }
            }
        }
        if (len <= 0) return 0f;
        float gain = interp ? 1f : 2f;                 // edge-pixel gain of the two difference operators
        float norm = len * gain / 2f;                  // len counts both V and H segments; sv/sh each cover half
        if (out != null) { out[0] = (float) (sv / norm * 2f); out[1] = (float) (sh / norm * 2f); }
        double total = sv + sh;
        // A box shifted by one cell keeps 7 genuine rows/columns and one that is outside the board.
        // Real boards show evidence in all 8 rows and all 8 columns, so weak outliers are penalised.
        double sgn = total >= 0 ? 1.0 : -1.0, minEv = Double.MAX_VALUE;
        for (int i = 0; i < 16; i++) minEv = Math.min(minEv, sgn * ev[i]);
        double ratio = Math.abs(total) > 0 ? minEv / (Math.abs(total) / 16.0) : 0.0;
        double factor = 0.25 + 0.75 * Math.max(0.0, Math.min(1.0, ratio));
        return (float) (Math.abs(total) / (len * gain) * factor);
    }

    private static final class Best {
        float x, y, c, s = -1f;
    }

    private void scan(Layer L, boolean interp, Best b, float x0, float y0, float c0,
                      float dPos, float posStep, float dC, float cStep) {
        for (float c = c0 - dC; c <= c0 + dC + 1e-4f; c += cStep) {
            for (float y = y0 - dPos; y <= y0 + dPos + 1e-4f; y += posStep) {
                for (float x = x0 - dPos; x <= x0 + dPos + 1e-4f; x += posStep) {
                    float s = eval(L, x, y, c, null, interp);
                    if (s > b.s) { b.s = s; b.x = x; b.y = y; b.c = c; }
                }
            }
        }
    }

    /**
     * Coarse-to-fine refinement around an approximate board.
     *
     * @param posCells search window in cells around (x0,y0)
     * @param cFrac    relative search range for the cell size
     */
    private Result refine(float x0, float y0, float c0, float posCells, float cFrac) {
        Layer coarseL = layer(4);
        Layer fineL = layer(1);
        Layer sharpL = layer(-1);

        // Level 1: wide window on the plateau-shaped (9 px) layer.
        Best b1 = new Best();
        float posStep = Math.max(2f, c0 * 0.09f);
        float cStep = Math.max(0.15f, c0 * 0.012f);
        float dPos = Math.max(posStep, c0 * posCells);
        float dC = Math.max(cStep, c0 * cFrac);
        scan(coarseL, false, b1, x0, y0, c0, dPos, posStep, dC, cStep);
        if (b1.s <= 0f) return null;

        // Level 2: 3 px layer, +-one coarse step, 1 px / small size steps.
        Best b2 = new Best();
        scan(fineL, false, b2, b1.x, b1.y, b1.c, posStep, 1f, cStep, Math.max(0.04f, cStep / 5f));
        if (b2.s <= 0f) return null;

        // Level 3: sub-pixel polish on the single-pixel layer with interpolated line positions.
        Best b3 = new Best();
        scan(sharpL, true, b3, b2.x, b2.y, b2.c, 1.25f, 0.25f, Math.max(0.1f, cStep * 0.5f), 0.02f);
        Best f = b3.s > 0f ? b3 : b2;

        // Acceptance is judged on the 3 px layer so the threshold is stable across screens.
        float[] vh = new float[2];
        float score = eval(fineL, f.x, f.y, f.c, vh, false);
        if (score <= 0f) return null;
        // Vertical and horizontal evidence must agree in sign and both be present,
        // otherwise this is stripes / a list / a table, not a chessboard.
        float tot = Math.abs(vh[0] + vh[1]);
        if (tot <= 0f || vh[0] * vh[1] <= 0f) return null;
        if (Math.min(Math.abs(vh[0]), Math.abs(vh[1])) < 0.25f * tot) return null;

        return new Result(f.x, f.y, f.c, score);
    }
}
