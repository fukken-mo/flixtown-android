package com.flixtown.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Video won't play": IPTV servers often keep a title in more than one form (the stored file, a remux
 * to mp4 or mkv, an HLS version), and one of them can be missing or broken while another plays. When a
 * movie or episode fails for a reason another file could fix (the server refused it with an HTTP error,
 * or the file itself could not be read or decoded), the player asks the server for the same title as
 * another file type before showing "This title couldn't be played". A plain connection failure is the
 * internet, not the file, so it never switches. Pure logic; the player keeps which types it has tried.
 */
final class StreamFallback {
    /** Tried in this order after the title's own type. */
    static final String[] TYPES = {"mp4", "mkv", "m3u8"};
    private static final Pattern STREAM = Pattern.compile("^(.*/(?:movie|series)/[^?#]*/[^/?#]+)\\.([A-Za-z0-9]{2,5})$");

    private StreamFallback() {}

    /** The file type at the end of a movie or episode address ("mkv"), or "" for any other address. */
    static String type(String url) {
        if (url == null) return "";
        Matcher m = STREAM.matcher(url);
        return m.matches() ? m.group(2).toLowerCase(Locale.US) : "";
    }

    /** The types still worth asking for, in order, given those already tried (the current one included). */
    static List<String> remaining(String url, List<String> tried) {
        List<String> out = new ArrayList<>();
        if (type(url).isEmpty()) return out;
        for (String t : TYPES) if (!contains(tried, t)) out.add(t);
        return out;
    }

    /** The same title as another file type. */
    static String withType(String url, String type) {
        Matcher m = STREAM.matcher(url == null ? "" : url);
        return m.matches() ? m.group(1) + "." + type : url;
    }

    /**
     * Whether another file type could help with this failure. {@code httpStatus} is the server's answer
     * (0 when there was none, for example a connection that failed or timed out).
     */
    static boolean couldHelp(boolean connectionError, int httpStatus) {
        return !connectionError || httpStatus >= 400;
    }

    /** "Not found" / "gone": this file type isn't on the server, so retrying it is pointless. Switch at once. */
    static boolean missingFile(int httpStatus) {
        return httpStatus == 404 || httpStatus == 410;
    }

    private static boolean contains(List<String> list, String type) {
        for (String s : list) if (s.equalsIgnoreCase(type)) return true;
        return false;
    }
}
