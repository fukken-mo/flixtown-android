package com.flixtown.tv;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class Catalog {
    static final class Category {final String id,name;Category(String id,String name){this.id=id;this.name=name;}}
    static List<Category> parseCategories(String json){ArrayList<Category> list=new ArrayList<>();try{
        JSONArray array=new JSONArray(json);for(int i=0;i<array.length();i++){
            JSONObject o=array.optJSONObject(i);if(o!=null)list.add(new Category(o.optString("category_id"),o.optString("category_name","Category")));
        }}catch(Exception ignored){}return list;}

    /** In-memory copy of the catalog for this process, shared by Home, Details and Actor pages. */
    static final class Store {
        static volatile List<Item> movies=java.util.Collections.emptyList(),series=java.util.Collections.emptyList();
        static void set(List<Item> m,List<Item> s){movies=new ArrayList<>(m);series=new ArrayList<>(s);findPlaceholders();}
        /**
         * Images that stand in for missing artwork: the panel puts its own logo (or a default picture) on every
         * title that has none, so one address used by two or more different titles is never real artwork.
         */
        private static volatile java.util.Set<String> placeholders=java.util.Collections.emptySet();
        static boolean placeholder(String url){return url!=null && !url.isEmpty() && placeholders.contains(url.trim());}
        private static void findPlaceholders(){
            java.util.Map<String,Integer> uses=new java.util.HashMap<>();
            for(List<Item> list:java.util.Arrays.asList(movies,series))for(Item i:list){
                java.util.Set<String> mine=new java.util.HashSet<>();
                if(!i.poster.isEmpty())mine.add(i.poster.trim());if(!i.backdrop.isEmpty())mine.add(i.backdrop.trim());
                for(String u:mine)uses.merge(u,1,Integer::sum);}
            java.util.Set<String> found=new java.util.HashSet<>();
            for(java.util.Map.Entry<String,Integer> e:uses.entrySet())if(e.getValue()>=2)found.add(e.getKey());
            placeholders=found;
        }
        static boolean loaded(){return !movies.isEmpty()||!series.isEmpty();}
    }

    /** Titles from the same category (then best rated of the same kind), never including the title itself. */
    static List<Item> similar(Item self,List<Item> pool,int limit){
        ArrayList<Item> same=new ArrayList<>(),rest=new ArrayList<>();
        for(Item item:pool){if(item.id.equals(self.id))continue;
            if(!self.categoryId.isEmpty() && self.categoryId.equals(item.categoryId))same.add(item);else rest.add(item);}
        java.util.Comparator<Item> order=(a,b)->{double ra=Ratings.value(a),rb=Ratings.value(b);
            return ra!=rb?Double.compare(rb,ra):Integer.compare(b.added,a.added);};
        same.sort(order);
        ArrayList<Item> out=new ArrayList<>(same.subList(0,Math.min(limit,same.size())));
        if(out.size()<limit)out.addAll(topRated(rest,limit-out.size()));
        return out;
    }
    static final class Item {
        final String id,title,poster,backdrop,kind,extension,categoryId,overview,genre;
        /** TMDB ID when the provider sends one ("tmdb" / "tmdb_id"); only a hint, verified by the panel. */
        final String tmdbId;
        final long releaseAt;
        /** Movies: when the title was added to the server. Series: Xtream only has last_modified here. */
        final int year,added;
        /** Series only: Xtream's last_modified. Providers often touch it for every series at once,
         *  so on its own it never proves anything is new (see SeriesNews). */
        final int lastModified;
        /** True when the server sent real landscape artwork (the backdrop field falls back to the poster). */
        boolean hasBackdrop(){return !backdrop.isEmpty() && !backdrop.equals(poster) && !Store.placeholder(backdrop);}
        /** Full release/premiere dates only. Upload times and year-only metadata never earn NEW. */
        long releaseDate(){long tmdb=Ratings.releaseDate(this);return tmdb>0?tmdb:releaseAt;}
        boolean isNew(){return ReleaseDates.recent(releaseDate(),System.currentTimeMillis()/1000);}
        /** "4K"/"UHD" in the title the server gave it. */
        boolean isUhd(){String t=title.toUpperCase(java.util.Locale.US);return t.contains("4K")||t.contains("UHD")||t.contains("2160");}
        String key(){return kind+":"+id;}
        Item(JSONObject j,String kind) {
            this.kind=kind; id=j.optString("stream_id",j.optString("series_id",""));
            title=j.optString("name",j.optString("title","Untitled"));
            poster=j.optString("stream_icon",j.optString("cover",""));
            String bg=j.optString("backdrop_path","");
            if (bg.startsWith("[")) { JSONArray a=j.optJSONArray("backdrop_path"); bg=a!=null ? a.optString(0,"") : ""; }
            backdrop=bg.isEmpty()?poster:bg;
            extension=j.optString("container_extension","mp4");
            categoryId=j.optString("category_id","");
            overview=j.optString("plot",j.optString("description",""));
            genre=j.optString("genre","").trim();
            String tmdb=j.optString("tmdb",j.optString("tmdb_id","")).trim();
            tmdbId=tmdb.matches("\\d{1,9}") && !tmdb.equals("0")?tmdb:"";
            lastModified=number(j,"last_modified");
            int a=number(j,"added");added=a>0?a:lastModified;
            year=yearOf(j,title);
            long release=0;
            String[] dates="series".equals(kind)?new String[]{"first_air_date","releaseDate","release_date","releasedate"}:
                new String[]{"release_date","releaseDate","releasedate"};
            for(String field:dates){release=ReleaseDates.parse(j.optString(field,"").trim());if(release>0)break;}
            releaseAt=release;
        }
        private static int number(JSONObject j,String name){
            try{return (int)Long.parseLong(j.optString(name,"0").trim());}catch(Exception e){return 0;}}
        /** "year", else the release date, else a "(2019)" at the end of the provider's title. */
        private static int yearOf(JSONObject j,String title){
            int y=number(j,"year");if(y>1870 && y<2100)return y;
            for(String f:new String[]{"releaseDate","release_date","releasedate"}){String d=j.optString(f,"");
                if(d.length()>=4 && d.substring(0,4).matches("(18|19|20)\\d{2}"))return Integer.parseInt(d.substring(0,4));}
            return TitleMatch.clean(title).year;
        }
    }
    static List<Item> parse(String json,String kind) {
        ArrayList<Item> items=new ArrayList<>();
        try { JSONArray array=new JSONArray(json); for(int i=0;i<array.length();i++) {
            JSONObject j=array.optJSONObject(i); if(j!=null) { Item item=new Item(j,kind); if(!item.id.isEmpty())items.add(item); }
        }} catch (Exception ignored) {} return items;
    }
    static List<Item> recent(List<Item> original,int limit) {
        java.util.PriorityQueue<Item> queue=new java.util.PriorityQueue<>(Math.max(1,limit),
            (a,b)->Integer.compare(a.added,b.added));
        for(Item item:original){if(queue.size()<limit)queue.add(item);
            else if(item.added>queue.peek().added){queue.poll();queue.add(item);}}
        ArrayList<Item> sorted=new ArrayList<>(queue);sorted.sort((a,b)->Integer.compare(b.added,a.added));return sorted;
    }
    /** Best TMDB-rated first (titles without a known rating last, newest first). */
    static List<Item> topRated(List<Item> original,int limit) {
        ArrayList<Item> sorted=new ArrayList<>(original);
        Collections.sort(sorted,(a,b)->{double ra=Ratings.value(a),rb=Ratings.value(b);
            return ra!=rb?Double.compare(rb,ra):Integer.compare(b.added,a.added);});
        return limit<sorted.size()?new ArrayList<>(sorted.subList(0,limit)):sorted;
    }
    /** Viewing progress saved by the player, used by the Continue Watching cards. */
    static final class Progress {final long position,duration;final String label,art;final boolean upNext;
        Progress(long p,long d,String l,String a,boolean n){position=p;duration=d;label=l;art=a;upNext=n;}
        int percent(){return duration>0?(int)Math.max(0,Math.min(100,position*100/duration)):0;}
        long remainingMinutes(){return duration>position?Math.max(1,(duration-position)/60000):0;}}
    static Progress progress(Context c,Item item){
        String key=item.key();android.content.SharedPreferences p=Api.prefs(c);
        long pos=p.getLong("resume_position_"+key,0),dur=p.getLong("resume_duration_"+key,0);
        boolean upNext="series".equals(item.kind) && pos<15000 && !p.getString("resume_episode_"+key,"").isEmpty();
        return new Progress(pos,dur,p.getString("resume_label_"+key,""),p.getString("resume_art_"+key,""),upNext);
    }
    static List<Item> alphabetical(List<Item> original) {
        ArrayList<Item> sorted=new ArrayList<>(original);sorted.sort((a,b)->a.title.compareToIgnoreCase(b.title));return sorted;
    }
    static List<Item> continueWatching(Context c,List<Item> movies,List<Item> series) {
        String[] keys=Api.prefs(c).getString("continue_ids","").split(",");
        java.util.Map<String,Integer> wanted=new java.util.HashMap<>();
        for(String key:keys) {
            if(key.isEmpty() || wanted.containsKey(key))continue;
            boolean started=Api.prefs(c).getLong("resume_position_"+key,0)>=15000;
            // A finished episode leaves the next episode queued at 0:00; the show stays in the row.
            boolean upNext=key.startsWith("series:") && !Api.prefs(c).getString("resume_episode_"+key,"").isEmpty();
            if(started || upNext)wanted.put(key,wanted.size());
        }
        Item[] ordered=new Item[wanted.size()];
        if(!wanted.isEmpty()) {
            for(Item item:movies){Integer at=wanted.get("movie:"+item.id);if(at!=null)ordered[at]=item;}
            for(Item item:series){Integer at=wanted.get("series:"+item.id);if(at!=null)ordered[at]=item;}
        }
        List<Item> result=new ArrayList<>();
        for(Item item:ordered)if(item!=null)result.add(item);
        return result;
    }
    static void remember(Context c,Item item) { remember(c,item.kind+":"+item.id); }
    /** An episode was finished but the one after it is not known yet: Details moves the show on (see resolveFinished). */
    static final String DONE="resume_done_";
    static void saveProgress(Context c,String kind,String id,String episodeId,String episodeExt,
                             String nextId,String nextExt,long position,long duration) {
        saveProgress(c,kind,id,episodeId,episodeExt,nextId,nextExt,position,duration,true);
    }
    /**
     * Saves where playback is, however close to the end: being near the end is not finishing. Only a
     * normal end of playback (or Up next's Play now) calls {@link #markFinished}, and Mark as watched sets
     * the watched flag itself, so an error or Back in the closing credits keeps this episode and its
     * position in Continue Watching. {@code endKnown} is unused here; kept for the callers' signature.
     */
    static void saveProgress(Context c,String kind,String id,String episodeId,String episodeExt,
                             String nextId,String nextExt,long position,long duration,boolean endKnown) {
        if(kind==null || id==null || id.isEmpty() || position<15000)return;
        String key=kind+":"+id;
        android.content.SharedPreferences.Editor edit=Api.prefs(c).edit();
        edit.putLong("resume_position_"+key,position).putLong("resume_duration_"+key,duration).remove(DONE+key);
        if("series".equals(kind)){
            edit.putString("resume_episode_"+key,episodeId==null?"":episodeId);
            edit.putString("resume_extension_"+key,episodeExt==null?"mp4":episodeExt);
            edit.putString("resume_next_"+key,nextId==null?"":nextId);
            edit.putString("resume_next_ext_"+key,nextExt==null?"mp4":nextExt);
        }
        edit.apply();
        remember(c,key);
    }
    /** Played to the end. Movie: forget it. Episode: queue the next episode so Continue Watching moves on. */
    static void markFinished(Context c,String kind,String id,String nextId,String nextExt) {
        markFinished(c,kind,id,null,null,nextId,nextExt,true);
    }
    static void markFinished(Context c,String kind,String id,String episodeId,String episodeExt,String nextId,String nextExt,boolean endKnown) {
        if("movie".equals(kind)||("series".equals(kind)&&episodeId!=null&&!episodeId.isEmpty()))
            Api.prefs(c).edit().putBoolean(ViewerOptions.watchedKey(kind,id,episodeId),true)
                .remove("watched_coverage_"+ViewerOptions.watchedKey(kind,id,episodeId)).apply();
        String key=kind+":"+id;
        boolean noNext=nextId==null || nextId.isEmpty();
        if("series".equals(kind) && noNext && !endKnown && episodeId!=null && !episodeId.isEmpty()){
            // Not necessarily the last episode: keep the show in Continue Watching on the finished episode.
            Api.prefs(c).edit().remove("resume_position_"+key).remove("resume_duration_"+key).remove("resume_label_"+key)
                .putString("resume_episode_"+key,episodeId).putString("resume_extension_"+key,episodeExt==null||episodeExt.isEmpty()?"mp4":episodeExt)
                .putString("resume_next_"+key,"").putString("resume_next_ext_"+key,"mp4").putBoolean(DONE+key,true).apply();
            remember(c,key);return;
        }
        if(!"series".equals(kind) || noNext){clearProgress(c,kind,id);return;}
        Api.prefs(c).edit().remove("resume_position_"+key).remove("resume_duration_"+key).remove(DONE+key)
            .putString("resume_episode_"+key,nextId).putString("resume_extension_"+key,nextExt==null||nextExt.isEmpty()?"mp4":nextExt)
            .putString("resume_next_"+key,"").putString("resume_next_ext_"+key,"mp4").apply();
        remember(c,key);
    }
    /** A deliberate episode switch is a new resume target, even before fifteen seconds play. */
    static void selectEpisode(Context c,String id,String episodeId,String episodeExt,String nextId,String nextExt,String label){
        if(id==null||id.isEmpty()||episodeId==null||episodeId.isEmpty())return;
        String key="series:"+id;
        Api.prefs(c).edit().putString("resume_episode_"+key,episodeId).putString("resume_extension_"+key,episodeExt)
            .putString("resume_next_"+key,nextId).putString("resume_next_ext_"+key,nextExt)
            .putString("resume_label_"+key,label).remove("resume_position_"+key).remove("resume_duration_"+key)
            .remove("resume_art_"+key).remove(DONE+key).apply();
        remember(c,key);
    }
    private static void remember(Context c,String key) {
        String existing=Api.prefs(c).getString("continue_ids","");
        StringBuilder s=new StringBuilder(key);
        for(String other:existing.split(",")) if(!other.isEmpty()&&!other.equals(key)&&s.length()<500) s.append(',').append(other);
        Api.prefs(c).edit().putString("continue_ids",s.toString()).apply();
    }
    static void clearProgress(Context c,String kind,String id) {
        String key=kind+":"+id;
        StringBuilder updated=new StringBuilder();
        for(String other:Api.prefs(c).getString("continue_ids","").split(","))
            if(!other.isEmpty()&&!other.equals(key)){if(updated.length()>0)updated.append(',');updated.append(other);}
        Api.prefs(c).edit().remove("resume_position_"+key).remove("resume_duration_"+key)
            .remove("resume_label_"+key).remove("resume_art_"+key)
            .remove("resume_episode_"+key).remove("resume_extension_"+key)
            .remove("resume_next_"+key).remove("resume_next_ext_"+key).remove(DONE+key)
            .putString("continue_ids",updated.toString()).apply();
    }
}
