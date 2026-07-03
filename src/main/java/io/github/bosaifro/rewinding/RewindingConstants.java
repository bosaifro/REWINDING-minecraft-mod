// Defines shared limits and timing constants for Rewinding.

package io.github.bosaifro.rewinding;

public final class RewindingConstants {
    private RewindingConstants() {}

    public static final int RING_CAPACITY = 1 << 18;
    public static final int TARGET_DURATION_TICKS = 60;
    public static final int MAX_EVENTS_PER_TICK = 256;
    public static final int MAX_EFFECTS_PER_TICK = 8;
    public static final int SUFFOCATE_RETRY_TICKS = 60;
    public static final int LIFT_SEARCH_UP = 8;
    public static final int SAVE_RADIUS_CHUNKS = 8;

    public static final int MIN_AUTO_SAVE_INTERVAL_TICKS = 200;
    public static final int MAX_AUTO_SAVE_INTERVAL_TICKS = 20 * 60 * 60 * 24;
    public static final int MAX_REGION_RADIUS_CHUNKS = 32;
    public static final int MAX_INSTANT_UNDO_WINDOW_TICKS = 20 * 60 * 60;

    public static final int PROGRESS_REPORT_INTERVAL_TICKS = 20;
}
