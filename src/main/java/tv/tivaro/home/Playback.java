package tv.tivaro.home;

import android.app.*;
import android.os.Bundle;
import android.net.Uri;

import androidx.media3.common.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.io.IOException;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** Ask the server which source to use. Retry a failed direct stream once as HLS. */
public class Playback extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private PlayerView view;
    private ExoPlayer player;
    private String id,base,token,session,source;
    private long position;
    private int generation;
    private boolean reported;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        id=getIntent().getStringExtra("id");
        position=saved==null?getIntent().getIntExtra("position",0):saved.getLong("position");
        view=new PlayerView(this);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        setContentView(view);
        view.requestFocus();
    }
    @Override protected void onStart(){
        super.onStart();
        prepare(false);
    }
    void prepare(boolean force){
        int run=++generation;
        io.execute(()->{
            try{
                Bundle linked=getIntent().getBooleanExtra("shared",false)?Companion.request(this,"home","use-session"):null;
                if(getIntent().getBooleanExtra("shared",false)&&linked==null)throw new IOException();
                android.content.SharedPreferences prefs=getSharedPreferences("home",0);
                String server=linked==null?prefs.getString("server",""):linked.getString("server","");
                String key=linked==null?prefs.getString("token",""):linked.getString("token","");
                String uid=linked==null?prefs.getString("user",""):linked.getString("user","");
                if(server.isEmpty()||key.isEmpty()||uid.isEmpty()||!uid.equals(getIntent().getStringExtra("user"))||
                    !server.equals(getIntent().getStringExtra("server")))throw new IOException();
                JSONObject profile=new JSONObject().put("Name","Tivaro Home").put("MaxStreamingBitrate",40000000)
                    .put("DirectPlayProfiles",new JSONArray().put(new JSONObject().put("Type","Video")
                        .put("Container","mp4,mkv,webm,mov").put("VideoCodec","h264,hevc,vp8,vp9,av1")
                        .put("AudioCodec","aac,ac3,eac3,mp3,opus,flac,vorbis")))
                    .put("TranscodingProfiles",new JSONArray().put(new JSONObject().put("Type","Video")
                        .put("Container","ts").put("Protocol","hls").put("VideoCodec","h264")
                        .put("AudioCodec","aac").put("MaxAudioChannels","2").put("Context","Streaming")));
                JSONObject request=new JSONObject().put("DeviceProfile",profile).put("UserId",uid)
                    .put("EnableDirectPlay",!force).put("EnableDirectStream",false).put("EnableTranscoding",true)
                    .put("StartTimeTicks",0).put("SubtitleStreamIndex",-1);
                JSONObject info=Feeds.json(server+"/Items/"+Uri.encode(id)+"/PlaybackInfo",key,request);
                StreamSelection stream=new StreamSelection(server,id,info,force);
                boolean direct=stream.direct;
                OkHttpClient client=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                    .addInterceptor(chain->{
                        Request req=chain.request();
                        if(!stream.accepts(req.url()))throw new IOException("Foreign stream origin");
                        return chain.proceed(req.newBuilder().header("X-Emby-Token",key).build());
                    }).build();
                runOnUiThread(()->{
                    if(run!=generation)return;
                    session=info.optString("PlaySessionId");source=stream.source;base=server;token=key;
                    player=new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(new OkHttpDataSource.Factory(client))).build();
                    view.setPlayer(player);
                    player.addListener(new Player.Listener(){
                        public void onIsPlayingChanged(boolean playing){
                            if(run!=generation)return;
                            if(playing&&!reported){reported=true;report("",false);view.postDelayed(progress,10000);}
                            else if(reported)report("/Progress",!playing);
                        }
                        public void onPlaybackStateChanged(int state){
                            if(state==Player.STATE_ENDED&&run==generation)finish();
                        }
                        public void onPlayerError(PlaybackException error){
                            if(run!=generation)return;
                            if(direct){stopPlayer();prepare(true);}
                            else failure("Jellyfin playback failed · "+error.getErrorCodeName());
                        }
                    });
                    MediaItem.Builder item=new MediaItem.Builder().setUri(stream.url.toString());
                    if(!direct)item.setMimeType(MimeTypes.APPLICATION_M3U8);
                    player.setMediaItem(item.build(),position);
                    player.prepare();player.play();
                });
            }catch(Exception e){
                runOnUiThread(()->{if(run==generation)failure(force?"Jellyfin could not provide a compatible stream. Check transcoding permissions.":"Could not open this Jellyfin source. Check the server connection and sign-in.");});
            }
        });
    }
    void failure(String message){
        new AlertDialog.Builder(this).setMessage(message).setPositiveButton("Close",(d,n)->finish())
            .setOnCancelListener(d->finish()).show();
    }
    final Runnable progress=new Runnable(){
        public void run(){if(player!=null){if(player.isPlaying())report("/Progress",false);view.postDelayed(this,10000);}}
    };
    void report(String suffix,boolean paused){
        long ticks=player.getCurrentPosition()*10000L;
        String url=base+"/Sessions/Playing"+suffix,key=token,src=source,sid=session;
        io.execute(()->{
            try{Feeds.json(url,key,new JSONObject().put("ItemId",id).put("MediaSourceId",src)
                .put("PlaySessionId",sid).put("PositionTicks",ticks).put("IsPaused",paused).put("CanSeek",true));}
            catch(Exception ignored){}
        });
    }
    void stopPlayer(){
        generation++;view.removeCallbacks(progress);
        if(player!=null){
            if(reported){position=player.getCurrentPosition();report("/Stopped",false);}
            reported=false;view.setPlayer(null);player.release();player=null;
        }
    }
    protected void onSaveInstanceState(Bundle out){out.putLong("position",reported?player.getCurrentPosition():position);super.onSaveInstanceState(out);}
    protected void onStop(){stopPlayer();super.onStop();}
    protected void onDestroy(){io.shutdown();super.onDestroy();}
}
