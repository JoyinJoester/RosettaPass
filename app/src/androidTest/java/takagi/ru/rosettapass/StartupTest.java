package takagi.ru.rosettapass;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.WindowManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class StartupTest {
    @Test
    public void overlayProtectionPermissionIsGrantedOnAndroid12AndLater() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        );
    }

    @Test
    public void mainActivityLaunchesWithSecureWindow() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        // Exercise the public launcher entry point without depending on app internals.
        Intent intent = new Intent(Intent.ACTION_MAIN)
            .setClassName(context.getPackageName(), context.getPackageName() + ".MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Activity activity = instrumentation.startActivitySync(intent);
        try {
            instrumentation.waitForIdleSync();
            instrumentation.runOnMainSync(() -> {
                assertFalse(activity.isFinishing());
                assertTrue(activity.getWindow().getDecorView().isAttachedToWindow());
                assertTrue((activity.getWindow().getAttributes().flags
                    & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            });
        } finally {
            instrumentation.runOnMainSync(activity::finish);
        }
    }
}
