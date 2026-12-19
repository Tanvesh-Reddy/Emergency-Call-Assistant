package app.emergency;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.widget.*;
import android.view.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35},application=Assistant.class)
public class ScreenTest {
    private TextView find(View v,String name){
        if(v instanceof TextView && ((TextView)v).getText().toString().equals(name))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView match=find(group.getChildAt(i),name);
                if(match!=null)return match;
            }
        }
        return null;
    }
    @Test public void modesAndPages(){
        Main a=Robolectric.buildActivity(Main.class).setup().get();
        assertNotNull(find(a.root,"Protection off"));
        find(a.root,"Sleep").performClick();
        assertEquals(Policy.Mode.SLEEP,a.app.policy().mode);
        find(a.root,"Meeting").performClick();
        assertEquals(7,a.app.policy().full);
        find(a.root,"Study").performClick();
        assertEquals(Policy.Mode.STUDY,a.app.policy().mode);
        a.go(1);
        find(a.root,"+").performClick();
        assertEquals(4,a.app.policy().brief);
        TextView bridge=find(a.root,"Midnight protection");
        assertTrue(a.app.bridge());
        bridge.performClick();
        assertFalse(a.app.bridge());
        a.go(2);
        assertNotNull(find(a.root,"VIP contacts"));
        find(a.root,"Allow unsaved numbers").performClick();
        assertFalse(a.app.policy().unsaved);
        a.go(3);
        assertNotNull(find(a.root,"Clear call history"));
        a.go(0);
        assertNotNull(find(a.root,"Test emergency ring"));
    }
    @Test public void dialpad(){
        Dial a=Robolectric.buildActivity(Dial.class).setup().get();
        find(a.root,"2").performClick();
        find(a.root,"3").performClick();
        assertNotNull(find(a.root,"23"));
        find(a.root,"Delete").performClick();
        assertNull(find(a.root,"23"));
    }
}
