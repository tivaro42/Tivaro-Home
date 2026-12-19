package tv.tivaro.home;

import android.app.*;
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
    boolean linked;
    boolean usePlayer(){return prefs.getBoolean("usePlayer",false);}
    String media(String key){return usePlayer()?(shared==null?"":shared.getString(key,"")):pref(key);}
    boolean defaultHome(){
        ResolveInfo r=getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
        return r!=null&&r.activityInfo!=null&&getPackageName().equals(r.activityInfo.packageName);
    }
    void chooseHome(){
        if(defaultHome()){toast("Tivaro Home is your default launcher");return;}
        if(Build.VERSION.SDK_INT>=29){
            android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
            if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)){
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
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.rgb(Color.red(shade)+12,Color.green(shade)+14,Color.blue(shade)+17),shade,0xff050609}));
        backdrop=new ImageView(this);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop,new FrameLayout.LayoutParams(dp(760),dp(417),Gravity.RIGHT));
        View fade=new View(this){
            protected void onDraw(Canvas c){
                Paint p=new Paint();
                p.setShader(new RadialGradient(dp(737),dp(125),dp(555),new int[]{0,shade&0x00ffffff,shade},new float[]{0,.23f,1},Shader.TileMode.CLAMP));
                c.drawRect(0,0,getWidth(),getHeight(),p);
                p.setShader(new LinearGradient(0,0,0,dp(540),new int[]{0xb0000000,0,0,shade,Color.rgb(Color.red(shade)/2,Color.green(shade)/2,Color.blue(shade)/2)},new float[]{0,.18f,.38f,.76f,1},Shader.TileMode.CLAMP));
                c.drawRect(0,0,getWidth(),getHeight(),p);
            }
        };
        root.addView(fade);
        LinearLayout page=line(true);page.setGravity(Gravity.TOP);root.addView(page);
        LinearLayout bar=line(false);bar.setPadding(dp(37),dp(8),dp(36),0);
        page.addView(bar,-1,dp(72));
        button(bar,"Search",99,this::search);
        button(bar,"Home",74,()->{drawer=false;render();}).setTextColor(drawer?Color.WHITE:mint);
        button(bar,"Apps",65,()->{drawer=true;query="";render();}).setTextColor(drawer?mint:Color.WHITE);
        bar.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        button(bar,"⚙",48,this::settings).setTextSize(0,dp(23));
        profile=button(bar,initial(),40,this::account);
        interactive(profile,this::account,0xff346775,22);
        TextClock clock=new TextClock(this);clock.setTextSize(0,dp(19));clock.setTextColor(Color.WHITE);
        clock.setPadding(dp(16),0,0,0);bar.addView(clock);
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll,-1,-1);
        body=line(true);body.setGravity(Gravity.TOP);scroll.addView(body);
        if(!drawer){
            LinearLayout h=line(true);h.setPadding(dp(14),0,dp(14),0);
            kicker=label("",11,mint);kicker.setLetterSpacing(.14f);
            title=label("",36,Color.WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
            subtitle=label("",14,0xffd0dce3);
            h.addView(kicker,-1,dp(26));h.addView(title,-1,dp(54));h.addView(subtitle,-1,dp(32));
            hero=h;interactive(h,this::openSlide,0,12);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(443),dp(166));lp.setMargins(dp(34),dp(9),0,dp(15));body.addView(h,lp);
            showSlide();
            favourites(0);
        }
        shelves=line(true);shelves.setGravity(Gravity.TOP);body.addView(shelves,-1,-2);
        drawRows();
        setContentView(root);
    }
    void showSlide(){
        if(drawer)return;
        if(slides.isEmpty()){
            kicker.setText("T I V A R O    /    HOME"); title.setText("Live TV");
            subtitle.setText("▶    Open live channels in Tivaro");
            backdrop.setImageDrawable(null);backdrop.setTag(null);return;
        }
        slide%=slides.size();Item i=slides.get(slide);
        kicker.setText("CONTINUE WATCHING     "+(slide+1)+" / "+slides.size());
        title.setText(i.title);subtitle.setText("▶    "+i.detail+"    ·    "+Math.round(100*i.progress)+"% watched");
        image(backdrop,i,true);
    }
    void openSlide(){if(slides.isEmpty())launch("@live");else open(slides.get(slide));}
    LinearLayout rail(LinearLayout parent,String name){
        TextView heading=label(name,16,0xffeef4f8);
        heading.setTypeface(Typeface.create("sans-serif-medium",0));
        heading.setPadding(dp(48),0,0,0);parent.addView(heading,-1,dp(25));
        HorizontalScrollView sc=new HorizontalScrollView(this){
            protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect){
                Rect padded=new Rect(rect);
                padded.inset(-dp(12),0);
                return super.computeScrollDeltaToGetChildRectOnScreen(padded);
            }
        };
        sc.setClipToPadding(false);sc.setPadding(dp(30),0,dp(30),0);sc.setHorizontalScrollBarEnabled(false);
        LinearLayout l=line(false);l.setPadding(dp(12),dp(5),dp(12),dp(12));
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
        FrameLayout v=tile(rail,133,75,()->{if(id.equals("+"))add();else launch(id);},
            id.equals("@live")?0xff107a70:id.equals("@scores")?0xff444092:0xff273446);
        Drawable banner=apps.containsKey(id)?apps.get(id).activityInfo.loadBanner(getPackageManager()):null;
        if(banner!=null){
            ImageView b=new ImageView(this);b.setImageDrawable(banner);b.setScaleType(ImageView.ScaleType.CENTER_CROP);
            b.setBackground(panel(Color.BLACK,7));b.setClipToOutline(true);
            v.addView(b,new FrameLayout.LayoutParams(dp(129),dp(71),Gravity.CENTER));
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
    void favourites(int focus){
        LinearLayout l=rail(body,"Favourite apps");
        for(String id:pins)if(id.startsWith("@")||apps.containsKey(id))app(l,id,true);
        app(l,"+",true);l.getChildAt(Math.min(focus,l.getChildCount()-1)).requestFocus();
    }
    void persist(){save("pins",String.join(",",pins));}
    void updatePins(int focus){
        persist();body.removeViews(1,2);
        body.removeView(shelves);favourites(focus);body.addView(shelves,-1,-2);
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
    void open(Item item){
        if(item.owner.equals("setup")){launch("@live");return;}
        if(item.owner.equals("sport")){launch("@scores");return;}
        if(item.owner.equals("jelly")){
            start(new Intent(this,Playback.class).putExtra("shared",usePlayer()).putExtra("id",item.action).putExtra("position",item.position));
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
    void image(ImageView target,Item item,boolean large){
        String url=item.image;
        if(url.isEmpty())return;
        String key=url+(large?"#large":"#small");
        if(large&&!key.equals(target.getTag()))target.setImageDrawable(null);
        target.setTag(key);
        Bitmap cached=cache.get(key);
        if(cached!=null){target.setImageBitmap(cached);return;}
        String token=item.owner.equals("jelly")?media("token"):null;
        if(token!=null&&!url.startsWith(media("server")+"/Items/"))return;
        art.execute(()->{
            try{
                Uri uri=Uri.parse(url);
                HttpURLConnection http=null;
                if(url.startsWith("https://")||url.startsWith("http://"))http=connect(url,token);
                else if(!"content".equals(uri.getScheme())&&!"android.resource".equals(uri.getScheme()))return;
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inSampleSize=large?1:token==null?1:4;
                try(InputStream in=http==null?getContentResolver().openInputStream(uri):http.getInputStream()){
                    Bitmap b=BitmapFactory.decodeStream(in,null,opts);
                    if(b==null)return;
                    cache.put(key,b);
                    handler.post(()->{
                        if(key.equals(target.getTag())){
                            target.setAlpha(0f);target.setImageBitmap(b);target.animate().alpha(1).setDuration(450);
                        }
                    });
                }finally{if(http!=null)http.disconnect();}
            }catch(Exception ignored){}
        });
    }
    boolean matches(String s){return s.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));}
    void drawRows(){
        View old=getCurrentFocus();
        String key=old!=null&&old.getTag() instanceof String?(String)old.getTag():null;
        shelves.removeAllViews();
        if(drawer){
            int count=0;LinearLayout l=null;
            for(String id:apps.keySet())if(matches(name(id))){
                if(count%6==0)l=rail(shelves,count==0?"Apps":"");
                app(l,id,false).setTag(id);count++;
            }
        }
        if(!drawer||!query.isEmpty()){
            for(Map.Entry<String,List<Item>> entry:rows.entrySet()){
                if(hidden().contains(entry.getKey()))continue;
                LinearLayout l=null;
                for(Item item:entry.getValue()){
                    if(l!=null&&l.getChildCount()>=32)break;
                    if(drawer&&!matches(item.title+" "+item.detail+" "+Arrays.toString(item.teams)))continue;
                    if(l==null)l=rail(shelves,entry.getKey());
                    FrameLayout box=tile(l,199,111,()->open(item),item.teams==null?0xff202e40:0xff17373e);
                    box.setTag(entry.getKey()+item.action+(item.teams==null?item.title:Arrays.toString(item.teams)));
                    if(!item.image.isEmpty()){
                        ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        img.setBackground(panel(0xff202e40,7));img.setClipToOutline(true);
                        box.addView(img,new FrameLayout.LayoutParams(dp(195),dp(107),Gravity.CENTER));image(img,item,false);
                    }
                    LinearLayout info=line(true);info.setGravity(item.teams==null?Gravity.BOTTOM:Gravity.CENTER_VERTICAL);
                    info.setPadding(dp(11),0,dp(11),dp(9));
                    info.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x11000000,0xee000000}));
                    TextView t=label(item.title,item.teams==null?14:18,Color.WHITE);t.setTypeface(Typeface.DEFAULT_BOLD);
                    if(item.teams!=null){
                        if(!item.followed.isEmpty())info.addView(label(item.followed,11,mint),-1,dp(16));
                        String[] scores=item.score.split(" : ");
                        for(int side=0;side<2;side++){
                            LinearLayout team=line(false);
                            team.addView(label(item.teams[side],14,Color.WHITE),new LinearLayout.LayoutParams(0,dp(22),1));
                            if(scores.length==2)team.addView(label(scores[side],15,mint));
                            info.addView(team);
                        }
                    }else info.addView(t,-1,dp(24));
                    if(!item.detail.isEmpty())info.addView(label(item.detail,12,item.teams==null?0xffdae3ed:mint),-1,dp(19));
                    box.addView(info,new FrameLayout.LayoutParams(dp(195),dp(106),Gravity.CENTER));
                    if(item.progress>0){
                        View progress=new View(this);progress.setBackgroundColor(mint);
                        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp((int)(175*Math.min(1,item.progress))),dp(2),Gravity.BOTTOM);
                        lp.setMargins(dp(12),0,0,dp(6));box.addView(progress,lp);
                    }
                    if(item.teams!=null&&!linked)box.setOnLongClickListener(v->{teams(item.teams);return true;});
                }
            }
        }
        if(shelves.getChildCount()==0){
            LinearLayout l=rail(shelves,drawer?"No matches":"Personalise home");
            button(l,drawer?"Search again":"Connect Jellyfin",158,drawer?this::search:this::jelly);
            if(!drawer)button(l,"Follow leagues",146,this::leagues);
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
            Bundle data=request(this,"home",reuse?"use-session":null);
            Map<String,List<Item>> next=new LinkedHashMap<>(), previews=channels(this);
            List<Item> tv=programmes(data,previews);
            if(tv.isEmpty()&&installed)tv.add(new Item("Live TV","Enable launcher favourites in Tivaro","","live","setup"));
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
            if(data!=null&&wasLinked&&!data.getBoolean("locked"))picked.addAll(previous.getOrDefault(TEAMS,Collections.emptyList()));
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
                shared=data;linked=data!=null;
                slides.clear();slides.addAll(resume);showSlide();
                rows.clear();rows.putAll(next);drawRows();
                if(data!=null){
                    try{
                        JSONArray followed=new JSONArray(data.getString("leagues","[]"));
                        for(int n=0;n<followed.length();n++){
                            JSONObject lg=followed.getJSONObject(n);
                            String id=lg.getString("id"), name=lg.getString("name");
                            sportsRow(version,name,()->games(this,id));
                        }
                    }catch(JSONException ignored){}
                    if(!data.getBoolean("locked"))sportsRow(version,TEAMS,()->games(this,null));
                }else{
                    for(int i=0;i<LEAGUES.length;i++){
                        final int index=i;
                        if(leagues.contains(LEAGUES[i]))sportsRow(version,LEAGUES[i],()->fixtures(index));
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
                results.addAll(load.call());
                if(results.isEmpty()&&!name.equals(TEAMS))results.add(new Item("No fixtures","Check back later","","scores","sport"));
            }catch(Exception e){results.add(new Item("Scores unavailable","Open Tivaro Sports","","scores","sport"));}
            handler.post(()->{
                if(version!=generation||!active)return;
                rows.put(name,results);
                if(!linked){
                    Set<String> favourites=set("teams");
                    List<Item> picked=new ArrayList<>();
                    for(String league:LEAGUES)for(Item game:rows.getOrDefault(league,Collections.emptyList()))
                        if(game.teams!=null&&(favourites.contains(game.teams[0])||favourites.contains(game.teams[1])))picked.add(game);
                    rows.put(TEAMS,picked);
                }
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
        public void run(){refresh();handler.postDelayed(this,60000);}
    };
    protected void onResume(){super.onResume();active=true;promptHome();Updates.daily(this);scan();poll.run();handler.postDelayed(rotate,9000);}
    protected void onPause(){active=false;handler.removeCallbacks(poll);handler.removeCallbacks(rotate);super.onPause();}
    protected void onDestroy(){generation++;io.shutdownNow();art.shutdownNow();super.onDestroy();}
    protected void onNewIntent(Intent i){super.onNewIntent(i);if(Intent.ACTION_MAIN.equals(i.getAction())){drawer=false;render();}}
    public void onBackPressed(){
        if(drawer){drawer=false;render();}
        else if(scroll.getScrollY()>0){scroll.smoothScrollTo(0,0);hero.requestFocus();}
        else if(!isTaskRoot()||!Intent.ACTION_MAIN.equals(getIntent().getAction())||!getIntent().hasCategory(Intent.CATEGORY_HOME))finish();
    }
    interface Choice{void select(int n);}
    void menu(String title,String[] labels,Choice choice){
        new AlertDialog.Builder(this).setTitle(title).setItems(labels,(d,n)->choice.select(n)).show();
    }
    void settings(){
        menu("Tivaro Home",new String[]{"Background colour","Jellyfin","Follow leagues","Favourite teams","Visible rows","Android TV settings","Updates","Default launcher"},n->{
            switch(n){
                case 0:menu("Background colour",new String[]{"Midnight","Forest","Plum","Ember","Graphite"},i->{prefs.edit().putInt("shade",i).apply();render();});break;
                case 1:jelly();break;
                case 2:if(linked)launch("@scores");else leagues();break;
                case 3:if(linked)launch("@scores");else teams(new String[0]);break;
                case 4:multiple("Visible rows","hidden",rows.keySet().toArray(new String[0]),true);break;
                case 5:start(new Intent(Settings.ACTION_SETTINGS));break;
                case 6:Updates.settings(this);break;
                case 7:chooseHome();break;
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
        Set<String> options=new TreeSet<>(set("teams"));
        if(candidates.length==0){
            for(List<Item> list:rows.values())for(Item item:list)if(item.teams!=null)Collections.addAll(options,item.teams);
        }else options=new TreeSet<>(Arrays.asList(candidates));
        if(options.isEmpty()){toast("Follow a league to see teams with fixtures this week");leagues();return;}
        multiple("Favourite teams","teams",options.toArray(new String[0]),false);
    }
    String initial(){return pref("account").isEmpty()?"●":pref("account").substring(0,1).toUpperCase(Locale.ROOT);}
    void account(){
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
        if(code==2&&result==RESULT_OK&&data!=null){save("account",data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME));profile.setText(initial());}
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
            menu("Jellyfin",new String[]{"Use Tivaro session · "+suggested,"Connect manually","Disconnect"},i->{
                if(i==1){login(suggested);return;}
                prefs.edit().putBoolean("usePlayer",i==0).remove("server").remove("user").remove("token").apply();
                cache.evictAll();slides.clear();rows.clear();render();refresh();
            });
        }else if(!pref("server").isEmpty())login(pref("server"));
        else{
            toast("Looking for Jellyfin servers…");
            io.execute(()->{
                Map<String,String> servers=Discovery.find();
                handler.post(()->{
                    if(!active)return;
                    if(servers.isEmpty()){toast("No servers found. Enter your server address.");login("");return;}
                    servers.put("","Enter address manually");
                    menu("Choose a Jellyfin server",servers.values().toArray(new String[0]),i->login(new ArrayList<>(servers.keySet()).get(i)));
                });
            });
        }
    }
    void login(String suggested){
        LinearLayout form=line(true);
        EditText server=input(form,"https://jellyfin.example.org"),user=input(form,"Username"),password=input(form,"Password");
        server.setText(suggested);password.setInputType(129);
        new AlertDialog.Builder(this).setTitle("Jellyfin  ·  Use HTTPS for secure sign-in").setView(form)
        .setNegativeButton("Cancel",null).setNeutralButton("Disconnect",(d,n)->{
            prefs.edit().putBoolean("usePlayer",false).remove("server").remove("token").remove("user").apply();cache.evictAll();slides.clear();rows.clear();render();refresh();
        }).setPositiveButton("Connect",(d,n)->{
            String base=server.getText().toString().trim().replaceAll("/+$","");
            String login=user.getText().toString(),pass=password.getText().toString();
            if(!base.startsWith("https://")&&!base.startsWith("http://")){toast("Include https:// or http://");return;}
            Runnable auth=()->io.execute(()->{
                try{
                    JSONObject result=json(base+"/Users/AuthenticateByName","",new JSONObject().put("Username",login).put("Pw",pass));
                    String token=result.getString("AccessToken"),id=result.getJSONObject("User").getString("Id");
                    handler.post(()->{
                        if(isDestroyed())return;
                        prefs.edit().putBoolean("usePlayer",false).putString("token",token).putString("user",id).putString("server",base).apply();
                        cache.evictAll();toast("Jellyfin connected");refresh();
                    });
                }catch(Exception e){handler.post(()->toast("Check Jellyfin URL and sign-in details"));}
            });
            if(base.startsWith("http://"))new AlertDialog.Builder(this).setMessage("HTTP sends your password and session token unencrypted. Continue only on a trusted network.").setPositiveButton("Continue",(x,y)->auth.run()).setNegativeButton("Cancel",null).show();
            else auth.run();
        }).show();
    }
}
