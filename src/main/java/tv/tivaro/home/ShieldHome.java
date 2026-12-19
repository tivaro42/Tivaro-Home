package tv.tivaro.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/** Opt-in fallback for TVs that force their own launcher when Home is pressed. */
public final class ShieldHome extends AccessibilityService {
    private long last;
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
        String pkg=String.valueOf(event.getPackageName());
        if(!pkg.equals("com.google.android.tvlauncher")&&!pkg.equals("com.google.android.apps.tv.launcherx")
                &&!pkg.equals("com.google.android.leanbacklauncher"))return;
        String cls=String.valueOf(event.getClassName());
        if(!(cls.endsWith("MainActivity")||cls.endsWith("HomeActivity")||cls.endsWith("LauncherActivity")||cls.endsWith(".Launcher")))return;
        long now=SystemClock.elapsedRealtime();
        if(now-last<1200)return;
        last=now;
        try{
            startActivity(new Intent(this,Home.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP
                    |Intent.FLAG_ACTIVITY_NO_ANIMATION),android.app.ActivityOptions.makeCustomAnimation(this,0,0).toBundle());
        }catch(RuntimeException ignored){}
    }
    @Override public void onInterrupt(){}
}
