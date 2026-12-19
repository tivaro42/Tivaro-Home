package tv.tivaro.home;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import androidx.media3.common.TrackSelectionOverride;
import java.util.ArrayList;
import java.util.Locale;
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
    private LinearLayout loading,bar;
    private TextView status;
    private String language;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(Color.WHITE);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private void controls(){
        String name=getIntent().getStringExtra("title");
        language=getIntent().getStringExtra("language");
        if(language==null||language.isEmpty())language=getResources().getConfiguration().getLocales().get(0).getLanguage();
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);root.addView(view);
        bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackgroundColor(0xc0000000);
        bar.setPadding(dp(24),dp(6),dp(24),dp(6));
        TextView title=label(name,18);title.setMaxLines(2);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button tracks=new Button(this);tracks.setText("Audio & subtitles");
        tracks.setOnClickListener(v->chooseTracks());bar.addView(tracks);
        root.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        loading=new LinearLayout(this);loading.setGravity(Gravity.CENTER);
        loading.setOrientation(LinearLayout.VERTICAL);loading.setBackgroundColor(0xc9000000);
        loading.addView(new ProgressBar(this),dp(46),dp(46));
        TextView movie=label(name,21);movie.setGravity(Gravity.CENTER);movie.setPadding(dp(36),dp(18),dp(36),dp(6));
        loading.addView(movie);status=label("Opening Jellyfin…",15);status.setTextColor(0xff88f3d7);loading.addView(status);
        root.addView(loading);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        view.setShowSubtitleButton(true);
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener)visibility->{
            if(!bar.hasFocus())bar.setVisibility(visibility);
        });
        tracks.setOnFocusChangeListener((v,on)->{if(on)view.showController();else if(!view.isControllerFullyVisible())bar.setVisibility(View.GONE);});
        setContentView(root);view.requestFocus();
    }
    private void chooseTracks(){
        if(player==null)return;
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<Runnable> actions=new ArrayList<>();
        for(int type:new int[]{C.TRACK_TYPE_AUDIO,C.TRACK_TYPE_TEXT}){
            boolean text=type==C.TRACK_TYPE_TEXT;
            labels.add(text?"Subtitles · Off":"Audio · App language ("+language+")");
            actions.add(()->{
                TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,text);
                if(!text)b.setPreferredAudioLanguage(language);
                player.setTrackSelectionParameters(b.build());
            });
            for(Tracks.Group group:player.getCurrentTracks().getGroups()){
                if(group.getType()!=type)continue;
                for(int n=0;n<group.length;n++){
                    if(!group.isTrackSupported(n))continue;
                    int index=n;
                    Format f=group.getTrackFormat(n);
                    String lang=f.language==null?"":Locale.forLanguageTag(f.language).getDisplayLanguage();
                    String label=f.label!=null?f.label:lang.isEmpty()?"Track "+(index+1):lang;
                    labels.add((group.isTrackSelected(n)?"✓  ":"")+(text?"Subtitles · ":"Audio · ")+label);
                    actions.add(()->player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(type,false).setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),index)).build()));
                }
            }
        }
        new AlertDialog.Builder(this).setTitle("Audio & subtitles").setItems(labels.toArray(new String[0]),(d,n)->{
            if(player!=null)actions.get(n).run();
        }).show();
    }
    @Override public void onBackPressed(){
        if(view.isControllerFullyVisible()||bar.getVisibility()==View.VISIBLE){
            view.requestFocus();
            view.hideController();
            bar.setVisibility(View.GONE);
        }else super.onBackPressed();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(e.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP&&e.getAction()==KeyEvent.ACTION_DOWN&&!bar.hasFocus()){
            bar.setVisibility(View.VISIBLE);bar.getChildAt(1).requestFocus();return true;
        }
        if(e.getKeyCode()==KeyEvent.KEYCODE_DPAD_DOWN&&bar.hasFocus()&&e.getAction()==KeyEvent.ACTION_DOWN){
            view.requestFocus();view.showController();return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        id=getIntent().getStringExtra("id");
        position=saved==null?getIntent().getIntExtra("position",0):saved.getLong("position");
        view=new PlayerView(this);
        controls();
    }
    @Override protected void onStart(){
        super.onStart();
        prepare(false);
    }
    void prepare(boolean force){
        loading.setVisibility(View.VISIBLE);
        status.setText(force?"Preparing a compatible stream…":"Opening Jellyfin…");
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
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setPreferredAudioLanguage(language).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
                    view.setPlayer(player);
                    player.addListener(new Player.Listener(){
                        public void onIsPlayingChanged(boolean playing){
                            if(run!=generation)return;
                            if(playing&&!reported){reported=true;report("",false);view.postDelayed(progress,10000);}
                            else if(reported)report("/Progress",!playing);
                        }
                        public void onPlaybackStateChanged(int state){
                            if(run!=generation)return;
                            if(state==Player.STATE_READY)loading.setVisibility(View.GONE);
                            if(state==Player.STATE_BUFFERING){status.setText("Buffering…");loading.setVisibility(View.VISIBLE);}
                            if(state==Player.STATE_ENDED)finish();
                        }
                        public void onPlayerError(PlaybackException error){
                            if(run!=generation)return;
                            if(direct){stopPlayer();prepare(true);}
                            else failure("Jellyfin playback failed · "+error.getErrorCodeName());
                        }
                    });
                    MediaItem.Builder item=new MediaItem.Builder().setUri(stream.url.toString());
                    item.setMediaMetadata(new MediaMetadata.Builder().setTitle(getIntent().getStringExtra("title")).build());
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
