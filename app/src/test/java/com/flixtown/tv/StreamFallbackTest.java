package com.flixtown.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StreamFallbackTest {
    private static final String MOVIE = "http://host.example:8080/movie/user/pa%2Fss/123.mkv";

    @Test public void readsAndReplacesTheFileType() {
        assertEquals("mkv", StreamFallback.type(MOVIE));
        assertEquals("http://host.example:8080/movie/user/pa%2Fss/123.mp4", StreamFallback.withType(MOVIE, "mp4"));
        assertEquals("mp4", StreamFallback.type("http://h/series/u/p/77.MP4"));
    }

    @Test public void onlyMovieAndEpisodeAddressesSwitch() {
        assertEquals("", StreamFallback.type("http://h/live/u/p/5.ts"));
        assertEquals("", StreamFallback.type("http://10.0.2.2:8000/demo.mp4"));
        assertEquals("", StreamFallback.type(null));
        assertTrue(StreamFallback.remaining("http://h/live/u/p/5.ts", new ArrayList<>()).isEmpty());
    }

    @Test public void triesEachOtherTypeOnceInOrder() {
        List<String> tried = new ArrayList<>(Arrays.asList("mkv"));
        assertEquals(Arrays.asList("mp4", "m3u8"), StreamFallback.remaining(MOVIE, tried));
        tried.add("mp4");
        assertEquals(Arrays.asList("m3u8"), StreamFallback.remaining(MOVIE, tried));
        tried.add("m3u8");
        assertTrue(StreamFallback.remaining(MOVIE, tried).isEmpty());
        // A title stored as avi still gets all three alternatives.
        assertEquals(Arrays.asList("mp4", "mkv", "m3u8"), StreamFallback.remaining("http://h/movie/u/p/9.avi", Arrays.asList("avi")));
    }

    @Test public void onlyFileAndServerProblemsSwitch() {
        assertTrue(StreamFallback.couldHelp(false, 0));     // the file couldn't be read or decoded
        assertTrue(StreamFallback.couldHelp(true, 404));    // the server refused this file
        assertTrue(StreamFallback.couldHelp(true, 503));
        assertFalse(StreamFallback.couldHelp(true, 0));     // the internet connection failed: not the file
        assertTrue(StreamFallback.missingFile(404));
        assertTrue(StreamFallback.missingFile(410));
        assertFalse(StreamFallback.missingFile(403));       // often the account's connection limit: retried as before
    }
}
