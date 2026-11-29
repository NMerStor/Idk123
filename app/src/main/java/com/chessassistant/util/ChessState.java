package com.chessassistant.util;

/**
 * Tiny process-wide status holder. The capture service writes it, the Compose "Chess" tab and the
 * floating panel read it. Plain volatile fields are enough: values are only for display.
 */
public final class ChessState {
    private ChessState() {}

    public static volatile boolean captureRunning = false;
    public static volatile boolean bubbleRunning = false;
    public static volatile String status = "Chưa chạy";
    public static volatile String eval = "";
    /** "auto" while the detector owns the board, "manual" when the saved rectangle is used. */
    public static volatile String boardSource = "auto";
    public static volatile String boardInfo = "";
    public static volatile boolean paused = false;
    /** Last board rectangle seen by the capture service, real screen pixels (or null). */
    public static volatile android.graphics.Rect lastBoard = null;
}
