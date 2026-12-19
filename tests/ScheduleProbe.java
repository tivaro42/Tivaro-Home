package tv.tivaro.home;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import static tv.tivaro.home.Feeds.Item;
import static tv.tivaro.home.Schedule.*;

class ScheduleProbe {
    static Item game(long time,String league,String opponent){
        Item i=new Item("","","","","sport");
        i.time=time;i.league=league;i.teams=new String[]{"Manchester United",opponent};return i;
    }
    static void expect(boolean condition){if(!condition)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        long now=1800000000000L;
        Item finalGame=game(now-2*HOUR,"Premier League","Sunderland");
        finalGame.finished=true;finalGame.ended=now;
        Item cup=game(now+20*HOUR,"FA Cup","Fulham");
        Item next=game(now+32*HOUR,"Premier League","Chelsea");
        List<Item> games=Arrays.asList(next,cup,finalGame);
        expect(select(games,"Man Utd",now+12*HOUR-1).get(0)==finalGame);
        expect(select(games,"Manchester United",now+12*HOUR).get(0)==cup);
        expect(select(Arrays.asList(next,finalGame),null,now+12*HOUR).get(0)==next);
        Item live=game(now,"Premier League","Everton");live.live=true;
        expect(select(Arrays.asList(next,finalGame,live),"Man Utd",now).get(0)==live);
        expect(select(Arrays.asList(next,next),null,now).size()==1);
        Item early=game(now-3*HOUR,"Premier League","Leeds");
        early.teams[0]="Arsenal";early.finished=true;early.ended=now-HOUR;
        expect(select(Arrays.asList(finalGame,early),null,now).equals(Arrays.asList(early,finalGame)));
        Item idle=game(0,"","");
        List<Item> clubs=Arrays.asList(idle,next,cup);
        sortByKickoff(clubs);
        expect(clubs.equals(Arrays.asList(cup,next,idle)));
        for(String filename:args){
            JSONObject feed=new JSONObject(new String(Files.readAllBytes(Paths.get(filename)),"UTF-8"));
            String club=feed.getJSONObject("team").getString("displayName");
            List<Item> fixtures=read(feed,"","soccer/all");
            long before=Schedule.parse("2026-12-19T12:00Z");
            List<Item> selected=select(fixtures,club,before);
            expect(selected.size()==1);
            Item match=selected.get(0);
            expect(match.time>=parse("2026-12-20T00:00Z")&&match.time<parse("2026-12-21T00:00Z"));
            System.out.println(Arrays.toString(match.teams)+" "+match.detail);
        }
        System.out.println("Schedule checks passed");
    }
}
