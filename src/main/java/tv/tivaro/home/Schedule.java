package tv.tivaro.home;

import android.content.SharedPreferences;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.time.*;
import java.time.format.DateTimeFormatter;
import org.json.*;
import static tv.tivaro.home.Feeds.*;

final class Schedule {
    static final long HOUR=3600000L;
    static final String API="https://site.api.espn.com/apis/site/v2/sports/";
    static final Map<String,JSONObject> cache=new ConcurrentHashMap<>();
    static final Map<String,Long> times=new ConcurrentHashMap<>();
    static JSONObject get(String url,long ttl)throws Exception{
        long now=System.currentTimeMillis();
        JSONObject data=cache.get(url);
        if(data!=null&&now-times.getOrDefault(url,0L)<ttl)return data;
        try{
            JSONObject fresh=json(url,null,null);
            if(cache.size()>70){cache.clear();times.clear();}
            cache.put(url,fresh);times.put(url,now);
            return fresh;
        }catch(Exception e){
            if(data!=null&&now-times.getOrDefault(url,0L)<15*60000)return data;
            throw e;
        }
    }
    static long parse(String value){
        try{return OffsetDateTime.parse(value).toInstant().toEpochMilli();}catch(Exception ignored){return 0;}
    }
    static String key(String name){
        String k=name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        if(k.equals("manutd")||k.equals("manchesterutd")||k.equals("manunited"))return "manchesterunited";
        if(k.equals("sunderlandafc"))return "sunderland";
        return k;
    }
    static String badge(JSONObject team){
        JSONArray logos=team.optJSONArray("logos");
        return logos!=null&&logos.length()>0&&logos.optJSONObject(0)!=null?logos.optJSONObject(0).optString("href"):team.optString("logo");
    }
    static String score(JSONObject side){
        JSONObject obj=side.optJSONObject("score");
        return obj==null?side.optString("score","–"):obj.optString("displayValue","–");
    }
    static List<Item> read(JSONObject data,String league,String path)throws JSONException{
        List<Item> items=new ArrayList<>();
        JSONArray events=data.getJSONArray("events"),lg=data.optJSONArray("leagues");
        for(int n=0;n<events.length();n++)try{
            JSONObject event=events.getJSONObject(n),match=event.getJSONArray("competitions").getJSONObject(0);
            JSONObject status=match.optJSONObject("status");
            if(status==null)status=event.getJSONObject("status");
            JSONObject type=status.getJSONObject("type");
            String state=type.getString("state"),kind=type.optString("name");
            if(kind.contains("CANCEL")||kind.contains("POSTPON")||kind.contains("ABANDON"))continue;
            JSONArray sides=match.getJSONArray("competitors");
            if(sides.length()!=2)continue;
            int home="away".equals(sides.getJSONObject(0).optString("homeAway"))?1:0;
            JSONObject a=sides.getJSONObject(home),b=sides.getJSONObject(1-home);
            JSONObject left=a.getJSONObject("team"),right=b.getJSONObject("team");
            Item i=new Item(event.optString("name"),"","","scores","sport");
            i.teams=new String[]{left.getString("displayName"),right.getString("displayName")};
            i.event=event.optString("id");i.time=parse(event.optString("date"));
            i.ended=parse(match.optString("endDate",event.optString("endDate")));
            i.live="in".equals(state);i.finished="post".equals(state);
            i.homeBadge=badge(left);i.awayBadge=badge(right);
            if(lg!=null&&lg.length()>0)i.leagueBadge=badge(lg.getJSONObject(0));
            JSONObject competition=event.optJSONObject("league");
            i.league=competition==null?league:competition.optString("name",league);
            if(match.has("venue"))i.venue=match.getJSONObject("venue").optString("fullName");
            if(i.live||i.finished)i.score=score(a)+" : "+score(b);
            i.detail=i.live?"LIVE · "+type.optString("shortDetail"):i.finished?"Full time":
                Instant.ofEpochMilli(i.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM · HH:mm"));
            if(i.time>0)items.add(i);
        }catch(JSONException ignored){}
        return items;
    }
    static List<Item> league(String league,String path)throws Exception{
        String url=API+path+"/scoreboard";
        Map<String,Item> events=new LinkedHashMap<>();
        LocalDate today=LocalDate.now();
        // Single-day queries also work for competitions that reject a range.
        Set<LocalDate> dates=new LinkedHashSet<>(Arrays.asList(today,today.plusDays(1),today.minusDays(1)));
        try{
            JSONObject board=get(url,55000);
            for(Item game:read(board,league,path))events.put(game.event,game);
            JSONArray calendar=board.getJSONArray("leagues").getJSONObject(0).getJSONArray("calendar");
            SortedSet<LocalDate> upcoming=new TreeSet<>();
            for(int n=0;n<calendar.length();n++){
                long ms=parse(calendar.optString(n));
                if(ms>0){
                    LocalDate day=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate();
                    if(!day.isBefore(today))upcoming.add(day);
                }
            }
            for(LocalDate day:upcoming){if(dates.size()>=7)break;dates.add(day);}
        }catch(Exception ignored){}
        if(dates.size()==3)for(int n=2;n<=6;n++)dates.add(today.plusDays(n));
        int successes=0;
        for(LocalDate date:dates)try{
            String query=url+"?dates="+date.format(DateTimeFormatter.BASIC_ISO_DATE);
            for(Item item:read(get(query,date.isAfter(today)?15*60000:55000),league,path))events.put(item.event,item);
            successes++;
        }catch(Exception e){if(successes==0&&events.isEmpty())throw e;}
        return new ArrayList<>(events.values());
    }
    static Map<String,String> roster(String path)throws Exception{
        JSONArray teams=get(API+path+"/teams?limit=1000",6*HOUR).getJSONArray("sports").getJSONObject(0)
            .getJSONArray("leagues").getJSONObject(0).getJSONArray("teams");
        Map<String,String> result=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(int i=0;i<teams.length();i++){
            JSONObject t=teams.getJSONObject(i).getJSONObject("team");
            result.put(t.getString("displayName"),t.getString("id"));
        }
        return result;
    }
    static List<Item> team(String name,String path,String id)throws Exception{
        if(id.isEmpty()){
            for(Map.Entry<String,String> t:roster(path).entrySet())if(key(t.getKey()).equals(key(name))){id=t.getValue();break;}
        }
        if(!id.matches("[0-9]+"))return Collections.emptyList();
        String sport=path.startsWith("soccer/")?"soccer/all":path;
        String url=API+sport+"/teams/"+id+"/schedule";
        Map<String,Item> games=new LinkedHashMap<>();
        for(String suffix:new String[]{"?fixture=true",""})try{
            for(Item game:read(get(url+suffix,suffix.isEmpty()?55000:300000),"",sport)){
                if(!game.live&&!game.finished&&game.time<System.currentTimeMillis()-HOUR*4)continue;
                games.put(game.event,game);
            }
        }catch(Exception ignored){}
        return new ArrayList<>(games.values());
    }
    static void rememberFinish(SharedPreferences prefs,Item game,long now){
        if(game.teams==null||game.time==0)return;
        String id="finish/"+game.time+"/"+key(game.teams[0])+"/"+key(game.teams[1]);
        if(game.live){
            prefs.edit().putLong(id,-now).apply();
        }else if(game.finished&&game.ended==0){
            long last=prefs.getLong(id,0);
            if(last>0)game.ended=last;
            else{
                game.ended=last<0&&now+last<5*60000?now:Math.min(now,game.time+2*HOUR);
                prefs.edit().putLong(id,game.ended).apply();
            }
        }
    }
    static void sortByKickoff(List<Item> cards){
        cards.sort(Comparator.comparingLong(game->game.time>0?game.time:Long.MAX_VALUE));
    }
    static int rank(Item i){return i.live?0:i.finished?1:2;}
    static List<Item> select(Collection<Item> source,String team,long now){
        List<Item> sorted=new ArrayList<>();
        for(Item game:source){
            if(game.teams==null)continue;
            if(team!=null&&!key(team).equals(key(game.teams[0]))&&!key(team).equals(key(game.teams[1]))&&!key(team).equals(key(game.followed)))continue;
            if(game.finished&&now>=(game.ended>0?game.ended:game.time+2*HOUR)+12*HOUR)continue;
            if(!game.live&&!game.finished&&game.time<now-15*60000)continue;
            sorted.add(game);
        }
        sorted.sort(Comparator.comparingInt(Schedule::rank).thenComparingLong(g->g.finished?-g.time:g.time));
        List<Item> result=new ArrayList<>();
        Set<String> busy=new HashSet<>(),seen=new HashSet<>();
        for(Item game:sorted){
            String a=key(game.teams[0]),b=key(game.teams[1]);
            if(!seen.add(game.time+"/"+a+"/"+b)||busy.contains(a)||busy.contains(b))continue;
            result.add(game);
            if(team!=null)break;
            if(game.live||game.finished){busy.add(a);busy.add(b);}
        }
        sortByKickoff(result);
        return result;
    }
}
