package tv.tivaro.home;

import android.app.*;
import android.os.Bundle;
import android.net.Uri;
import android.view.Gravity;
import android.widget.*;
import java.util.Collections;

/** Direct play for formats supported by this TV. Never put the session token in a URL. */
public class Playback extends Activity {
    VideoView video;
    int position, generation;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        position=state==null?getIntent().getIntExtra("position",0):state.getInt("position");
        FrameLayout frame=new FrameLayout(this);
        video=new VideoView(this);
        frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        setContentView(frame);
        video.setMediaController(new MediaController(this));
        video.setOnCompletionListener(p->finish());
        video.setOnErrorListener((p,what,extra)->{
            Toast.makeText(this,"This video could not be played directly on this TV",Toast.LENGTH_LONG).show();
            finish();return true;
        });
    }
    @Override protected void onStart(){
        super.onStart();
        android.content.SharedPreferences prefs=getSharedPreferences("home",0);
        int current=++generation;
        if(getIntent().getBooleanExtra("shared",false)){
            new Thread(()->{
                Bundle session=Companion.request(this,"home","use-session");
                runOnUiThread(()->{
                    if(current!=generation)return;
                    if(session==null||!session.containsKey("token")){finish();return;}
                    play(session.getString("server",""),session.getString("token",""));
                });
            }).start();
        }else play(prefs.getString("server",""),prefs.getString("token",""));
    }
    void play(String server,String token){
        if(server.isEmpty()||token.isEmpty()){finish();return;}
        Uri uri=Uri.parse(server+"/Videos/"+Uri.encode(getIntent().getStringExtra("id"))+"/stream?static=true");
        java.util.Map<String,String> headers=new java.util.HashMap<>();
        headers.put("X-Emby-Token",token);
        headers.put("android-allow-cross-domain-redirect","0");
        video.setVideoURI(uri,headers);
        video.seekTo(position);video.start();video.requestFocus();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putInt("position",Math.max(position,video.getCurrentPosition()));super.onSaveInstanceState(state);
    }
    @Override protected void onStop(){
        generation++;position=video.getCurrentPosition();video.stopPlayback();super.onStop();
    }
}
