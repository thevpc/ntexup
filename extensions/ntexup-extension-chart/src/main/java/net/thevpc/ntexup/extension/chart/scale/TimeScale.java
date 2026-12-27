package net.thevpc.ntexup.extension.chart.scale;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Time axis over epoch seconds (UTC). Ticks fall on calendar boundaries: days, weeks, months, quarters, years
 * (or hours and minutes for short domains), with a label that has just the precision the step needs.
 */
public class TimeScale implements Scale {
    private static final long MIN = 60, HOUR = 3600, DAY = 86400;
    private final double lo;
    private final double hi;

    public TimeScale(double lo, double hi) {
        if (!(hi > lo)) {
            hi = lo + DAY;
        }
        this.lo = lo;
        this.hi = hi;
    }

    /** Parses {@code 2026-03-14}, {@code 2026-03-14T10:30} or a plain number (epoch seconds). */
    public static double parse(String s) {
        s = s.strip();
        try {
            return LocalDate.parse(s).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        } catch (Exception ignore) {
        }
        try {
            return LocalDateTime.parse(s).toEpochSecond(ZoneOffset.UTC);
        } catch (Exception ignore) {
        }
        try {
            return Instant.parse(s).getEpochSecond();
        } catch (Exception ignore) {
        }
        if (s.matches("\\d{4}-\\d{2}")) {
            return LocalDate.parse(s + "-01").atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        }
        if (s.matches("\\d{4}")) {
            return LocalDate.of(Integer.parseInt(s), 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        }
        return Double.parseDouble(s);
    }

    @Override
    public double ratio(double value) {
        return (value - lo) / (hi - lo);
    }

    @Override
    public List<Tick> ticks(int target) {
        double span = hi - lo;
        double ideal = span / Math.max(1, target);
        List<Tick> out = new ArrayList<>();
        if (ideal < DAY) {
            long[] steps = {MIN, 5 * MIN, 15 * MIN, 30 * MIN, HOUR, 3 * HOUR, 6 * HOUR, 12 * HOUR};
            long step = steps[steps.length - 1];
            for (long s : steps) {
                if (s >= ideal) {
                    step = s;
                    break;
                }
            }
            DateTimeFormatter f = DateTimeFormatter.ofPattern(step >= DAY ? "MM-dd" : "HH:mm", Locale.ROOT);
            for (long t = (long) Math.ceil(lo / step) * step; t <= hi; t += step) {
                out.add(new Tick(ratio(t), LocalDateTime.ofEpochSecond(t, 0, ZoneOffset.UTC).format(f), true));
            }
            return out;
        }
        int months = ideal < 10 * DAY ? 0 : ideal < 45 * DAY ? 1 : ideal < 120 * DAY ? 3 : ideal < 240 * DAY ? 6 : ideal < 3 * 365 * DAY ? 12 : 12 * Math.max(1, (int) Math.round(ideal / (365.0 * DAY)));
        LocalDate start = LocalDateTime.ofEpochSecond((long) lo, 0, ZoneOffset.UTC).toLocalDate();
        if (months == 0) {
            long days = ideal < 2 * DAY ? 1 : ideal < 4 * DAY ? 2 : ideal < 8 * DAY ? 7 : 7;
            LocalDate d = days == 7 ? start.minusDays(start.getDayOfWeek().getValue() - 1L) : start;
            DateTimeFormatter f = DateTimeFormatter.ofPattern("MM-dd", Locale.ROOT);
            for (; ; d = d.plusDays(days)) {
                double t = d.atStartOfDay().toEpochSecond(ZoneOffset.UTC);
                if (t > hi) {
                    break;
                }
                if (t >= lo) {
                    out.add(new Tick(ratio(t), d.format(f), true));
                }
            }
            return out;
        }
        LocalDate d = LocalDate.of(start.getYear(), months >= 12 ? 1 : ((start.getMonthValue() - 1) / months) * months + 1, 1);
        String pattern = months >= 12 ? "yyyy" : months >= 3 ? "yyyy-MM" : "yyyy-MM";
        DateTimeFormatter f = DateTimeFormatter.ofPattern(pattern, Locale.ROOT);
        for (; ; d = d.plusMonths(months)) {
            double t = d.atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            if (t > hi) {
                break;
            }
            if (t >= lo) {
                out.add(new Tick(ratio(t), d.format(f), true));
            }
        }
        return out;
    }

    @Override
    public double min() {
        return lo;
    }

    @Override
    public double max() {
        return hi;
    }
}
