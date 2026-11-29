package com.chessassistant.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Full-screen editor for the board rectangle. The player drags the square (move) or its corner
 * handles (resize) and can nudge by single pixels. Results are reported in real screen pixels.
 */
@SuppressLint("ViewConstructor")
public class BoardAdjustView extends FrameLayout {

    public interface Callback {
        void onSave(Rect screenRect);
        void onAuto();
        void onCancel();
    }

    private static final int CYAN = 0xFF26D0E6;
    private final Callback cb;
    private final float density;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** square in view coordinates */
    private float left, top, side;
    private final Canvas2 canvas2;
    private final TextView info;

    public BoardAdjustView(Context ctx, Rect initialScreenRect, int screenW, int screenH, Callback cb) {
        super(ctx);
        this.cb = cb;
        this.density = ctx.getResources().getDisplayMetrics().density;
        canvas2 = new Canvas2(ctx);
        addView(canvas2, new LayoutParams(-1, -1));

        if (initialScreenRect != null) {
            left = initialScreenRect.left; top = initialScreenRect.top;
            side = (initialScreenRect.width() + initialScreenRect.height()) / 2f;
        } else {
            side = Math.min(screenW, screenH) * 0.92f;
            left = (screenW - side) / 2f;
            top = (screenH - side) / 2f;
        }

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(rounded(0xEE071317, 18));
        bar.setPadding(dp(10), dp(8), dp(10), dp(10));

        info = new TextView(ctx);
        info.setTextColor(0xFFE3F4F7);
        info.setTextSize(12);
        info.setGravity(Gravity.CENTER);
        bar.addView(info, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout nudge = row(ctx);
        nudge.addView(repeatBtn("◀", -1, 0, 0));
        nudge.addView(repeatBtn("▲", 0, -1, 0));
        nudge.addView(repeatBtn("▼", 0, 1, 0));
        nudge.addView(repeatBtn("▶", 1, 0, 0));
        nudge.addView(repeatBtn("−", 0, 0, -1));
        nudge.addView(repeatBtn("+", 0, 0, 1));
        bar.addView(nudge, topMargin(6));

        LinearLayout actions = row(ctx);
        actions.addView(action("Lưu thủ công", CYAN, v -> { cb.onSave(currentScreenRect()); }));
        actions.addView(action("Tự động", 0xFFE3F4F7, v -> cb.onAuto()));
        actions.addView(action("Hủy", 0xFFFF6B6B, v -> cb.onCancel()));
        bar.addView(actions, topMargin(8));

        LayoutParams lp = new LayoutParams(Math.min(dp(360), screenW - dp(16)), -2);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(24);
        addView(bar, lp);
        updateInfo();
    }

    private int dp(float v) { return Math.round(v * density); }

    private GradientDrawable rounded(int c, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }

    private LinearLayout row(Context ctx) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        return r;
    }

