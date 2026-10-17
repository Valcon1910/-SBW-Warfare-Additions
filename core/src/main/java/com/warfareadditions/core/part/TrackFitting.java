package com.warfareadditions.core.part;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Fitting a new track with SBW's Track item: the player holds right-click on a destroyed track (standing next to the
 * vehicle, not in it) for {@link #FIT_TICKS}. Holding right-click on an entity repeats the interaction every 4 ticks,
 * so a session survives gaps up to {@link #MAX_GAP} and restarts when the player lets go, looks at another track or
 * another vehicle. Server thread only.
 */
public final class TrackFitting {
    /** 5 seconds. */
    public static final int FIT_TICKS = 100;
    /** Longest pause between two interactions that still counts as holding right-click. */
    public static final int MAX_GAP = 8;

    private static final class Session {
        int vehicle;
        int part;
        long start;
        long last;
    }

    private final Map<UUID, Session> sessions = new HashMap<>();

    /**
     * Records one interaction of {@code player} with track {@code part} of vehicle (entity id) {@code vehicle}.
     *
     * @return ticks held so far; {@link #FIT_TICKS} or more means the track is fitted (the session is then cleared)
     */
    public int advance(UUID player, int vehicle, int part, long now) {
        Session s = sessions.get(player);
        if (s == null) {
            s = new Session();
            sessions.put(player, s);
            s.start = now;
        } else if (s.vehicle != vehicle || s.part != part || now - s.last > MAX_GAP || now < s.last) {
            s.start = now;
        }
        s.vehicle = vehicle;
        s.part = part;
        s.last = now;
        int held = (int) Math.min(FIT_TICKS, now - s.start);
        if (held >= FIT_TICKS) sessions.remove(player);
        return held;
    }

    public void cancel(UUID player) {
        sessions.remove(player);
    }

    public void clear() {
        sessions.clear();
    }
}
