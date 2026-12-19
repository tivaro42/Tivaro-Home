package tv.tivaro.home;

import android.app.*;
import com.google.android.gms.auth.api.signin.*;
import android.accounts.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.util.LruCache;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static tv.tivaro.home.Feeds.*;
import static tv.tivaro.home.Companion.*;

public class Home extends Activity {
    SharedPreferences prefs;
    final Handler handler=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newFixedThreadPool(4), art=Executors.newFixedThreadPool(4);
    final Map<String,ResolveInfo> apps=new LinkedHashMap<>();
    final List<String> pins=new ArrayList<>();
    final Map<String,List<Item>> rows=new LinkedHashMap<>();
    final List<Item> slides=new ArrayList<>();
    final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(24*1024*1024){
        protected int sizeOf(String k,Bitmap b){return b.getByteCount();}
    };
    final int[] colours={0xff0c1420,0xff081d1b,0xff1e1327,0xff241517,0xff101011};
    final int mint=0xff83f2cf;
    float scale;
    FrameLayout root;
    LinearLayout body, shelves;
    ScrollView scroll;
    ImageView backdrop;
    TextView title,subtitle,kicker,profile;
    View hero;
    int slide, shade; volatile int generation;
    boolean drawer,active;
    String query="";
    Bundle shared;
    LinearLayout dots;
    TextView metadata;
    ImageView photo,titleArt;
    static final String APPS="Favourite apps";
    LinearLayout appRail;
    boolean linked;
    boolean usePlayer(){return prefs.getBoolean("usePlayer",pref("token").isEmpty());}
    Map<String,String> catalog(Bundle b,String field){
        Map<String,String> result=new LinkedHashMap<>();
        if(b!=null)try{
            JSONArray followed=new JSONArray(b.getString(field,"[]"));
            for(int n=0;n<followed.length();n++){
                JSONObject lg=followed.getJSONObject(n);
                result.put(lg.getString("name"),lg.getString("id"));
            }
        }catch(JSONException ignored){}
        return result;
    }
    final List<Item> playerTeams=new ArrayList<>();
    final Map<String,List<Item>> extraGames=new LinkedHashMap<>();
    Map<String,JSONObject> playerClubs(){
        Map<String,JSONObject> result=new LinkedHashMap<>();
        if(shared!=null)try{
            JSONArray clubs=new JSONArray(shared.getString("favourites","[]"));
            for(int n=0;n<clubs.length();n++){
                JSONObject t=clubs.getJSONObject(n);
                result.put(t.getString("name"),t);
            }
        }catch(JSONException ignored){}
        return result;
    }
    void combineTeams(){
        Map<String,JSONObject> clubs=playerClubs();
        Set<String> chosen=new LinkedHashSet<>(clubs.keySet());
        for(Item item:playerTeams)if(!item.followed.isEmpty())chosen.add(item.followed);
        chosen.addAll(set("teams"));
        List<Item> picked=new ArrayList<>(), pool=new ArrayList<>(playerTeams);
        for(List<Item> games:extraGames.values())pool.addAll(games);
        for(String name:rows.keySet())if(!name.equals(TEAMS))pool.addAll(rows.get(name));
        long now=System.currentTimeMillis();
        Set<String> handled=new HashSet<>();
        for(String club:chosen){
            if(!handled.add(Schedule.key(club)))continue;
            List<Item> next=Schedule.select(pool,club,now);
            if(!next.isEmpty()){
                Item game=next.get(0);
                if(!picked.contains(game))picked.add(game);
            }else{
                Item idle=new Item(club,extraGames.containsKey(club)?"Check schedule in Tivaro":"Checking fixtures…","","scores","sport");
                if(clubs.containsKey(club)){idle.followed=club;idle.homeBadge=clubs.get(club).optString("badge");}
                picked.add(idle);
            }
        }
        Schedule.sortByKickoff(picked);
        rows.put(TEAMS,picked);
    }
    Map<String,String> paths(){
        Map<String,String> paths=new LinkedHashMap<>();
        for(int i=0;i<LEAGUES.length;i++)paths.put(LEAGUES[i],PATH[i]);
        if(shared!=null)try{
            JSONArray list=new JSONArray(shared.getString("catalog","[]"));
            for(int n=0;n<list.length();n++){
                JSONObject lg=list.getJSONObject(n);
                if(lg.has("path"))paths.put(lg.getString("name"),lg.getString("path"));
            }
        }catch(JSONException ignored){}
        return paths;
    }
    void loadExtras(int version){
        Map<String,JSONObject> clubs=playerClubs();
        Set<String> names=set("teams");names.addAll(clubs.keySet());
        Map<String,String> paths=paths();
        for(String club:names){
            JSONObject t=clubs.getOrDefault(club,new JSONObject());
            String path=t.optString("path",pref("path/"+club));
            String id=t.optString("id",pref("teamId/"+club));
            if(path.isEmpty())for(String league:paths.keySet())if(set("roster/"+league).contains(club)){
                path=paths.get(league);break;
            }
            if(id.startsWith("espn-t-"))id=id.substring(id.lastIndexOf('-')+1);
            else if(clubs.containsKey(club))id="";
            final String route=path,number=id;
            sportsRow(version,"extra/"+club,()->{
                if(!route.isEmpty())return Schedule.team(club,route,number);
                // Migrate older favourites that were saved by name alone.
                for(String candidate:PATH){
                    if(version!=generation)break;
                    try{
                        for(Map.Entry<String,String> team:Schedule.roster(candidate).entrySet()){
                            if(!Schedule.key(team.getKey()).equals(Schedule.key(club)))continue;
                            save("path/"+club,candidate);save("teamId/"+club,team.getValue());
                            return Schedule.team(club,candidate,team.getValue());
                        }
                    }catch(Exception ignored){}
                }
                return Collections.emptyList();
            });
        }
    }
    String media(String key){return usePlayer()?(shared==null?"":shared.getString(key,"")):pref(key);}
    boolean defaultHome(){
        ResolveInfo r=getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
        return r!=null&&r.activityInfo!=null&&getPackageName().equals(r.activityInfo.packageName);
    }
    boolean fallbackEnabled(){
        String services=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        ComponentName service=new ComponentName(this,ShieldHome.class);
        if(services!=null)for(String entry:services.split(":"))
            if(service.equals(ComponentName.unflattenFromString(entry)))return true;
        return false;
    }
    void accessibilitySettings(){
        String pkg="com.android.tv.settings";
        Intent[] routes={
            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).setPackage(pkg),
            new Intent().setClassName(pkg,pkg+".accessibility.AccessibilityActivity"),
            new Intent().setClassName(pkg,pkg+".device.accessibility.AccessibilityActivity"),
            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        };
        for(Intent route:routes)try{
            ActivityInfo info=route.resolveActivityInfo(getPackageManager(),PackageManager.MATCH_DEFAULT_ONLY);
            if(info==null||!info.exported||"android".equals(info.packageName))continue;
            startActivity(route.setClassName(info.packageName,info.name));
            return;
        }catch(RuntimeException ignored){}
        Toast.makeText(this,"Device Preferences → Accessibility → Tivaro Home button",Toast.LENGTH_LONG).show();
        start(new Intent(Settings.ACTION_SETTINGS));
    }
    void launcherOptions(){
        page(defaultHome()?"Default launcher · Tivaro Home":"Default launcher",new String[]{"Choose Home app","Shield Home button fallback","Android Home settings"},i->{
            if(i==0)chooseHome();
            else if(i==2)homeSettings();
            else new AlertDialog.Builder(this).setTitle("Shield Home button fallback")
                .setMessage((fallbackEnabled()?"Enabled. ":"Disabled. ")+
                    "This redirects Home after the built-in launcher opens, so it may briefly appear. Only launcher window changes are detected. Screen contents are private.\n\nTo change it, go to Settings → Device Preferences → Accessibility → Tivaro Home button.")
                .setPositiveButton("Accessibility settings",(d,n)->accessibilitySettings())
                .setNegativeButton("Cancel",null).show();
        });
    }
    void chooseHome(){
        if(defaultHome()){homeSettings();return;}
        if(Build.VERSION.SDK_INT>=29){
            android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
            if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)){
                if(roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)){homeSettings();return;}
                try{startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME),8);return;}
                catch(RuntimeException ignored){}
            }
        }
        homeSettings();
    }
    void homeSettings(){
        try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}
        catch(RuntimeException e){
            toast("This TV may restrict changing the Home app. Check Default apps in Settings.");
            start(new Intent(Settings.ACTION_SETTINGS));
        }
    }
    void promptHome(){
        if(prefs.getBoolean("askedHome",false)||defaultHome())return;
        prefs.edit().putBoolean("askedHome",true).apply();
        new AlertDialog.Builder(this).setTitle("Make Tivaro Home your default launcher?")
            .setMessage("Press Home to return here. Some Shield versions restrict this setting.")
            .setPositiveButton("Choose launcher",(d,n)->chooseHome()).setNegativeButton("Not now",null).show();
    }
    int dp(int n){return Math.round(n*scale);}
    String pref(String key){return prefs.getString(key,"");}
    void save(String key,String val){prefs.edit().putString(key,val).apply();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    LinearLayout line(boolean vertical){
        LinearLayout v=new LinearLayout(this);
        v.setClipChildren(false);v.setClipToPadding(false);
        v.setOrientation(vertical?1:0);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    TextView label(String s,int size,int colour){
        TextView v=new TextView(this);
        v.setText(s);v.setTextSize(0,dp(size));v.setTextColor(colour);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setSingleLine();
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }
    GradientDrawable panel(int colour,int radius){
        GradientDrawable g=new GradientDrawable();
        g.setColor(colour);g.setCornerRadius(dp(radius));return g;
    }
    void interactive(View v,Runnable click,int colour,int radius){
        v.setFocusable(true);v.setClickable(true);
        v.setBackground(panel(colour,radius));
        v.setOnClickListener(x->click.run());
        v.setOnFocusChangeListener((x,f)->{
            GradientDrawable bg=panel(f&&colour==0?0x44263243:colour,radius);
            if(f)bg.setStroke(dp(2),Color.WHITE);
            x.setBackground(bg);
            x.animate().scaleX(f?1.045f:1).scaleY(f?1.045f:1).setDuration(135).start();
        });
    }
    TextView button(LinearLayout parent,String text,int width,Runnable action){
        TextView t=label(text,15,Color.WHITE);t.setGravity(Gravity.CENTER);
        interactive(t,action,0,21);parent.addView(t,dp(width),dp(40));return t;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("home",0);
        if(pref("device").isEmpty())save("device",UUID.randomUUID().toString());
        device=pref("device");
        scale=getResources().getDisplayMetrics().widthPixels/960f;
        scan();
        if(prefs.contains("pins")){
            if(!pref("pins").isEmpty())pins.addAll(Arrays.asList(pref("pins").split(",")));
        }else{
            pins.add("@live");
            for(String id:new String[]{TV,"com.google.android.youtube.tv","com.netflix.ninja","com.amazon.amazonvideo.livingroom"})if(apps.containsKey(id))pins.add(id);
            pins.add("@scores");
            for(String id:apps.keySet())if(pins.size()<5&&!pins.contains(id))pins.add(id);
            save("pins",String.join(",",pins));
        }
        render();
    }
    void scan(){
        apps.clear();
        List<ResolveInfo> found=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),0);
        found.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
        for(ResolveInfo a:found)if(!a.activityInfo.packageName.equals(getPackageName()))apps.put(a.activityInfo.packageName,a);
    }
    void render(){
        shade=colours[prefs.getInt("shade",0)];
        root=new FrameLayout(this);
        GradientDrawable ambient=new GradientDrawable();
        ambient.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        ambient.setGradientCenter(.72f,.22f);
        ambient.setGradientRadius(dp(790));
        ambient.setColors(new int[]{Color.rgb(Color.red(shade)+38,Color.green(shade)+39,Color.blue(shade)+42),shade,0xff040609});
        root.setBackground(ambient);
        backdrop=new ImageView(this){
            final Paint mask=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                RadialGradient ellipse=new RadialGradient(0,0,1,
                    new int[]{0xffffffff,0xfaffffff,0x88ffffff,0x00ffffff},
                    new float[]{0,.32f,.72f,1},Shader.TileMode.CLAMP);
                Matrix m=new Matrix();
                m.setScale(.72f*w,.66f*h);
                m.postTranslate(.74f*w,.29f*h);
                ellipse.setLocalMatrix(m);
                mask.setShader(ellipse);
                mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            }
            protected void onDraw(Canvas c){
                int layer=c.saveLayer(0,0,getWidth(),getHeight(),null);
                super.onDraw(c);
                c.drawRect(0,0,getWidth(),getHeight(),mask);
                c.restoreToCount(layer);
            }
        };
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop,new FrameLayout.LayoutParams(dp(760),dp(417),Gravity.TOP|Gravity.RIGHT));
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams viewport=new FrameLayout.LayoutParams(-1,-1);
        viewport.topMargin=dp(72);
        root.addView(scroll,viewport);
        LinearLayout bar=line(false);bar.setPadding(dp(37),dp(8),dp(36),0);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xbb000000,0x00000000}));
        root.addView(bar,new FrameLayout.LayoutParams(-1,dp(72),Gravity.TOP));
                button(bar,"Search",99,this::search);
        button(bar,"Home",74,()->{drawer=false;render();}).setTextColor(drawer?Color.WHITE:mint);
        button(bar,"Apps",65,()->{drawer=true;query="";render();}).setTextColor(drawer?mint:Color.WHITE);
        bar.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        button(bar,"⚙",48,this::settings).setTextSize(0,dp(23));
        FrameLayout avatar=new FrameLayout(this);
        bar.addView(avatar,dp(40),dp(40));
        profile=label(initial(),15,Color.WHITE);
        profile.setGravity(Gravity.CENTER);
        avatar.addView(profile);
        photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setBackground(panel(0xff346775,20));photo.setClipToOutline(true);
        avatar.addView(photo,new FrameLayout.LayoutParams(dp(35),dp(35),Gravity.CENTER));
        updatePhoto();
        interactive(profile,this::account,0xff346775,22);
        TextClock clock=new TextClock(this);clock.setTextSize(0,dp(19));clock.setTextColor(Color.WHITE);
        clock.setPadding(dp(16),0,0,0);bar.addView(clock);

        body=line(true);body.setGravity(Gravity.TOP);scroll.addView(body);
        if(!drawer){
            LinearLayout h=line(true);h.setPadding(dp(14),0,dp(14),0);
            kicker=label("",11,mint);kicker.setLetterSpacing(.14f);
            title=label("",26,Color.WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setSingleLine(false);title.setMaxLines(3);title.setEllipsize(null);
            title.setIncludeFontPadding(false);
            title.setAutoSizeTextTypeUniformWithConfiguration(dp(11),dp(26),1,android.util.TypedValue.COMPLEX_UNIT_PX);
            FrameLayout titleArea=new FrameLayout(this);
            titleArt=new ImageView(this);titleArt.setScaleType(ImageView.ScaleType.FIT_START);
            titleArt.setAdjustViewBounds(false);
            titleArea.addView(title);titleArea.addView(titleArt);
            subtitle=label("",14,0xffd0dce3);
            h.addView(kicker,-1,dp(21));h.addView(titleArea,-1,dp(65));h.addView(subtitle,-1,dp(23));
            metadata=label("",13,0xffe7edf5);h.addView(metadata,-1,dp(21));
            dots=line(false);h.addView(dots,-1,dp(18));
            hero=h;h.setFocusable(true);h.setOnClickListener(v->openSlide());
            h.setPivotX(0);h.setAlpha(.90f);
            h.setOnFocusChangeListener((v,on)->{
                v.animate().alpha(on?1f:.9f).scaleX(on?1.018f:1).scaleY(on?1.018f:1).setDuration(160).start();
                subtitle.setTextColor(on?mint:0xffd0dce3);
                kicker.setLetterSpacing(on?.20f:.14f);
            });
            h.setOnKeyListener((v,k,event)->{
                if(slides.size()<2||(k!=KeyEvent.KEYCODE_DPAD_LEFT&&k!=KeyEvent.KEYCODE_DPAD_RIGHT))return false;
                if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
                    slide=Math.floorMod(slide+(k==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1),slides.size());
                    showSlide();
                }
                return true;
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(443),dp(149));lp.setMargins(dp(34),dp(4),0,dp(6));body.addView(h,lp);
            showSlide();

        }
        shelves=line(true);shelves.setGravity(Gravity.TOP);body.addView(shelves,-1,-2);
        drawRows();
        setContentView(root);
        if(!drawer&&appRail!=null&&order().get(0).equals(APPS))appRail.getChildAt(0).requestFocus();
    }
    void showSlide(){
        if(drawer)return;
        dots.removeAllViews();metadata.setText("");
        titleArt.setVisibility(View.GONE);titleArt.setImageDrawable(null);titleArt.setTag(null);
        title.setVisibility(View.VISIBLE);
        if(slides.isEmpty()){
            kicker.setText("T I V A R O    /    HOME"); title.setText("Live TV");
            subtitle.setText("▶    Open live channels in Tivaro");
            backdrop.setImageDrawable(null);backdrop.setTag(null);return;
        }
        slide%=slides.size();Item i=slides.get(slide);
        kicker.setText("CONTINUE WATCHING");
        List<String> fields=new ArrayList<>();
        if(!i.rating.isEmpty())fields.add(i.rating);
        if(i.duration>i.position)fields.add("Ends at "+android.text.format.DateFormat.getTimeFormat(this)
            .format(new Date(System.currentTimeMillis()+i.duration-i.position)));
        metadata.setText(String.join("    ·    ",fields));
        for(int n=0;n<slides.size();n++){
            View dot=new View(this);dot.setBackground(panel(n==slide?mint:0x68ffffff,4));
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(6),dp(6));
            size.rightMargin=dp(6);dots.addView(dot,size);
        }
        title.setText(i.title);subtitle.setText("▶    "+i.detail+"    ·    "+Math.round(100*i.progress)+"% watched");
        hero.setContentDescription(i.title+" "+i.detail+" "+metadata.getText());
        title.setVisibility(i.logo.isEmpty()?View.VISIBLE:View.INVISIBLE);
        heroImage(i.logo,true,true);
        heroImage(i.image,false,true);
        for(int step:new int[]{1,-1}){
            Item neighbour=slides.get(Math.floorMod(slide+step,slides.size()));
            heroImage(neighbour.logo,true,false);
            heroImage(neighbour.image,false,false);
        }
    }
    void openSlide(){if(slides.isEmpty())launch("@live");else open(slides.get(slide));}
    LinearLayout rail(LinearLayout parent,String name){
        TextView heading=label(name,16,0xffeef4f8);
        heading.setTypeface(Typeface.create("sans-serif-medium",0));
        heading.setPadding(dp(48),0,0,0);parent.addView(heading,-1,dp(22));
        HorizontalScrollView sc=new HorizontalScrollView(this){
            protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect){
                Rect padded=new Rect(rect);
                padded.inset(-dp(12),0);
                return super.computeScrollDeltaToGetChildRectOnScreen(padded);
            }
        };
        sc.setClipToPadding(false);sc.setPadding(dp(30),0,dp(30),0);sc.setHorizontalScrollBarEnabled(false);
        LinearLayout l=line(false);l.setPadding(dp(12),dp(3),dp(12),dp(5));
        sc.addView(l);parent.addView(sc,-1,-2);return l;
    }
    FrameLayout tile(LinearLayout rail,int w,int h,Runnable action,int colour){
        FrameLayout box=new FrameLayout(this);
        interactive(box,action,colour,9);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(w),dp(h));
        lp.setMargins(dp(6),dp(6),dp(6),dp(6));rail.addView(box,lp);
        return box;
    }
    String name(String id){
        if(id.equals("@live"))return "Live TV";
        if(id.equals("@scores"))return "Scores";
        if(id.equals("@episodes"))return "New episodes";
        if(id.equals("+"))return "＋";
        return apps.containsKey(id)?apps.get(id).loadLabel(getPackageManager()).toString():id;
    }
    View app(LinearLayout rail,String id,boolean pin){
        FrameLayout v=tile(rail,116,65,()->{if(id.equals("+"))add();else launch(id);},
            id.equals("@live")?0xff107a70:id.equals("@scores")?0xff444092:0xff273446);
        Drawable banner=apps.containsKey(id)?apps.get(id).activityInfo.loadBanner(getPackageManager()):null;
        if(banner!=null){
            ImageView b=new ImageView(this);b.setImageDrawable(banner);b.setScaleType(ImageView.ScaleType.CENTER_CROP);
            b.setBackground(panel(Color.BLACK,7));b.setClipToOutline(true);
            v.addView(b,new FrameLayout.LayoutParams(dp(112),dp(61),Gravity.CENTER));
        }else{
            TextView t=label(name(id),id.equals("+")?29:15,Color.WHITE);t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            if(apps.containsKey(id)){
                Drawable icon=apps.get(id).loadIcon(getPackageManager());icon.setBounds(0,0,dp(33),dp(33));t.setCompoundDrawables(null,icon,null,null);
            }else if(id.startsWith("@")){
                t.setText("T I V A R O\n"+name(id));t.setSingleLine(false);t.setTextSize(0,dp(14));
            }
            v.addView(t);
        }
        v.setContentDescription(name(id));
        if(!id.equals("+"))v.setOnLongClickListener(x->{if(pin)manage(id);else if(!pins.contains(id)){pins.add(id);persist();toast("Added to favourites");}return true;});
        return v;
    }
    void favourites(){
        appRail=rail(shelves,APPS);
        for(String id:pins)if(id.startsWith("@")||apps.containsKey(id))app(appRail,id,true).setTag("pin/"+id);
        app(appRail,"+",true).setTag("pin/+");
    }
    void persist(){save("pins",String.join(",",pins));}
    void updatePins(int focus){
        persist();drawRows();
        appRail.getChildAt(Math.min(focus,appRail.getChildCount()-1)).requestFocus();
    }
    List<String> order(){
        Set<String> available=new LinkedHashSet<>();
        available.add(APPS);available.addAll(rows.keySet());
        List<String> result=new ArrayList<>();
        try{
            JSONArray saved=new JSONArray(pref("order"));
            for(int i=0;i<saved.length();i++)if(available.remove(saved.getString(i)))result.add(saved.getString(i));
        }catch(JSONException ignored){}
        result.addAll(available);
        return result;
    }
    void manageRows(int selection){
        List<String> names=order();
        String[] labels=new String[names.size()];
        for(int i=0;i<names.size();i++)labels[i]=(hiddenRows.contains(names.get(i))?"○   ":"✓   ")+names.get(i);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Visible rows").setItems(labels,null).show();
        dialog.getListView().setOnItemClickListener((list,view,i,id)->{
            String name=names.get(i);
            menu(name,new String[]{"Move up","Move down","Move to top",hiddenRows.contains(name)?"Show":"Hide"},op->{
                int dest=op==0?Math.max(0,i-1):op==1?Math.min(names.size()-1,i+1):op==2?0:i;
                if(op==3){
                    Set<String> copy=new HashSet<>(hiddenRows);
                    if(!copy.remove(name))copy.add(name);
                    hiddenRows=copy;
                    prefs.edit().putStringSet("hidden",copy).apply();
                }else{
                    names.remove(i);names.add(dest,name);
                    save("order",new JSONArray(names).toString());
                }
                drawRows();dialog.dismiss();manageRows(dest);
            });
        });
        dialog.getListView().setSelection(selection);
    }
    void add(){
        List<String> options=new ArrayList<>(Arrays.asList("@live","@scores","@episodes"));
        options.addAll(apps.keySet());options.removeAll(pins);
        if(options.isEmpty()){toast("All apps are pinned");return;}
        String[] labels=new String[options.size()];
        for(int i=0;i<labels.length;i++)labels[i]=name(options.get(i));
        menu("Add favourite",labels,n->{pins.add(options.get(n));updatePins(pins.size()-1);});
    }
    void manage(String id){
        int index=pins.indexOf(id);
        menu(name(id),new String[]{"Open","Move left","Move right","Remove from favourites"},n->{
            if(n==0){launch(id);return;}
            int dest=index;
            if(n==3)pins.remove(index);
            else{dest=Math.max(0,Math.min(pins.size()-1,index+(n==1?-1:1)));Collections.swap(pins,index,dest);}
            updatePins(dest);
        });
    }
    void launch(String id){
        if(id.startsWith("@")){
            Intent i=id.equals("@episodes")?new Intent(TV+".OPEN_NEW_EPISODES"):
                new Intent(Intent.ACTION_VIEW,Uri.parse("tivaro://widget/"+(id.equals("@live")?"channels":"scores")));
            start(i.setClassName(TV,TV+".MainActivity"));return;
        }
        start(getPackageManager().getLeanbackLaunchIntentForPackage(id));
    }
    void start(Intent i){
        try{if(i==null)throw new ActivityNotFoundException();startActivity(i);}
        catch(RuntimeException e){toast("Unavailable on this TV");}
    }
    boolean playerHasFeed(){
        ProviderInfo provider=getPackageManager().resolveContentProvider(URI.getAuthority(),0);
        return provider!=null&&TV.equals(provider.packageName);
    }
    void open(Item item){
        if(item.owner.equals("setup")){
            new AlertDialog.Builder(this).setTitle("Favourite TV programmes")
                .setMessage(item.detail.startsWith("Accounts")?"Choose the same Google account in Home and Tivaro.":shared==null?
                    (playerHasFeed()?"Home could not connect securely to Tivaro Player. Open Player and return to Home to try again.":
                    "This Tivaro Player build does not share favourites. The public 1.1.103 release lacks this feature. Install a Player build with Home sharing over the existing app, then open Player once. No extra app or sharing switch is needed."):
                    shared.getBoolean("locked")?"Tivaro parental controls restrict sharing.":"Check favourite channels in your active Tivaro guide playlists.")
                .setPositiveButton("Open Tivaro",(d,n)->launch("@live")).setNegativeButton("Close",null).show();return;
        }
        if(item.owner.equals("sport")){launch("@scores");return;}
        if(item.owner.equals("jelly")){
            String name=item.title+(item.detail.isEmpty()?"":" · "+item.detail);
            Intent video=new Intent().putExtra("title",name).putExtra("server",media("server"))
                .putExtra("user",media("user")).putExtra("shared",usePlayer()).putExtra("id",item.action)
                .putExtra("position",item.position).putExtra("language",shared==null?"":shared.getString("language",""));
            if(usePlayer()&&shared!=null&&shared.getInt("version")>=3){
                try{
                    startActivityForResult(video.setClassName(TV,TV+".launcher.HomeActivity"),42);
                    return;
                }catch(ActivityNotFoundException|SecurityException ignored){}
            }
            start(video.setClass(this,Playback.class));
            return;
        }
        try{
            Intent i=Intent.parseUri(item.action,Intent.URI_INTENT_SCHEME);
            if(i.getComponent()!=null&&!item.owner.equals(i.getComponent().getPackageName()))return;
            i.setSelector(null);i.setPackage(item.owner);
            if(item.owner.equals(TV))i.setClassName(TV,TV+".MainActivity");
            start(i);
        }catch(Exception e){toast("Invalid programme link");}
    }
    final ExecutorService heroLoads=Executors.newFixedThreadPool(3);
    final Set<String> pendingHero=new HashSet<>();
    final Set<String> missingLogos=new HashSet<>();
    int artSession;
    void clearArt(){
        artSession++;
        pendingHero.clear();
        missingLogos.clear();
        cache.evictAll();
    }
    static Bitmap trimLogo(Bitmap source){
        if(source==null||!source.hasAlpha())return source;
        int w=source.getWidth(),h=source.getHeight(),left=w,right=-1,top=h,bottom=-1;
        int[] row=new int[w];
        for(int y=0;y<h;y++){
            source.getPixels(row,0,w,0,y,w,1);
            for(int x=0;x<w;x++)if((row[x]>>>24)>8){
                left=Math.min(left,x);right=Math.max(right,x);
                top=Math.min(top,y);bottom=y;
            }
        }
        return right<0?null:Bitmap.createBitmap(source,left,top,right-left+1,bottom-top+1);
    }
    void displayHero(String key,boolean logo,Bitmap bitmap){
        ImageView target=logo?titleArt:backdrop;
        if(!key.equals(target.getTag()))return;
        if(logo)title.setVisibility(bitmap==null?View.VISIBLE:View.INVISIBLE);
        target.setImageBitmap(bitmap);
        target.setVisibility(bitmap==null?View.GONE:View.VISIBLE);
    }
    void heroImage(String url,boolean logo,boolean current){
        String key=url+(logo?"#logo":"#large");
        ImageView target=logo?titleArt:backdrop;
        if(current)target.setTag(key);
        Bitmap ready=cache.get(key);
        if(ready!=null||missingLogos.contains(key)||!url.startsWith(media("server")+"/Items/")){
            if(current)displayHero(key,logo,ready);
            return;
        }
        if(current)target.setImageDrawable(null);
        if(!pendingHero.add(key))return;
        int session=artSession;
        String token=media("token");
        heroLoads.execute(()->{
            Bitmap result=null;
            try{
                HttpURLConnection http=connect(url,token);
                try(InputStream in=http.getInputStream()){
                    Bitmap decoded=BitmapFactory.decodeStream(in);
                    result=logo?trimLogo(decoded):decoded;
                }finally{http.disconnect();}
            }catch(Exception ignored){}
            Bitmap loaded=result;
            handler.post(()->{
                if(session!=artSession||isDestroyed())return;
                pendingHero.remove(key);
                if(loaded!=null)cache.put(key,loaded);
                else if(logo)missingLogos.add(key);
                displayHero(key,logo,loaded);
            });
        });
    }
    void image(ImageView target,Item item){
        String url=item.image;
        if(url.isEmpty())return;
        String key=url+"#small";
        target.setTag(key);
        Bitmap cached=cache.get(key);
        if(cached!=null){target.setImageBitmap(cached);target.setVisibility(View.VISIBLE);return;}
        String token=item.owner.equals("jelly")?media("token"):null;
        if(token!=null&&!url.startsWith(media("server")+"/Items/"))return;
        art.execute(()->{
            try{
                Uri uri=Uri.parse(url);
                HttpURLConnection http=null;
                if(url.startsWith("https://")||url.startsWith("http://"))http=connect(url,token);
                else if(!"content".equals(uri.getScheme())&&!"android.resource".equals(uri.getScheme()))return;
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inSampleSize=token==null?1:4;
                try(InputStream in=http==null?getContentResolver().openInputStream(uri):http.getInputStream()){
                    Bitmap b=BitmapFactory.decodeStream(in,null,opts);
                    if(b==null)return;
                    cache.put(key,b);
                    handler.post(()->{
                        if(key.equals(target.getTag())){

                            target.setVisibility(View.VISIBLE);target.setAlpha(0f);target.setImageBitmap(b);target.animate().alpha(1).setDuration(450);
                        }
                    });
                }finally{if(http!=null)http.disconnect();}
            }catch(Exception ignored){}
        });
    }
    void badge(FrameLayout parent,String url,int size,int gravity,int margin){
        if(!url.startsWith("https://"))return;
        ImageView badge=new ImageView(this);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(size),dp(size),gravity);
        pos.setMargins(dp(margin),dp(margin),dp(margin),dp(margin));
        parent.addView(badge,pos);
        image(badge,new Item("","",url,"","badge"));
    }
    void matchCard(FrameLayout surface,Item item){
        ImageView pitch=new ImageView(this);
        pitch.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pitch.setImageResource(R.drawable.match_centre_pitch);
        surface.addView(pitch);
        badge(surface,item.homeBadge,70,Gravity.CENTER_VERTICAL|Gravity.LEFT,7);
        badge(surface,item.awayBadge,70,Gravity.CENTER_VERTICAL|Gravity.RIGHT,7);
        View scrim=new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x66000000,0x26000000,0xea000000}));
        surface.addView(scrim);
        badge(surface,item.leagueBadge,23,Gravity.TOP|Gravity.LEFT,5);
        badge(surface,item.broadcast,19,Gravity.TOP|Gravity.CENTER_HORIZONTAL,5);
        if(item.live||item.finished){
            LinearLayout scores=line(false);
            for(String score:item.score.split(" : ")){
                TextView number=label(score,34,Color.WHITE);
                number.setGravity(Gravity.CENTER);number.setTypeface(Typeface.DEFAULT_BOLD);
                number.setShadowLayer(dp(6),0,dp(2),Color.BLACK);
                scores.addView(number,new LinearLayout.LayoutParams(0,-1,1));
            }
            surface.addView(scores);
        }
        long mins=Math.max(0,(item.time-System.currentTimeMillis())/60000);
        String countdown=mins>=1440?mins/1440+"d "+(mins/60)%24+"h":mins>=60?mins/60+"h "+mins%60+"m":mins+"m";
        String state=item.live?item.detail:item.finished?"FULL TIME":item.time>0?"In "+countdown:"UPCOMING";
        TextView status=label(state,10,item.live?mint:Color.WHITE);status.setMaxWidth(dp(132));
        status.setBackground(panel(0xc9000000,5));status.setPadding(dp(6),0,dp(6),0);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        FrameLayout.LayoutParams pill=new FrameLayout.LayoutParams(-2,dp(19),Gravity.TOP|Gravity.RIGHT);
        pill.setMargins(0,dp(5),dp(5),0);surface.addView(status,pill);
        LinearLayout footer=line(true);
        footer.setBackground(panel(0xb0000000,5));
        boolean scheduled=!item.live&&!item.finished;
        boolean goals=!item.homeGoals.isEmpty()||!item.awayGoals.isEmpty();
        TextView caption=label(scheduled?item.detail:String.join("   ·   ",item.teams),11,Color.WHITE);
        caption.setGravity(Gravity.CENTER);caption.setTypeface(Typeface.DEFAULT_BOLD);footer.addView(caption,-1,dp(16));
        String context=scheduled&&!item.venue.isEmpty()?item.venue:scheduled?String.join(" v ",item.teams):item.league;
        if(goals){
            LinearLayout scorers=line(false);
            for(String goalsText:new String[]{item.homeGoals,item.awayGoals}){
                TextView text=label(goalsText,10,Color.WHITE);text.setGravity(Gravity.CENTER);
                scorers.addView(text,new LinearLayout.LayoutParams(0,dp(15),1));
            }
            footer.addView(scorers);
        }else if(!context.isEmpty()){
            TextView detail=label(context,10,0xffe4edec);detail.setGravity(Gravity.CENTER);
            footer.addView(detail,-1,dp(13));
        }
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        lp.setMargins(dp(6),0,dp(6),dp(5));surface.addView(footer,lp);
    }
    boolean matches(String s){return s.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));}
    void drawRows(){
        View old=getCurrentFocus();
        String key=old!=null&&old.getTag() instanceof String?(String)old.getTag():null;
        shelves.removeAllViews();appRail=null;
        if(drawer){
            int count=0;LinearLayout l=null;
            for(String id:apps.keySet())if(matches(name(id))){
                if(count%6==0)l=rail(shelves,count==0?"Apps":"");
                app(l,id,false).setTag(id);count++;
            }
        }
        if(!drawer||!query.isEmpty()){
            for(String name:order()){
                if(hidden().contains(name))continue;
                if(name.equals(APPS)){if(!drawer)favourites();continue;}
                LinearLayout l=null;
                for(Item item:rows.get(name)){

                    if(drawer&&!matches(item.title+" "+item.detail+" "+Arrays.toString(item.teams)))continue;
                    if(l==null)l=rail(shelves,name);
                    FrameLayout box=tile(l,172,96,()->open(item),item.teams==null?0xff202e40:0xff17373e);
                    box.setTag(name+item.action+(item.teams==null?item.title:Arrays.toString(item.teams)));
                    FrameLayout surface=new FrameLayout(this);
                    surface.setBackground(panel(0xff202e40,7));surface.setClipToOutline(true);
                    FrameLayout.LayoutParams inset=new FrameLayout.LayoutParams(-1,-1);
                    inset.setMargins(dp(2),dp(2),dp(2),dp(2));
                    box.addView(surface,inset);
                    if(item.teams!=null){
                        matchCard(surface,item);
                        box.setContentDescription(item.title+" "+item.detail+" "+item.venue);
                        box.setOnLongClickListener(v->{
                            String path=paths().get(name);
                            if(path!=null)for(String team:item.teams)save("path/"+team,path);
                            teams(item.teams);return true;});
                        continue;
                    }
                    if(!item.homeBadge.isEmpty()){
                        surface.setBackgroundResource(R.drawable.match_centre_pitch);
                        surface.setClipToOutline(false);
                        FrameLayout wrap=new FrameLayout(this);
                        wrap.setBackground(panel(0xff202e40,7));wrap.setClipToOutline(true);
                        box.removeView(surface);box.addView(wrap,inset);wrap.addView(surface);
                        badge(surface,item.homeBadge,63,Gravity.TOP|Gravity.CENTER_HORIZONTAL,5);
                    }
                    if(!item.image.isEmpty()){
                        ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        surface.addView(img);image(img,item);
                    }
                    LinearLayout info=line(true);info.setGravity(Gravity.BOTTOM);
                    info.setPadding(dp(11),0,dp(11),dp(9));
                    info.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x15000000,0xf3000000}));
                    TextView t=label(item.title,14,Color.WHITE);t.setTypeface(Typeface.DEFAULT_BOLD);
                    info.addView(t,-1,dp(24));
                    if(!item.detail.isEmpty())info.addView(label(item.detail,12,0xffdae3ed),-1,dp(19));
                    surface.addView(info);
                    if(item.progress>0){
                        View progress=new View(this);progress.setBackgroundColor(mint);
                        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp((int)(146*Math.min(1,item.progress))),dp(2),Gravity.BOTTOM);
                        lp.setMargins(dp(11),0,0,dp(5));surface.addView(progress,lp);
                    }
                }
            }
        }
        if(shelves.getChildCount()==0||(!drawer&&shelves.getChildCount()==2&&appRail!=null)){
            LinearLayout l=rail(shelves,drawer?"No matches":"Personalise home");
            button(l,drawer?"Search again":"Connect Jellyfin",158,drawer?this::search:this::jelly);
            if(!drawer)button(l,"Follow leagues",146,()->{if(linked)launch("@scores");else leagues();});
        }
        if(key!=null){
            View restored=shelves.findViewWithTag(key);
            if(restored!=null)restored.requestFocus();
        }else if(drawer&&old==null)shelves.requestFocus();
    }
    Set<String> set(String k){return new LinkedHashSet<>(prefs.getStringSet(k,Collections.emptySet()));}
    Set<String> hidden(){return hiddenRows;}
    Set<String> hiddenRows=new HashSet<>();
    void refresh(){
        int version=++generation;
        hiddenRows=set("hidden");
        boolean reuse=usePlayer();
        Set<String> leagues=set("leagues");
        boolean installed=apps.containsKey(TV);
        Map<String,List<Item>> previous=new HashMap<>(rows);
        boolean wasLinked=linked;
        io.execute(()->{
            Bundle incoming=request(this,"home",reuse?"use-session":null);
            String selected=pref("account");
            boolean mismatch=incoming!=null&&!selected.isEmpty()&&!incoming.getString("account","").isEmpty()
                &&!selected.equalsIgnoreCase(incoming.getString("account"));
            Bundle data=mismatch?null:incoming;
            Map<String,List<Item>> next=new LinkedHashMap<>(), previews=channels(this);
            List<Item> tv=programmes(data,previews);
            if(tv.isEmpty()&&installed)tv.add(new Item("Favourite TV programmes",mismatch?"Accounts differ · Select for details":data==null?(playerHasFeed()?"Player connection unavailable":"Player lacks Home sharing"):data.getBoolean("locked")?"Parental lock enabled":"No visible favourites","","live","setup"));
            next.put(TV_ROW,tv);
            List<Item> picked=new ArrayList<>();
            if(data!=null){
                try{
                    JSONArray followed=new JSONArray(data.getString("leagues","[]"));
                    for(int n=0;n<followed.length();n++){
                        JSONObject lg=followed.getJSONObject(n);
                        String league=lg.getString("name");
                        next.put(league,wasLinked?previous.getOrDefault(league,Collections.emptyList()):Collections.emptyList());
                    }
                }catch(JSONException ignored){}
            }else for(String league:LEAGUES)if(leagues.contains(league))next.put(league,wasLinked?Collections.emptyList():previous.getOrDefault(league,Collections.emptyList()));

            next.put(TEAMS,picked);
            List<Item> resume=new ArrayList<>();
            String base=reuse?(data==null?"":data.getString("server","")):pref("server");
            String user=reuse?(data==null?"":data.getString("user","")):pref("user");
            String token=reuse?(data==null?"":data.getString("token","")):pref("token");
            if(!token.isEmpty()&&!base.isEmpty()){
                try{
                    resume.addAll(library(base,user,token,true));
                    next.put("Continue watching",resume);
                    next.put("Recently added  ·  Jellyfin",library(base,user,token,false));
                }catch(Exception e){handler.post(()->{if(active&&version==generation)toast("Could not load Jellyfin");});}
            }
            next.putAll(previews);
            handler.post(()->{
                if(version!=generation||!active)return;
                shared=data;linked=data!=null;updatePhoto();
                if(mismatch&&!warnedAccount){toast("Select the same Google account in Tivaro to sync");warnedAccount=true;}
                extraGames.clear();
                if(!linked||data.getBoolean("locked")||data.containsKey("favourites"))playerTeams.clear();
                missingLogos.clear();slides.clear();slides.addAll(resume);showSlide();
                rows.clear();rows.putAll(next);combineTeams();drawRows();
                loadExtras(version);
                if(data!=null){
                    try{
                        JSONArray followed=new JSONArray(data.getString("leagues","[]"));
                        for(int n=0;n<followed.length();n++){
                            JSONObject lg=followed.getJSONObject(n);
                            String id=lg.getString("id"), name=lg.getString("name");
                            String path=lg.optString("path");
                            sportsRow(version,name,()->{
                                List<Item> source=new ArrayList<>(games(this,id));
                                if(!path.isEmpty())try{source.addAll(Schedule.league(name,path));}catch(Exception ignored){}
                                return source;
                            });
                        }
                    }catch(JSONException ignored){}
                    if(!data.getBoolean("locked"))sportsRow(version,TEAMS,()->games(this,null));
                }else{
                    for(int i=0;i<LEAGUES.length;i++){
                        final int index=i;
                        if(leagues.contains(LEAGUES[i]))sportsRow(version,LEAGUES[i],()->Schedule.league(LEAGUES[index],PATH[index]));
                    }
                }
            });
        });
    }
    void sportsRow(int version,String name,Callable<List<Item>> load){
        io.execute(()->{
            if(version!=generation)return;
            List<Item> results=new ArrayList<>();
            try{
                List<Item> raw=load.call();
                long now=System.currentTimeMillis();
                for(Item i:raw)Schedule.rememberFinish(prefs,i,now);
                if(name.startsWith("extra/")||name.equals(TEAMS))results.addAll(raw);
                else results.addAll(Schedule.select(raw,null,now));
                if(results.isEmpty()&&!name.equals(TEAMS))results.add(new Item("No fixtures","Check back later","","scores","sport"));
            }catch(Exception e){results.add(new Item("Scores unavailable","Open Tivaro Sports","","scores","sport"));}
            handler.post(()->{
                if(version!=generation||!active)return;
                if(name.equals(TEAMS)){
                    playerTeams.clear();
                    for(Item item:results)if(!item.title.equals("Scores unavailable"))playerTeams.add(item);
                }
                else if(name.startsWith("extra/"))extraGames.put(name,results);
                else rows.put(name,results);
                combineTeams();
                handler.removeCallbacks(redraw);handler.postDelayed(redraw,180);
            });
        });
    }
    final Runnable redraw=()->{if(active)drawRows();};
    final Runnable rotate=new Runnable(){
        public void run(){
            if(!drawer&&slides.size()>1&&!hero.hasFocus()&&scroll.getScrollY()==0){slide++;showSlide();}
            handler.postDelayed(this,9000);
        }
    };
    final Runnable poll=new Runnable(){
        public void run(){Updates.daily(Home.this);refresh();handler.postDelayed(this,60000);}
    };
    protected void onResume(){super.onResume();active=true;promptHome();scan();poll.run();handler.postDelayed(rotate,9000);}
    protected void onPause(){active=false;handler.removeCallbacks(poll);handler.removeCallbacks(rotate);super.onPause();}
    protected void onDestroy(){generation++;io.shutdownNow();art.shutdownNow();heroLoads.shutdownNow();super.onDestroy();}
    protected void onNewIntent(Intent i){super.onNewIntent(i);if(Intent.ACTION_MAIN.equals(i.getAction())){
            if(drawer||scroll==null){drawer=false;render();return;}
            if(appRail!=null&&appRail.getChildCount()>0&&order().get(0).equals(APPS))appRail.getChildAt(0).requestFocus();
            else hero.requestFocus();
            scroll.scrollTo(0,0);
        }}
    public void onBackPressed(){
        if(drawer){drawer=false;render();}
        else if(scroll.getScrollY()>0){scroll.smoothScrollTo(0,0);hero.requestFocus();}
        else if(!isTaskRoot()||!Intent.ACTION_MAIN.equals(getIntent().getAction())||!getIntent().hasCategory(Intent.CATEGORY_HOME))finish();
    }
    interface Choice{void select(int n);}
    void menu(String title,String[] labels,Choice choice){
        new AlertDialog.Builder(this).setTitle(title).setItems(labels,(d,n)->choice.select(n)).show();
    }
    // Keep parent lists mounted so Android Back restores their selection and scroll position.
    AlertDialog page(String title,String[] labels,Choice choice){
        AlertDialog parent=new AlertDialog.Builder(this).setTitle(title).setItems(labels,null).show();
        parent.getListView().setOnItemClickListener((list,view,index,id)->choice.select(index));
        return parent;
    }
    AlertDialog waiting(String message){
        return new AlertDialog.Builder(this).setMessage(message).setNegativeButton("Cancel",null).show();
    }
    void settings(){
        page("Tivaro Home",new String[]{"Background colour","Jellyfin","Follow leagues","Favourite teams","Visible rows","Android TV settings","Updates","Default launcher"},n->{
            switch(n){
                case 0:menu("Background colour",new String[]{"Midnight","Forest","Plum","Ember","Graphite"},i->{prefs.edit().putInt("shade",i).apply();render();});break;
                case 1:jelly();break;
                case 2:if(linked)launch("@scores");else leagues();break;
                case 3:teams(new String[0]);break;
                case 4:manageRows(0);break;
                case 5:start(new Intent(Settings.ACTION_SETTINGS));break;
                case 6:Updates.settings(this);break;
                case 7:launcherOptions();break;
            }
        });
    }
    void multiple(String title,String key,String[] labels,boolean invert){
        Set<String> selected=set(key);
        boolean[] checked=new boolean[labels.length];
        for(int i=0;i<labels.length;i++)checked[i]=selected.contains(labels[i])!=invert;
        new AlertDialog.Builder(this).setTitle(title).setMultiChoiceItems(labels,checked,(d,n,on)->{
            if(on!=invert)selected.add(labels[n]);else selected.remove(labels[n]);
        }).setPositiveButton("Save",(d,n)->{prefs.edit().putStringSet(key,selected).apply();refresh();}).setNegativeButton("Cancel",null).show();
    }
    void leagues(){multiple("Follow leagues","leagues",LEAGUES,false);}
    void teams(String[] candidates){
        if(candidates.length>0){
            multiple("Favourite teams", "teams", candidates,false);
            return;
        }
        Map<String,String> leagues=catalog(shared,"catalog");

        for(int i=0;i<LEAGUES.length;i++)leagues.putIfAbsent(LEAGUES[i],"local:"+i);
        List<String> options=new ArrayList<>(leagues.keySet());
        Collections.sort(options,String.CASE_INSENSITIVE_ORDER);
        options.add(0,"My teams");
        page("Favourite teams · choose a league",options.toArray(new String[0]),index->{
            if(index==0){
                Set<String> local=set("teams");
                List<String> names=new ArrayList<>();
                for(String club:playerClubs().keySet())names.add(club+"  ·  Tivaro");
                names.addAll(local);
                if(names.isEmpty()){toast("Choose a league to follow teams");return;}
                page("My teams",names.toArray(new String[0]),i->{
                    if(i<names.size()-local.size())launch("@scores");
                    else multiple("Teams added in Home","teams",local.toArray(new String[0]),false);
                });
                return;
            }
            String league=options.get(index),id=leagues.get(league),route=paths().get(league);
            AlertDialog loading=waiting("Loading "+league+"…");
            io.execute(()->{
                Set<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                try{
                    if(id.startsWith("local:")){
                        String path=PATH[Integer.parseInt(id.substring(6))];
                        Map<String,String> roster=Schedule.roster(path);
                        names.addAll(roster.keySet());
                        SharedPreferences.Editor edit=prefs.edit();
                        for(Map.Entry<String,String> team:roster.entrySet())edit.putString("path/"+team.getKey(),path).putString("teamId/"+team.getKey(),team.getValue());
                        edit.apply();
                    }
                    else{
                        Bundle b=request(this,"roster",id);
                        if(b!=null){
                            JSONArray data=new JSONArray(b.getString("names","[]"));
                            JSONObject ids=new JSONObject(b.getString("ids","{}"));
                            SharedPreferences.Editor edit=prefs.edit();
                            for(int i=0;i<data.length();i++){
                                String name=data.getString(i);names.add(name);
                                String code=ids.optString(name);
                                if(route!=null&&code.startsWith("espn-t-"))edit.putString("path/"+name,route).putString("teamId/"+name,code.substring(code.lastIndexOf('-')+1));
                            }
                            edit.apply();
                        }
                    }
                }catch(Exception ignored){}
                String key="roster/"+league;
                if(names.isEmpty())names.addAll(set(key));
                else prefs.edit().putStringSet(key,new HashSet<>(names)).apply();
                handler.post(()->{
                    if(!loading.isShowing()||isDestroyed())return;
                    loading.dismiss();
                    if(!active)return;
                    if(names.isEmpty()){toast("No roster available for "+league);return;}
                    Set<String> fromPlayer=new HashSet<>(playerClubs().keySet());
                    for(Item item:rows.getOrDefault(TEAMS,Collections.emptyList()))if(!item.followed.isEmpty())fromPlayer.add(item.followed);
                    String[] teams=names.toArray(new String[0]),labels=teams.clone();
                    Set<String> chosen=set("teams");
                    boolean[] checked=new boolean[teams.length];
                    for(int i=0;i<teams.length;i++){
                        checked[i]=chosen.contains(teams[i])||fromPlayer.contains(teams[i]);
                        if(fromPlayer.contains(teams[i]))labels[i]+="  ·  Tivaro";
                    }
                    new AlertDialog.Builder(this).setTitle(league).setMultiChoiceItems(labels,checked,(d,i,on)->{
                        if(fromPlayer.contains(teams[i])){
                            ((AlertDialog)d).getListView().setItemChecked(i,true);
                            toast("Manage this team in Tivaro");
                        }else if(on)chosen.add(teams[i]);else chosen.remove(teams[i]);
                    }).setPositiveButton("Save",(d,n)->{prefs.edit().putStringSet("teams",chosen).apply();refresh();})
                    .setNegativeButton("Cancel",null).show();
                });
            });
        });
    }
    boolean warnedAccount;
    void updatePhoto(){
        profile.setText(initial());
        String url=pref("photo");
        if(url.isEmpty()&&shared!=null&&pref("account").isEmpty()&&!prefs.getBoolean("signedOut",false))
            url=shared.getString("photo","");
        if(url.isEmpty()&&shared!=null&&!pref("account").isEmpty()&&pref("account").equalsIgnoreCase(shared.getString("account","")))
            url=shared.getString("photo","");
        if(url.equals(photo.getTag(R.id.avatar_url))&&(url.isEmpty()||photo.getDrawable()!=null))return;
        photo.setTag(R.id.avatar_url,url);
        photo.setContentDescription(url.isEmpty()?null:"Google profile");
        photo.setVisibility(View.GONE);photo.setImageDrawable(null);photo.setTag(null);
        if(url.startsWith("https://"))image(photo,new Item("","",url,"","avatar"));
    }
    void selected(String account,String url){
        prefs.edit().putBoolean("signedOut",account.isEmpty()).putString("account",account).putString("photo",url).apply();
        warnedAccount=false;shared=null;playerTeams.clear();slides.clear();rows.clear();
        clearArt();updatePhoto();showSlide();drawRows();refresh();
    }
    String initial(){return pref("account").isEmpty()?"●":pref("account").substring(0,1).toUpperCase(Locale.ROOT);}
    void account(){
        GoogleSignInOptions opts=new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail().requestProfile().build();
        GoogleSignInClient google=GoogleSignIn.getClient(this,opts);
        menu(pref("account").isEmpty()?"Google account":pref("account"),new String[]{"Sign in with Google","Choose device account","Sign out of Home"},i->{
            if(i==2){google.signOut();selected("","");return;}
            if(i==1){chooseAccount();return;}
            if(shared!=null&&shared.getInt("version")>=3){
                try{
                    startActivityForResult(new Intent("tv.tivaro.home.PROFILE").setClassName(TV,TV+".launcher.HomeActivity"),43);
                    return;
                }catch(RuntimeException ignored){}
            }
            try{startActivityForResult(google.getSignInIntent(),9);}catch(RuntimeException e){chooseAccount();}
        });
    }
    void chooseAccount(){
        try{startActivityForResult(AccountManager.newChooseAccountIntent(null,null,new String[]{"com.google"},null,null,null,null),2);}
        catch(RuntimeException e){start(new Intent(Settings.ACTION_SYNC_SETTINGS));}
    }
    protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==8&&result!=RESULT_OK&&!defaultHome()){
            new AlertDialog.Builder(this).setTitle("Home app unchanged")
                .setMessage("You can also try Android’s Home settings. Some TVs only allow the built-in launcher.")
                .setNegativeButton("Close",null).setPositiveButton("Home settings",(d,n)->homeSettings()).show();
        }
        if(code==43){
            if(result==RESULT_OK&&data!=null&&data.getStringExtra("email")!=null){
                String url=data.getStringExtra("photo");
                selected(data.getStringExtra("email"),url==null?"":url);
                if(url==null||url.isEmpty())toast("Google did not return a profile photo");
            }else toast("Google sign-in was cancelled or unavailable");
        }
        if(code==9){
            try{
                GoogleSignInAccount g=GoogleSignIn.getSignedInAccountFromIntent(data).getResult(com.google.android.gms.common.api.ApiException.class);
                selected(g.getEmail()==null?"":g.getEmail(),g.getPhotoUrl()==null?"":g.getPhotoUrl().toString());
            }catch(Exception e){toast("Google sign-in unavailable. Try Choose device account.");}
        }
        if(code==2&&result==RESULT_OK&&data!=null)selected(data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME),"");
    }
    EditText input(LinearLayout form,String hint){
        EditText e=new EditText(this);e.setSingleLine();e.setHint(hint);form.addView(e,-1,-2);return e;
    }
    void search(){
        LinearLayout form=line(true);EditText text=input(form,"Apps, programmes and teams");
        new AlertDialog.Builder(this).setTitle("Search home").setView(form).setPositiveButton("Search",(d,n)->{
            query=text.getText().toString().trim();drawer=true;render();
        }).show();
    }
    void jelly(){
        String suggested=shared==null?"":shared.getString("server","");
        if(shared!=null&&shared.getBoolean("locked"))toast("Tivaro parental lock prevents sharing");
        if(!suggested.isEmpty()){
            page("Jellyfin",new String[]{"Use Tivaro session · "+suggested,"Connect manually","Disconnect"},i->{
                if(i==1){login(suggested);return;}
                prefs.edit().putBoolean("usePlayer",i==0).remove("server").remove("user").remove("token").apply();
                clearArt();slides.clear();rows.clear();render();refresh();
            });
        }else if(!pref("server").isEmpty())login(pref("server"));
        else{
            AlertDialog loading=waiting("Looking for Jellyfin servers…");
            io.execute(()->{
                Map<String,String> servers=Discovery.find();
                handler.post(()->{
                    if(!loading.isShowing()||isDestroyed())return;
                    loading.dismiss();
                    if(!active)return;
                    if(servers.isEmpty()){toast("No servers found. Enter your server address.");login("");return;}
                    servers.put("","Enter address manually");
                    page("Choose a Jellyfin server",servers.values().toArray(new String[0]),i->login(new ArrayList<>(servers.keySet()).get(i)));
                });
            });
        }
    }
    void login(String suggested){
        LinearLayout form=line(true);
        EditText server=input(form,"https://jellyfin.example.org"),user=input(form,"Username"),password=input(form,"Password");
        server.setText(suggested);password.setInputType(129);
        AlertDialog formDialog=new AlertDialog.Builder(this).setTitle("Jellyfin  ·  Use HTTPS for secure sign-in").setView(form)
        .setNegativeButton("Cancel",null).setNeutralButton("Disconnect",(d,n)->{
            prefs.edit().putBoolean("usePlayer",false).remove("server").remove("token").remove("user").apply();clearArt();slides.clear();rows.clear();render();refresh();
        }).setPositiveButton("Connect",null).show();
        formDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String base=server.getText().toString().trim().replaceAll("/+$","");
            String login=user.getText().toString(),pass=password.getText().toString();
            if(!base.startsWith("https://")&&!base.startsWith("http://")){toast("Include https:// or http://");return;}
            Runnable auth=()->{
                formDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                io.execute(()->{
                try{
                    JSONObject result=json(base+"/Users/AuthenticateByName","",new JSONObject().put("Username",login).put("Pw",pass));
                    String token=result.getString("AccessToken"),id=result.getJSONObject("User").getString("Id");
                    handler.post(()->{
                        if(isDestroyed()||!formDialog.isShowing())return;
                        formDialog.dismiss();
                        prefs.edit().putBoolean("usePlayer",false).putString("token",token).putString("user",id).putString("server",base).apply();
                        clearArt();toast("Jellyfin connected");refresh();
                    });
                }catch(Exception e){handler.post(()->{
                    if(!formDialog.isShowing())return;
                    formDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    toast("Check Jellyfin URL and sign-in details");
                });}
                });
            };
            if(base.startsWith("http://"))new AlertDialog.Builder(this).setMessage("HTTP sends your password and session token unencrypted. Continue only on a trusted network.").setPositiveButton("Continue",(x,y)->auth.run()).setNegativeButton("Cancel",null).show();
            else auth.run();
        });
    }
}
