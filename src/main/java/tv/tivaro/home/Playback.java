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
    int position;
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
        Uri uri=Uri.parse(prefs.getString("server","")+"/Videos/"+Uri.encode(getIntent().getStringExtra("id"))+"/stream?static=true");
        video.setVideoURI(uri,Collections.singletonMap("X-Emby-Token",prefs.getString("token","")));
        video.seekTo(position);video.start();video.requestFocus();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putInt("position",Math.max(position,video.getCurrentPosition()));super.onSaveInstanceState(state);
    }
    @Override protected void onStop(){
        position=video.getCurrentPosition();video.stopPlayback();super.onStop();
    }
}
