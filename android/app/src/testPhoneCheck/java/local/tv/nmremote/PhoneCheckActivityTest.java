package local.tv.nmremote;

import android.content.ClipboardManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w360dp-h740dp-port-xhdpi")
public class PhoneCheckActivityTest {
    public static class Screen extends PhoneCheckActivity {
        @Override PhoneCheck checks(){
            return new PhoneCheck((url,h,t,b)->{
                if(url.equals(PhoneCheck.HOME))throw new Service.Notice("HTTP 404 private");
                if(url.endsWith("main.php"))throw new Service.Unavailable(522);
                throw new java.net.UnknownHostException("private");
            });
        }
    }
    private TextView find(View view,String text){
        if(view instanceof TextView label && text.contentEquals(label.getText()))return label;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            TextView found=find(group.getChildAt(i),text);
            if(found!=null)return found;
        }
        return null;
    }
    @Test public void runAndCopyReport()throws Exception{
        try(var controller=Robolectric.buildActivity(Screen.class).setup()){
            Screen screen=controller.get();
            View root=screen.getWindow().getDecorView();
            TextView copy=find(root,"Copy results");
            assertEquals(View.GONE,copy.getVisibility());
            find(root,"Run checks").performClick();
            for(int i=0;i<100&&copy.getVisibility()!=View.VISIBLE;i++){
                Thread.sleep(10);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
            assertTrue(find(root,"Run again").isEnabled());
            assertEquals(View.VISIBLE,copy.getVisibility());
            copy.performClick();
            String report=screen.getSystemService(ClipboardManager.class)
                .getPrimaryClip().getItemAt(0).getText().toString();
            assertTrue(report.contains("HTTP 404"));
            assertTrue(report.contains("HTTP 522"));
            assertTrue(report.contains("DNS lookup failed"));
            assertFalse(report.contains("private"));
        }
    }
}
