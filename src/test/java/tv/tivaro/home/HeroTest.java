package tv.tivaro.home;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w960dp-h540dp-land-mdpi")
public class HeroTest {
    @Test public void thirdRowPeeksIntoViewport(){
        try(org.robolectric.android.controller.ActivityController<Home> controller=Robolectric.buildActivity(Home.class).create().start()){
            Home h=controller.get();
            for(String name:new String[]{"Second","Third"})
                h.rows.put(name,Collections.singletonList(new Feeds.Item(name,"","","","setup")));
            h.drawRows();
            h.root.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY));
            h.root.layout(0,0,960,540);
            View card=h.root.findViewWithTag("ThirdThird");
            Rect bounds=new Rect();
            card.getDrawingRect(bounds);
            h.root.offsetDescendantRectToMyCoords(card,bounds);
            assertTrue(bounds.toString(),bounds.top<=520&&bounds.bottom>540);
        }
    }
    @Test public void waitingLogoNeverFlashesTextAndStaleResultIsIgnored(){
        try(org.robolectric.android.controller.ActivityController<Home> controller=Robolectric.buildActivity(Home.class).create().start()){
            Home h=controller.get();
            Bitmap art=Bitmap.createBitmap(10,10,Bitmap.Config.ARGB_8888);
            art.setPixel(5,4,0xffffffff);
            assertEquals(1,Home.trimLogo(art).getWidth());
            Feeds.Item film=new Feeds.Item("Film","","","","jelly");
            film.logo="/Items/film/Images/Logo";
            String key=film.logo+"#logo";
            h.pendingHero.add(key);
            h.slides.add(film);
            h.showSlide();
            assertEquals(View.INVISIBLE,h.title.getVisibility());
            h.displayHero(key,true,art);
            assertEquals(View.VISIBLE,h.titleArt.getVisibility());
            h.slides.clear();
            h.showSlide();
            h.displayHero(key,true,art);
            assertEquals(View.VISIBLE,h.title.getVisibility());
            assertEquals(View.GONE,h.titleArt.getVisibility());
        }
    }
}
