package tv.tivaro.home;

import java.io.IOException;
import org.json.*;
import okhttp3.HttpUrl;

class PlaybackProbe {
    public static void main(String[] args)throws Exception{
        String base="https://media.example.org/jellyfin";
        JSONObject media=new JSONObject().put("Id","file 1").put("SupportsDirectPlay",true);
        JSONObject data=new JSONObject().put("MediaSources",new JSONArray().put(media));
        StreamSelection direct=new StreamSelection(base,"film",data,false);
        if(!direct.direct||!"file 1".equals(direct.url.queryParameter("MediaSourceId"))||
            !direct.url.encodedPath().equals("/jellyfin/Videos/film/stream"))throw new AssertionError();
        for(String path:new String[]{"/Videos/film/main.m3u8","/jellyfin/Videos/film/main.m3u8","Videos/film/main.m3u8"}){
            media.put("TranscodingUrl",path);
            StreamSelection stream=new StreamSelection(base,"film",data,true);
            if(stream.direct||!stream.url.toString().equals(base+"/Videos/film/main.m3u8"))throw new AssertionError();
        }
        for(String path:new String[]{"//other.invalid/s","http://media.example.org/jellyfin/a","../admin","https://media.example.org:444/jellyfin/s"}){
            media.put("TranscodingUrl",path);
            try{new StreamSelection(base,"film",data,true);throw new AssertionError(path);}catch(IOException expected){}
        }
        System.out.println("Direct and HLS source selection, base paths and credential boundaries passed");
    }
}
