package tv.tivaro.home;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

class Feeds {
    static final String TV="com.tivaro.player";
    static final String[] LEAGUES={"Premier League","Championship","La Liga","Bundesliga","Serie A","Ligue 1","Champions League","MLS","NFL","NBA","MLB","NHL","WNBA"};
    static final String[] PATH={"soccer/eng.1","soccer/eng.2","soccer/esp.1","soccer/ger.1","soccer/ita.1","soccer/fra.1","soccer/uefa.champions","soccer/usa.1","football/nfl","basketball/nba","baseball/mlb","hockey/nhl","basketball/wnba"};
    static class Item {
        String title,detail,image,action,owner,teams[];
        double progress;
        String score="",followed="",rating="",homeBadge="",awayBadge="",leagueBadge="",venue="",league="";
        String broadcast="",homeGoals="",awayGoals="";
        long duration,time;
        boolean live,finished;
        int position;
        Item(String t,String d,String i,String a,String o){
            title=t;detail=d;image=i;action=a;owner=o;
        }
    }
    static String field(Cursor c,String name){
        int i=c.getColumnIndex(name);
        return i<0||c.isNull(i)?"":c.getString(i);
    }
    static Map<String,List<Item>> channels(Context context){
        Map<String,List<Item>> rows=new LinkedHashMap<>();
        ContentResolver cr=context.getContentResolver();
        try(Cursor c=cr.query(Uri.parse("content://android.media.tv/channel"),null,null,null,null)){
            while(c!=null&&c.moveToNext()){
                if(!"TYPE_PREVIEW".equals(field(c,"type"))) continue;
                String pkg=field(c,"package_name"), name=field(c,"display_name");
                if(pkg.isEmpty()||name.isEmpty()) continue;
                List<Item> items=new ArrayList<>();
                try(Cursor p=cr.query(Uri.parse("content://android.media.tv/preview_program?channel="+field(c,"_id")),null,null,null,null)){
                    while(p!=null&&p.moveToNext()&&items.size()<18){
                        String action=field(p,"intent_uri"), image=field(p,"thumbnail_uri");
                        if(image.isEmpty()) image=field(p,"poster_art_uri");
                        if(!action.isEmpty()) items.add(new Item(field(p,"title"),field(p,"episode_title"),image,action,pkg));
                    }
                } catch(RuntimeException ignored){}
                if(!items.isEmpty()) rows.put((TV.equals(pkg)?"Tivaro  ·  ":"")+name,items);
            }
        } catch(RuntimeException ignored){}
        return rows;
    }
    static HttpURLConnection connect(String url,String token)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(9000);
        if(token!=null){
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Authorization","MediaBrowser Client=\"Tivaro Home\", Device=\"Android TV\", DeviceId=\""+device+"\", Version=\"1.2.0\", Token=\""+token+"\"");
        }
        return c;
    }
    static String device;
    static JSONObject json(String url,String token,JSONObject body)throws Exception{
        HttpURLConnection c=connect(url,token);
        try{
            if(body!=null){
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
            }
            try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){
                StringBuilder s=new StringBuilder();
                for(String line;(line=r.readLine())!=null;) s.append(line);
                return s.length()==0?new JSONObject():new JSONObject(s.toString());
            }
        }finally{c.disconnect();}
    }
    static List<Item> library(String base,String user,String token,boolean resume)throws Exception{
        String path=resume?"/Items/Resume?MediaTypes=Video":"/Items?Recursive=true&IncludeItemTypes=Movie,Episode&SortBy=DateCreated&SortOrder=Descending";
        JSONArray a=json(base+"/Users/"+user+path+"&Limit=16&Fields=Overview",token,null).getJSONArray("Items");
        List<Item> list=new ArrayList<>();
        for(int i=0;i<a.length();i++){
            JSONObject o=a.getJSONObject(i);
            String id=o.getString("Id"),series=o.optString("SeriesName"),title=o.getString("Name");
            String art=o.optString("ParentBackdropItemId",o.optString("SeriesId",id));
            boolean poster=art.equals(id)&&o.optJSONArray("BackdropImageTags")!=null&&o.getJSONArray("BackdropImageTags").length()==0;
            Item card=new Item(series.isEmpty()?title:series,series.isEmpty()?o.optString("ProductionYear"):title,
                base+"/Items/"+art+"/Images/"+(poster?"Primary":"Backdrop")+"/0?maxWidth=1280",id,"jelly");
            JSONObject data=o.optJSONObject("UserData");
            card.duration=o.optLong("RunTimeTicks",0)/10000L;
            card.rating=o.optString("OfficialRating","");
            if(o.optDouble("CommunityRating",0)>0)card.rating+=String.format(Locale.getDefault(),"   ★ %.1f",o.optDouble("CommunityRating"));
            if(data!=null)card.progress=data.optDouble("PlayedPercentage",0)/100;
            if(data!=null)card.position=(int)(data.optLong("PlaybackPositionTicks",0)/10000L);
            list.add(card);
        }
        return list;
    }
    static Set<String> roster(int index)throws Exception{
        String url="https://site.api.espn.com/apis/site/v2/sports/"+PATH[index]+"/teams?limit=1000";
        JSONArray teams=json(url,null,null).getJSONArray("sports").getJSONObject(0).getJSONArray("leagues")
            .getJSONObject(0).getJSONArray("teams");
        Set<String> result=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(int i=0;i<teams.length();i++)result.add(teams.getJSONObject(i).getJSONObject("team").getString("displayName"));
        return result;
    }
    static List<Item> fixtures(int index)throws Exception{
        String path="https://site.api.espn.com/apis/site/v2/sports/"+PATH[index]+"/scoreboard";
        java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyyMMdd",Locale.US);
        Calendar start=Calendar.getInstance(),end=Calendar.getInstance();
        start.add(Calendar.DATE,-3);
        end.add(Calendar.DATE,7);
        JSONObject board;
        try{
            board=json(path+"?dates="+fmt.format(start.getTime())+"-"+fmt.format(end.getTime())+"&limit=100",null,null);
        }catch(IOException|JSONException failure){
            board=json(path,null,null);
        }
        JSONArray games=board.getJSONArray("events"),jsonLeagues=board.optJSONArray("leagues");
        List<Item> result=new ArrayList<>(), finals=new ArrayList<>();
        for(int i=0;i<games.length();i++){
            JSONObject game=games.getJSONObject(i), status=game.getJSONObject("status").getJSONObject("type");
            JSONArray pair=game.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
            if(pair.length()!=2)continue;
            JSONObject a=pair.getJSONObject(0),b=pair.getJSONObject(1);
            String state=status.getString("state");
            String label=status.optString("shortDetail");
            boolean pre=state.equals("pre"), live=state.equals("in");
            if(pre){
                try{label=java.time.OffsetDateTime.parse(game.getString("date")).atZoneSameInstant(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM  ·  HH:mm"));}catch(Exception ignored){}
            }
            String[] teams={a.getJSONObject("team").getString("displayName"),b.getJSONObject("team").getString("displayName")};
            String score=pre?"  v  ":"   "+a.optString("score")+" – "+b.optString("score")+"   ";
            Item item=new Item(a.getJSONObject("team").optString("abbreviation")+score+b.getJSONObject("team").optString("abbreviation"),(live?"LIVE  ·  ":"")+label,"","scores","sport");
            item.teams=teams;
            item.homeBadge=a.getJSONObject("team").optString("logo");
            item.awayBadge=b.getJSONObject("team").optString("logo");
            item.league=LEAGUES[index];item.live=live;item.finished=state.equals("post");
            JSONObject venue=game.getJSONArray("competitions").getJSONObject(0).optJSONObject("venue");
            if(venue!=null)item.venue=venue.optString("fullName");
            try{item.time=java.time.Instant.parse(game.getString("date")).toEpochMilli();}catch(Exception ignored){
                try{item.time=java.time.OffsetDateTime.parse(game.getString("date")).toInstant().toEpochMilli();}catch(Exception ignoredDate){}
            }
            JSONArray comps=jsonLeagues;
            if(comps!=null&&comps.length()>0){
                JSONArray logos=comps.getJSONObject(0).optJSONArray("logos");
                if(logos!=null&&logos.length()>0)item.leagueBadge=logos.getJSONObject(0).optString("href");
            }
            if(!pre)item.score=a.optString("score")+" : "+b.optString("score");
            if(live)result.add(0,item);else if(pre)result.add(item);else finals.add(0,item);
        }
        if(result.size()>22)result=new ArrayList<>(result.subList(0,22));
        result.addAll(finals.subList(0,Math.min(10,finals.size())));
        return result;
    }
}