    private LinearLayout.LayoutParams topMargin(int d) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(d);
        return p;
    }

    private TextView btnBase(String label, int color) {
        TextView t = new TextView(getContext());
        t.setText(label);
        t.setTextColor(color);
        t.setTextSize(14);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(0xFF152A31, 12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(42), 1f);
        p.setMargins(dp(2), 0, dp(2), 0);
        t.setLayoutParams(p);
        return t;
    }

    private TextView action(String label, int color, OnClickListener c) {
        TextView t = btnBase(label, color);
        t.setOnClickListener(c);
        return t;
    }

    /** Button that nudges by 1px and keeps repeating while held. */
    @SuppressLint("ClickableViewAccessibility")
    private TextView repeatBtn(String label, final int dx, final int dy, final int ds) {
        TextView t = btnBase(label, 0xFFE3F4F7);
        final Runnable[] rep = new Runnable[1];
        rep[0] = new Runnable() {
            @Override public void run() {
                nudge(dx, dy, ds);
                h.postDelayed(this, 45);
            }
        };
        t.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    nudge(dx, dy, ds);
                    h.postDelayed(rep[0], 350);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(rep[0]);
                    return true;
                default:
                    return true;
            }
        });
        return t;
    }

    private void nudge(int dx, int dy, int ds) {
        left += dx; top += dy;
        side = Math.max(dp(80), side + ds);
        // keep the centre fixed when resizing
        if (ds != 0) { left -= ds / 2f; top -= ds / 2f; }
        canvas2.invalidate();
        updateInfo();
    }

    private void updateInfo() {
        info.setText("Kéo khung để di chuyển · kéo góc để đổi cỡ · "
                + Math.round(left) + "," + Math.round(top) + "  " + Math.round(side) + " px");
    }

    /** Current rectangle in real screen pixels. */
    private Rect currentScreenRect() {
        int[] loc = new int[2];
        canvas2.getLocationOnScreen(loc);
        int l = Math.round(left) + loc[0], t = Math.round(top) + loc[1];
        int s = Math.round(side);
        return new Rect(l, t, l + s, t + s);
    }

    /** Convert an initial screen rect into view coordinates once the view is laid out. */
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(() -> {
            int[] loc = new int[2];
            canvas2.getLocationOnScreen(loc);
            if (loc[0] != 0 || loc[1] != 0) {
                left -= loc[0]; top -= loc[1];
                canvas2.invalidate();
            }
        });
    }

    private class Canvas2 extends View {
        private final Paint dim = new Paint();
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hole = new Paint();
        private int mode = 0;               // 0 none, 1 move, 2..5 corners TL TR BL BR
        private float lx, ly;

        Canvas2(Context c) {
            super(c);
            dim.setColor(0x55000000);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp(2));
            line.setColor(CYAN);
            grid.setStyle(Paint.Style.STROKE);
            grid.setStrokeWidth(1f);
            grid.setColor(0x8826D0E6);
            handle.setColor(CYAN);
        }

        @Override protected void onDraw(Canvas c) {
            float r = left + side, b = top + side;
            // dim the outside, leave the board undimmed so the player can align edges precisely
            c.drawRect(0, 0, getWidth(), top, dim);
            c.drawRect(0, b, getWidth(), getHeight(), dim);
            c.drawRect(0, top, left, b, dim);
            c.drawRect(r, top, getWidth(), b, dim);
            float cell = side / 8f;
            for (int i = 1; i < 8; i++) {
                c.drawLine(left + i * cell, top, left + i * cell, b, grid);
                c.drawLine(left, top + i * cell, r, top + i * cell, grid);
            }
            c.drawRect(left, top, r, b, line);
            float hr = dp(9);
            c.drawCircle(left, top, hr, handle);
            c.drawCircle(r, top, hr, handle);
            c.drawCircle(left, b, hr, handle);
            c.drawCircle(r, b, hr, handle);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    float hit = dp(28);
                    float r = left + side, b = top + side;
                    if (near(x, y, left, top, hit)) mode = 2;
                    else if (near(x, y, r, top, hit)) mode = 3;
                    else if (near(x, y, left, b, hit)) mode = 4;
                    else if (near(x, y, r, b, hit)) mode = 5;
                    else if (x > left && x < r && y > top && y < b) mode = 1;
                    else mode = 0;
                    lx = x; ly = y;
                    return mode != 0;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = x - lx, dy = y - ly;
                    lx = x; ly = y;
                    if (mode == 1) { left += dx; top += dy; }
                    else if (mode >= 2) {
                        // square resize: the corner opposite the dragged one stays fixed
                        float r = left + side, b = top + side;
                        float d;
                        switch (mode) {
                            case 2: d = -(dx + dy) / 2f; left -= d; top -= d; side += d; break;
                            case 3: d = (dx - dy) / 2f; top -= d; side += d; break;
                            case 4: d = (-dx + dy) / 2f; left -= d; side += d; break;
                            default: d = (dx + dy) / 2f; side += d; break;
                        }
                        if (side < dp(80)) {
                            side = dp(80);
                            if (mode == 2) { left = r - side; top = b - side; }
                            else if (mode == 3) { top = b - side; }
                            else if (mode == 4) { left = r - side; }
                        }
                    }
                    invalidate();
                    updateInfo();
                    return true;
                }
                default:
                    mode = 0;
                    return true;
            }
        }

        private boolean near(float x, float y, float cx, float cy, float rad) {
            return Math.abs(x - cx) < rad && Math.abs(y - cy) < rad;
        }
    }
}
