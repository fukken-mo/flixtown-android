package com.flixtown.tv;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Which episode a show's page opens on. In order:
 * 1. the episode saved for this listing of the show;
 * 2. the same season and episode number as a saved label ("S4 · E5   Title"), this listing's own or that of
 *    another listing of the same show (IPTV catalogs often list one show in several categories, each with its
 *    own ID, so progress saved under one listing is otherwise invisible from the others);
 * 3. the episode after the last one marked watched (or that one, when it is the last episode).
 * -1 when none applies: the page opens on the first season as before. Pure logic, no Android.
 */
final class SeriesResume {
    interface Watched { boolean of(String episodeId); }
    private static final Pattern LABEL = Pattern.compile("S(\\d{1,4})\\s*·\\s*E(\\d{1,5})");

    private SeriesResume() {}

    /** {season, episode} from a saved label, or null. */
    static int[] numbers(String label) {
        if (label == null) return null;
        Matcher m = LABEL.matcher(label);
        if (!m.find()) return null;
        try { return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))}; }
        catch (NumberFormatException e) { return null; }
    }

    /**
     * @param ordered  every episode in watching order (season by season); each has "id", "season" and "episode_num"
     * @param savedId  the episode saved for this listing ("" if none)
     * @param labels   saved labels to match by number, most relevant first (nulls ignored)
     */
    static int pick(List<JSONObject> ordered, String savedId, List<String> labels, Watched watched) {
        if (ordered == null || ordered.isEmpty()) return -1;
        if (savedId != null && !savedId.isEmpty())
            for (int i = 0; i < ordered.size(); i++) if (savedId.equals(ordered.get(i).optString("id"))) return i;
        if (labels != null) for (String label : labels) {
            int[] n = numbers(label);
            if (n == null) continue;
            for (int i = 0; i < ordered.size(); i++) {
                JSONObject ep = ordered.get(i);
                if (ep.optInt("season", -1) == n[0] && ep.optInt("episode_num", -1) == n[1]) return i;
            }
        }
        if (watched != null) for (int i = ordered.size() - 1; i >= 0; i--) {
            if (watched.of(ordered.get(i).optString("id"))) return Math.min(i + 1, ordered.size() - 1);
        }
        return -1;
    }
}
