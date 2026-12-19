package tv.tivaro.home;

import android.app.AlertDialog;
import android.os.Looper;
import android.widget.ListView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class SettingsTest {
    private AlertDialog click(AlertDialog parent,int index){
        ListView list=parent.getListView();
        list.performItemClick(list.getAdapter().getView(index,null,list),index,index);
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog child=ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(parent,child);
        assertTrue(child.isShowing());
        return child;
    }
    private void back(AlertDialog child,AlertDialog parent){
        child.onBackPressed();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(child.isShowing());
        assertTrue(parent.isShowing());
    }
    public static class SelectedHome extends Home {
        @Override boolean defaultHome(){return true;}
    }
    @Test public void selectedLauncherOpensSystemSettings(){
        try(org.robolectric.android.controller.ActivityController<SelectedHome> controller=Robolectric.buildActivity(SelectedHome.class).create().start()){
            SelectedHome h=controller.get();
            h.chooseHome();
            assertEquals(android.provider.Settings.ACTION_HOME_SETTINGS,shadowOf(h).getNextStartedActivity().getAction());
            h.accessibilitySettings();
            assertEquals(android.provider.Settings.ACTION_SETTINGS,shadowOf(h).getNextStartedActivity().getAction());
        }
    }
    @Test public void backReturnsOneLevel(){
        try(org.robolectric.android.controller.ActivityController<Home> controller=Robolectric.buildActivity(Home.class).create().start()){
            Home h=controller.get();
            h.settings();
            AlertDialog root=ShadowAlertDialog.getLatestAlertDialog();
            for(int row:new int[]{0,2,3,6})back(click(root,row),root);
            h.shared=new android.os.Bundle();
            h.shared.putString("server","https://media.example.org");
            AlertDialog jellyfin=click(root,1);
            back(click(jellyfin,1),jellyfin);
            back(jellyfin,root);
            AlertDialog updates=click(root,6);
            AlertDialog changed=click(updates,1);
            assertFalse(h.prefs.getBoolean("automatic",true));
            back(changed,root);
            AlertDialog rows=click(root,4);
            back(click(rows,0),rows);
            back(rows,root);
            AlertDialog launcher=click(root,7);
            back(click(launcher,1),launcher);
            back(launcher,root);
            root.onBackPressed();
            assertFalse(root.isShowing());
        }
    }
}
