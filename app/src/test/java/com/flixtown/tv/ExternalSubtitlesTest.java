package com.flixtown.tv;

import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ExternalSubtitlesTest {
    private static final String ENDPOINT="https://panel.example/api/subtitles/movie/4368?username=test&password=p%26x";
    private JSONObject track(String name,String mime)throws Exception{
        return new JSONObject().put("name",name).put("mime",mime).put("language","en").put("hearing_impaired",true);
    }
    private JSONObject reply(JSONArray tracks)throws Exception{return new JSONObject().put("schema",1).put("tracks",tracks);}
    @Test public void sidecarUsesAuthenticatedSameOriginAndEscapedFilename()throws Exception{
        JSONObject t=track("Godzilla Minus One (2023).en.hi.srt","application/x-subrip").put("url","https://evil.example/steal");
        List<ExternalSubtitles.Track> tracks=ExternalSubtitles.parse(ENDPOINT,reply(new JSONArray().put(t)));
        assertEquals(1,tracks.size());
        ExternalSubtitles.Track s=tracks.get(0);
        assertTrue(s.url.startsWith(ENDPOINT.replace("?","/file?")));
        assertTrue(s.url.endsWith("&name=Godzilla+Minus+One+%282023%29.en.hi.srt"));
        assertFalse(s.url.contains("evil.example"));assertTrue(s.hearingImpaired);
    }
    @Test public void rejectsPathsMimeAndDuplicates()throws Exception{
        JSONArray a=new JSONArray().put(track("../secret.srt","application/x-subrip"))
            .put(track("folder\\secret.srt","application/x-subrip"))
            .put(track("movie.en.srt","text/html"))
            .put(track("good.en.srt","application/x-subrip")).put(track("good.en.srt","application/x-subrip"));
        assertEquals(1,ExternalSubtitles.parse(ENDPOINT,reply(a)).size());
    }
    @Test public void supportsVttAndLimitsTracks()throws Exception{
        JSONArray a=new JSONArray();for(int i=0;i<40;i++)a.put(track("movie.en."+i+".vtt","text/vtt"));
        List<ExternalSubtitles.Track> tracks=ExternalSubtitles.parse(ENDPOINT,reply(a));
        assertEquals(32,tracks.size());assertEquals("text/vtt",tracks.get(0).mime);
    }
    @Test public void emptyIsValidButUnknownSchemaIsNot()throws Exception{
        assertTrue(ExternalSubtitles.parse(ENDPOINT,reply(new JSONArray())).isEmpty());
        try{ExternalSubtitles.parse(ENDPOINT,new JSONObject().put("schema",2));fail();}catch(java.io.IOException expected){}
    }
    private ExternalSubtitles.Track t(String name,String lang,boolean hi,boolean forced){
        return new ExternalSubtitles.Track(name,lang,"application/x-subrip","https://x/"+name,hi,forced);
    }
    @Test public void attachesPreferredLanguageFirstThenEnglishAtMostThree(){
        List<ExternalSubtitles.Track> all=Arrays.asList(t("a.fr.srt","fr",false,false),t("a.en.hi.srt","en",true,false),
            t("a.es.srt","es",false,false),t("a.en.srt","en",false,false),t("a.es.forced.srt","es",false,true),t("a.de.srt","de",false,false));
        List<ExternalSubtitles.Track> picked=ExternalSubtitles.attachable(all,"spa");     // three-letter code from a stream
        assertEquals(ExternalSubtitles.ATTACH_LIMIT,picked.size());
        assertEquals("a.es.srt",picked.get(0).name);            // full before forced
        assertEquals("a.es.forced.srt",picked.get(1).name);
        assertEquals("a.en.srt",picked.get(2).name);            // then English, full before SDH
        assertEquals(2,ExternalSubtitles.attachable(all.subList(0,2),"en").size());
        assertTrue(ExternalSubtitles.attachable(Collections.emptyList(),"en").isEmpty());
    }
    @Test public void languageMatchingIgnoresUndeterminedAndCodeLength(){
        assertTrue(ExternalSubtitles.sameLanguage("en","eng"));
        assertTrue(ExternalSubtitles.sameLanguage("pt-br","pt"));
        assertFalse(ExternalSubtitles.sameLanguage("und","und"));
        assertFalse(ExternalSubtitles.sameLanguage("en",""));
    }
    @Test public void cacheReturnsRememberedTracksPerEndpoint(){
        String e="https://panel.example/api/subtitles/movie/1?username=a&password=b";
        assertNull(ExternalSubtitles.cached(e));
        ExternalSubtitles.remember(e,Collections.singletonList(t("x.en.srt","en",false,false)));
        assertEquals("x.en.srt",ExternalSubtitles.cached(e).get(0).name);
        assertNull(ExternalSubtitles.cached(e+"2"));
    }
}
