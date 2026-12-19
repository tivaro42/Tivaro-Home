package tv.tivaro.home;

import java.io.IOException;
import okhttp3.HttpUrl;
import org.json.JSONObject;

/** Keep playback and every subsequent playlist request on the configured server. */
final class StreamSelection {
    final HttpUrl origin,url;
    final String source;
    final boolean direct;
    StreamSelection(String base,String item,JSONObject info,boolean forceHls)throws Exception{
        origin=HttpUrl.get(base+"/");
        JSONObject media=info.getJSONArray("MediaSources").getJSONObject(0);
        source=media.getString("Id");
        direct=!forceHls&&media.optBoolean("SupportsDirectPlay");
        if(direct){
            url=origin.newBuilder().addPathSegment("Videos").addPathSegment(item).addPathSegment("stream")
                .addQueryParameter("Static","true").addQueryParameter("MediaSourceId",source).build();
        }else{
            String path=media.getString("TranscodingUrl");
            if(path.trim().isEmpty())throw new IOException("No HLS source");
            if(path.startsWith("/")&&!path.startsWith("//")&&!path.startsWith(origin.encodedPath()))path=path.substring(1);
            url=origin.resolve(path);
        }
        if(!accepts(url))throw new IOException("Stream outside configured Jellyfin server");
    }
    boolean accepts(HttpUrl other){
        return other!=null&&origin.scheme().equals(other.scheme())&&origin.host().equals(other.host())&&
            origin.port()==other.port()&&other.username().isEmpty()&&other.password().isEmpty()&&
            other.encodedPath().startsWith(origin.encodedPath());
    }
}
