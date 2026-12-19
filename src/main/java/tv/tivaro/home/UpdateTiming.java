package tv.tivaro.home;

final class UpdateTiming {
    static boolean due(long now,long success,long failure){
        if(failure>success&&failure<=now)return now-failure>=15*60_000L;
        return success==0||now<success||now-success>=24*60*60_000L;
    }
}
