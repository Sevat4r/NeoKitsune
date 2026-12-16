package com.sevatar.neokitsune.mood;

import java.util.function.BooleanSupplier;

/**
 * A companion's feeling towards its owner, as one number from -127 to 127 (0 = neutral).
 * The language model never sees the number, only the text of the current band.
 *
 * Every method that changes the value returns how many bands it moved: positive = up,
 * negative = down, 0 = same band. All timings are in game ticks (20 per second).
 * Plain Java on purpose (no Minecraft classes), so it can be tested on its own.
 */
public final class Mood {

    public static final int MIN = -127;
    public static final int MAX = 127;

    /** A band only changes once the value is this far past its edge (stops flicker). */
    private static final int HYSTERESIS = 5;

    // The owner hurting her: per hit, with a cap per window so one fight isn't a spiral
    private static final int HIT_PENALTY = 6;
    private static final long HIT_WINDOW_TICKS = 20L * 60;
    private static final int HIT_WINDOW_CAP = 30;

    // Positive care (feeding): a budget per in-game day, so it can't be farmed
    private static final long GAIN_DAY_TICKS = 24000L;
    private static final int GAIN_DAY_BUDGET = 30;

    // Time together raises mood by 1 per minute, but only up to this value (devoted needs gifts)
    private static final int TOGETHER_TICKS = 20 * 60;
    private static final int TOGETHER_MAX_VALUE = 60;

    // Drift back to neutral: forgives faster than it forgets affection
    private static final int NEGATIVE_DRIFT_TICKS = 20 * 60;
    private static final int POSITIVE_DRIFT_TICKS = 20 * 120;

    private int value;
    private MoodBand band = MoodBand.NEUTRAL;

    private long hitWindowStart = Long.MIN_VALUE / 2;
    private int hitWindowLost;
    private long gainDayStart = Long.MIN_VALUE / 2;
    private int gainDayUsed;
    private int togetherTimer;
    private int driftTimer;

    public int value() {
        return value;
    }

    public MoodBand band() {
        return band;
    }

    // ------------------------------------------------------------- changes

    public int change(int delta) {
        return set(value + delta);
    }

    public int set(int newValue) {
        MoodBand before = band;
        value = Math.max(MIN, Math.min(MAX, newValue));
        band = resolve(value, band);
        return band.ordinal() - before.ordinal();
    }

    /** The owner hit her. Capped per minute so a single accident is not a spiral. */
    public int hurtByOwner(long now) {
        if (now - hitWindowStart > HIT_WINDOW_TICKS) {
            hitWindowStart = now;
            hitWindowLost = 0;
        }
        int allowed = Math.min(HIT_PENALTY, HIT_WINDOW_CAP - hitWindowLost);
        if (allowed <= 0) {
            return 0;
        }
        hitWindowLost += allowed;
        return change(-allowed);
    }

    /** Positive care such as feeding. Limited by a daily budget. */
    public int gainFromCare(int delta, long now) {
        if (now - gainDayStart >= GAIN_DAY_TICKS) {
            gainDayStart = now;
            gainDayUsed = 0;
        }
        int allowed = Math.min(delta, GAIN_DAY_BUDGET - gainDayUsed);
        if (allowed <= 0) {
            return 0;
        }
        gainDayUsed += allowed;
        return change(allowed);
    }

    /** Call once per tick on the server. ownerNear is only asked about once a minute. */
    public int tick(BooleanSupplier ownerNear) {
        int shift = 0;

        if (++togetherTimer >= TOGETHER_TICKS) {
            togetherTimer = 0;
            if (value < TOGETHER_MAX_VALUE && ownerNear.getAsBoolean()) {
                shift += change(1);
            }
        }

        int driftInterval = value < 0 ? NEGATIVE_DRIFT_TICKS : POSITIVE_DRIFT_TICKS;
        if (++driftTimer >= driftInterval) {
            driftTimer = 0;
            if (value < 0) {
                shift += change(1);
            } else if (value > 0) {
                shift += change(-1);
            }
        }
        return shift;
    }

    // ---------------------------------------------------------------- bands

    /** Keeps the current band while the value is within HYSTERESIS of its edges. */
    static MoodBand resolve(int value, MoodBand current) {
        if (value >= current.min - HYSTERESIS && value <= current.max + HYSTERESIS) {
            return current;
        }
        return MoodBand.of(value);
    }

    // ------------------------------------------------------------- saving

    public long gainDayStart() {
        return gainDayStart;
    }

    public int gainDayUsed() {
        return gainDayUsed;
    }

    /** Restores saved state. A bad band number is repaired from the value. */
    public void restore(int savedValue, int savedBandOrdinal, long savedGainDayStart, int savedGainDayUsed) {
        value = Math.max(MIN, Math.min(MAX, savedValue));
        MoodBand[] bands = MoodBand.values();
        MoodBand saved = savedBandOrdinal >= 0 && savedBandOrdinal < bands.length
                ? bands[savedBandOrdinal]
                : MoodBand.of(value);
        band = resolve(value, saved);
        gainDayStart = savedGainDayStart;
        gainDayUsed = Math.max(0, savedGainDayUsed);
    }
}
