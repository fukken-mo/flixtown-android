package com.flixtown.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class SeriesResumeTest {
    /** Three seasons of three episodes: ids 101..103, 201..203, 301..303. */
    private static List<JSONObject> show() throws Exception {
        List<JSONObject> out = new ArrayList<>();
        for (int s = 1; s <= 3; s++) for (int e = 1; e <= 3; e++)
            out.add(new JSONObject().put("id", String.valueOf(s * 100 + e)).put("season", s).put("episode_num", e));
        return out;
    }
    private static SeriesResume.Watched watched(String... ids) { Set<String> w = new HashSet<>(Arrays.asList(ids)); return w::contains; }

    @Test public void theSavedEpisodeWins() throws Exception {
        assertEquals(7, SeriesResume.pick(show(), "302", Arrays.asList("S1 · E1"), watched("101", "203")));
    }
    @Test public void anotherListingsLabelFindsTheSameEpisodeByNumber() throws Exception {
        // Progress saved under another listing of the show: its episode ids differ, its numbers don't.
        assertEquals(4, SeriesResume.pick(show(), "", Arrays.asList("", "S2 · E2   Magnum Opus"), null));
        assertEquals(4, SeriesResume.pick(show(), "999", Arrays.asList("S2 · E2"), null));   // a stale saved id
    }
    @Test public void otherwiseTheEpisodeAfterTheLastWatchedOne() throws Exception {
        assertEquals(6, SeriesResume.pick(show(), "", Arrays.asList("", null), watched("101", "102", "203")));
        assertEquals(8, SeriesResume.pick(show(), "", new ArrayList<>(), watched("303")));      // the last episode stays
    }
    @Test public void nothingKnownOpensAsBefore() throws Exception {
        assertEquals(-1, SeriesResume.pick(show(), "", Arrays.asList("", "no numbers here"), watched()));
        assertEquals(-1, SeriesResume.pick(new ArrayList<>(), "101", null, null));
    }
    @Test public void readsSeasonAndEpisodeFromLabels() {
        assertArrayEquals(new int[]{4, 5}, SeriesResume.numbers("S4 · E5   Magnum Opus"));
        assertArrayEquals(new int[]{12, 103}, SeriesResume.numbers("S12 · E103"));
        assertNull(SeriesResume.numbers("E5   Pilot"));
        assertNull(SeriesResume.numbers(null));
    }
}
