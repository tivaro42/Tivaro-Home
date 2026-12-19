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
        String event="",logo="";
        long duration,time,ended;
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
            c.setRequestProperty("Authorization","MediaBrowser Client=\"Tivaro Home\", Device=\"Android TV\", DeviceId=\""+device+"\", Version=\"1.3.0\", Token=\""+token+"\"");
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
            JSONObject tags=o.optJSONObject("ImageTags");
            String logoId=tags!=null&&tags.has("Logo")?id:o.optString("ParentLogoItemId",o.optString("SeriesId",id));
            card.logo=base+"/Items/"+logoId+"/Images/Logo?maxWidth=900&maxHeight=180";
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
}
