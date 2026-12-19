package tv.tivaro.home;

import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateTimingTest {
    @Test public void firstRunDailyAndRetry(){
        long start=1700000000000L;
        assertTrue(UpdateTiming.due(start,0,0));
        assertFalse(UpdateTiming.due(start+86399999L,start,0));
        assertTrue(UpdateTiming.due(start+86400000L,start,0));
        assertFalse(UpdateTiming.due(start+899999L,0,start));
        assertTrue(UpdateTiming.due(start+900000L,0,start));
        assertTrue(UpdateTiming.due(start-1,start,0));
    }
}
