package tv.tivaro.home;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import org.json.JSONObject;

public class Updates extends BroadcastReceiver {
    private static final String ROOT="https://github.com/tivaro42/Tivaro-Home/releases/";
    private static boolean busy;

    static void settings(Home h){
        boolean auto=h.prefs.getBoolean("automatic",true);
        AlertDialog dialog=new AlertDialog.Builder(h).setTitle("Tivaro Home "+current(h).versionName)
            .setItems(new String[]{"Check for updates","Daily checks · "+(auto?"On":"Off")},null).show();
        dialog.getListView().setOnItemClickListener((parent,view,n,id)->{
            if(n==0)check(h,true);
            else {
                h.prefs.edit().putBoolean("automatic",!auto).apply();
                dialog.dismiss();settings(h);
            }
        });
    }

    static void daily(Home h){
        if(h.prefs.getBoolean("automatic",true)&&UpdateTiming.due(System.currentTimeMillis(),
            h.prefs.getLong("checked",0),h.prefs.getLong("failedCheck",0)))check(h,false);
    }

    private static PackageInfo current(Context c){
        try{return c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES);}
        catch(PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}
    }

    private static void check(Home h,boolean manual){
        if(busy){if(manual)h.toast("Update check already running");return;}
        busy=true;

        h.io.execute(()->{
            try{
                JSONObject release=Feeds.json(ROOT+"latest/download/update.json",null,null);
                int code=release.getInt("versionCode");
                String version=release.getString("versionName");
                if(!version.matches("[0-9]+[.][0-9]+[.][0-9]+"))throw new IOException();
                h.handler.post(()->{
                    busy=false;
                    if(!h.active||h.isFinishing()||h.isDestroyed())return;
                    if(!manual&&!h.prefs.getBoolean("automatic",true))return;
                    h.prefs.edit().putLong("checked",System.currentTimeMillis()).remove("failedCheck").apply();
                    if(code<=current(h).versionCode){if(manual)h.toast("You're up to date");return;}
                    new AlertDialog.Builder(h).setTitle("Tivaro Home "+version)
                        .setMessage(release.optString("releaseNotes"))
                        .setNegativeButton("Later",null)
                        .setPositiveButton("Download and install",(d,n)->{
                            if(!h.getPackageManager().canRequestPackageInstalls()){
                                h.toast("Allow installation, then check for updates again");
                                h.start(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+h.getPackageName())));
                            }else download(h,version,code,release.optString("sha256"));
                        }).show();
                });
            }catch(Exception e){h.handler.post(()->{busy=false;
                h.prefs.edit().putLong("failedCheck",System.currentTimeMillis()).apply();
                if(manual&&h.active)h.toast("Could not check GitHub for updates");});}
        });
    }

    private static void download(Home h,String version,int code,String expected){
        if(busy)return;
        busy=true;
        h.toast("Downloading Tivaro Home "+version);
        h.io.execute(()->{
            File apk=new File(h.getCacheDir(),"update.apk");
            PackageInstaller installer=h.getPackageManager().getPackageInstaller();
            int session=-1;
            try{
                HttpURLConnection connection=Feeds.connect(ROOT+"download/v"+version+"/TivaroHome.apk",null);
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                byte[] buffer=new byte[32768];
                try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(apk)){
                    int total=0;
                    for(int count;(count=in.read(buffer))!=-1;){
                        if((total+=count)>104857600)throw new IOException();
                        sha.update(buffer,0,count);
                        out.write(buffer,0,count);
                    }
                }finally{connection.disconnect();}
                StringBuilder hex=new StringBuilder();
                for(byte b:sha.digest())hex.append(String.format("%02x",b&255));
                PackageInfo installed=current(h);
                PackageInfo candidate=h.getPackageManager().getPackageArchiveInfo(apk.getPath(),PackageManager.GET_SIGNATURES);
                if(!expected.equalsIgnoreCase(hex.toString())||candidate==null||
                   !installed.packageName.equals(candidate.packageName)||candidate.versionCode!=code||
                   code<=installed.versionCode||!version.equals(candidate.versionName)||
                   installed.signatures==null||installed.signatures.length==0||
                   !Arrays.equals(installed.signatures,candidate.signatures))throw new SecurityException();
                PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(installed.packageName);
                session=installer.createSession(params);
                try(PackageInstaller.Session s=installer.openSession(session)){
                    try(InputStream in=new FileInputStream(apk);OutputStream out=s.openWrite("base.apk",0,apk.length())){
                        for(int count;(count=in.read(buffer))!=-1;)out.write(buffer,0,count);
                        s.fsync(out);
                    }
                    PendingIntent result=PendingIntent.getBroadcast(h,session,new Intent(h,Updates.class),PendingIntent.FLAG_MUTABLE);
                    s.commit(result.getIntentSender());
                    session=-1;
                }
            }catch(Exception e){
                h.handler.post(()->h.toast("Could not download, verify or install the update"));
            }finally{
                apk.delete();
                h.handler.post(()->busy=false);
                if(session>=0)installer.abandonSession(session);
            }
        });
    }

    @Override public void onReceive(Context context,Intent result){
        int status=result.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirm=result.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirm!=null)context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }else if(status!=PackageInstaller.STATUS_SUCCESS)
            Toast.makeText(context,"Update was not installed",Toast.LENGTH_LONG).show();
    }
}
