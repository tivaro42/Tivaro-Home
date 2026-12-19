package tv.tivaro.home;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;
import static tv.tivaro.home.Feeds.*;

final class Companion {
    static final String TV_ROW="Favourite TV programmes", TEAMS="Favourite teams";
    static final Uri URI=Uri.parse("content://com.tivaro.player.home");
    static Bundle request(Context c,String method,String arg){
        try{
            PackageManager pm=c.getPackageManager();
            ProviderInfo provider=pm.resolveContentProvider(URI.getAuthority(),0);
            if(provider==null||!TV.equals(provider.packageName))return null;
            android.content.pm.Signature[] certs=pm.getPackageInfo(TV,PackageManager.GET_SIGNATURES).signatures;
            if(certs.length!=1)return null;
            StringBuilder hash=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(certs[0].toByteArray()))hash.append(String.format("%02x",b&255));
            if(!hash.toString().equals("543d97b1b2a28b615e0a4f0c6ca24eeb5f69aeabb5971e197adef2cae2ebafed"))return null;
            return c.getContentResolver().call(URI,method,arg,null);
        }catch(Exception e){return null;}
    }
    static List<Item> programmes(Bundle data,Map<String,List<Item>> previews){
        Map<String,Item> channels=new LinkedHashMap<>();
        for(Iterator<List<Item>> it=previews.values().iterator();it.hasNext();){
            List<Item> row=it.next();
            if(!row.isEmpty()&&TV.equals(row.get(0).owner)){
                for(Item i:row)channels.put(i.title,i);
                it.remove();
            }
        }
        if(data==null)return new ArrayList<>(channels.values());
        List<Item> out=new ArrayList<>();
        try{
            JSONArray entries=new JSONArray(data.getString("programmes","[]"));
            for(int n=0;n<entries.length();n++){
                JSONObject o=entries.getJSONObject(n);
                String name=o.getString("channel"),title=o.optString("title",name);
                Item original=channels.get(name);
                out.add(new Item(title,title.equals(name)?"Live TV":name,original==null?"":original.image,
                    "tivaro://widget/channel?id="+Uri.encode(o.getString("id")),TV));
            }
        }catch(JSONException ignored){}
        return out;
    }
    static List<Item> games(Context c,String league){
        List<Item> list=new ArrayList<>();
        Bundle result=request(c,league==null?"teams":"league",league);
        if(result==null)return Collections.singletonList(new Item("Scores unavailable","Open Tivaro Sports","","scores","sport"));
        try{
            JSONArray a=new JSONArray(result.getString("cards","[]"));
            for(int n=0;n<a.length();n++){
                JSONObject o=a.getJSONObject(n);
                Item card=new Item(o.getString("title"),o.optString("detail"),"","scores","sport");
                card.event=o.optString("event");
                card.followed=o.optString("team");
                card.homeBadge=o.optString("badge");
                card.broadcast=o.optString("broadcast");
                card.homeGoals=o.optString("homeGoals");
                card.awayGoals=o.optString("awayGoals");
                if(o.has("home")){
                    card.teams=new String[]{o.getString("home"),o.getString("away")};
                    card.homeBadge=o.optString("homeBadge");card.awayBadge=o.optString("awayBadge");
                    card.leagueBadge=o.optString("leagueBadge");card.venue=o.optString("venue");
                    card.league=o.optString("league");card.time=o.optLong("time");
                    card.live=o.optBoolean("live",card.detail.startsWith("LIVE"));
                    card.finished=o.optBoolean("finished",card.detail.startsWith("FT"));
                    card.score=o.getString("score");

                }
                list.add(card);
            }
        }catch(JSONException ignored){}
        return list;
    }
}
