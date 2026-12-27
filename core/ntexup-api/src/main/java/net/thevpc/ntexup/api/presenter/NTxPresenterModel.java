package net.thevpc.ntexup.api.presenter;

/**
 * What the presenter's own window shows besides the slide: where the talk is, what the next click does, and a
 * timer against a planned length. Pure, so it is tested without a window; the presenter window only reads it.
 */
public final class NTxPresenterModel {
    private final int slides;
    private int slide;
    private int cues;
    private int cue;
    private String nextTitle;

    private long startedAt = -1;
    private long accumulated;
    private boolean running;
    private long plannedMillis;

    public NTxPresenterModel(int slides) {
        this.slides = Math.max(1, slides);
    }

    /** The slide on screen: its 0-based index, how many clicks it has, how many were made, and the next slide's title. */
    public void show(int slideIndex, int cues, int cueIndex, String nextSlideTitle) {
        this.slide = Math.max(0, Math.min(slides - 1, slideIndex));
        this.cues = Math.max(0, cues);
        this.cue = Math.max(0, Math.min(this.cues, cueIndex));
        this.nextTitle = nextSlideTitle;
    }

    public String position() {
        return "slide " + (slide + 1) + " / " + slides;
    }

    public boolean isLastSlide() {
        return slide >= slides - 1;
    }

    /** What the next press of the advance key does. */
    public String nextCue() {
        if (cue < cues) {
            return "click " + (cue + 1) + " of " + cues + " on this slide";
        }
        if (!isLastSlide()) {
            return nextTitle == null || nextTitle.isBlank() ? "next slide" : "next slide: " + nextTitle;
        }
        return "end of the talk";
    }

    // ---- timer ----

    public void setPlannedMinutes(double minutes) {
        plannedMillis = minutes <= 0 ? 0 : Math.round(minutes * 60_000);
    }

    public void start(long now) {
        if (!running) {
            startedAt = now;
            running = true;
        }
    }

    public void pause(long now) {
        if (running) {
            accumulated += now - startedAt;
            running = false;
        }
    }

    public void toggle(long now) {
        if (running) {
            pause(now);
        } else {
            start(now);
        }
    }

    public void reset() {
        accumulated = 0;
        running = false;
        startedAt = -1;
    }

    public boolean isRunning() {
        return running;
    }

    public long elapsedMillis(long now) {
        return accumulated + (running ? now - startedAt : 0);
    }

    /** True once the planned length is exceeded. */
    public boolean isOvertime(long now) {
        return plannedMillis > 0 && elapsedMillis(now) > plannedMillis;
    }

    /** {@code 12:03} alone, or {@code 12:03 / 20:00} against a plan, with a minus in front of the time left when over. */
    public String clock(long now) {
        String t = mmss(elapsedMillis(now));
        if (plannedMillis <= 0) {
            return t;
        }
        long left = plannedMillis - elapsedMillis(now);
        return t + " / " + mmss(plannedMillis) + (left < 0 ? "  (over by " + mmss(-left) + ")" : "");
    }

    static String mmss(long millis) {
        long s = Math.max(0, millis) / 1000;
        long h = s / 3600;
        return h > 0 ? String.format("%d:%02d:%02d", h, (s / 60) % 60, s % 60) : String.format("%02d:%02d", s / 60, s % 60);
    }
}
