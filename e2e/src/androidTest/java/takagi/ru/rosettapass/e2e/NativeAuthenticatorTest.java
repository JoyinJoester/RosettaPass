package takagi.ru.rosettapass.e2e;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static org.junit.Assert.*;

/** Verifies the actual displayed code after importing the synthetic InteropCorpusTest fixtures. */
@RunWith(AndroidJUnit4.class)
public class NativeAuthenticatorTest {
    private UiDevice device;
    private long idleTimeout;
    @Before public void setup() {
        Assume.assumeTrue("Only run against prepared synthetic app profiles on an isolated emulator",
            "true".equals(InstrumentationRegistry.getArguments().getString("nativeAuth")));
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        idleTimeout = Configurator.getInstance().getWaitForIdleTimeout();
        // Countdown animations never become idle; do not change any production application setting.
        Configurator.getInstance().setWaitForIdleTimeout(0);
    }
    @After public void cleanup() throws Exception {
        if (device != null) {
            device.dumpWindowHierarchy(new java.io.File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "native-last.xml"));
            Configurator.getInstance().setWaitForIdleTimeout(idleTimeout);
        }
    }

    private String code(long timestamp) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("12345678901234567890".getBytes(StandardCharsets.US_ASCII), "HmacSHA256"));
        byte[] digest = mac.doFinal(ByteBuffer.allocate(8).putLong(timestamp / 60).array());
        int offset = digest[digest.length - 1] & 15;
        int value = ByteBuffer.wrap(digest, offset, 4).getInt() & 0x7fffffff;
        return String.format(java.util.Locale.ROOT, "%08d", value % 100000000);
    }
    private void verify(String component, String label) throws Exception {
        device.executeShellCommand("am start -W -n " + component);
        if (component.startsWith("com.twofasapp/")) {
            UiObject2 tokens = device.wait(Until.findObject(By.text("Tokens")), 5000);
            if (tokens != null) tokens.click();
        }
        boolean flutter = component.startsWith("io.ente.auth.independent/");
        if (flutter) {
            UiObject2 tip = device.findObject(By.desc("OK"));
            if (tip != null) tip.click();
        }
        assertTrue("Restored synthetic account", device.wait(Until.hasObject(flutter
            ? By.descContains("synthetic@example.invalid") : By.textContains("synthetic@example.invalid")), 15000));
        long timestamp = Long.parseLong(device.executeShellCommand("date +%s").trim());
        String a = code(timestamp), b = code(timestamp - 2), c = code(timestamp + 2);
        String regex = "(?:" + spaced(a) + "|" + spaced(b) + "|" + spaced(c) + ")";
        BySelector codeSelector = flutter ? By.desc(Pattern.compile(".*synthetic@example\\.invalid.*\\n" + regex, Pattern.DOTALL))
            : By.text(Pattern.compile(regex));
        assertTrue(label + " must calculate the same SHA256 / 8 digit / 60s TOTP", device.wait(Until.hasObject(codeSelector), 5000));
        device.dumpWindowHierarchy(new java.io.File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), label + "-verified.xml"));
    }
    private String spaced(String code) { return String.join("[\\s\\u00a0]*", code.split("")); }
    @Test public void twoFasRestoredTokenComputesExpectedCode() throws Exception { verify("com.twofasapp/.ui.main.StartActivity", "twofas"); }
    @Test public void aegisRestoredTokenComputesExpectedCode() throws Exception { verify("com.beemdevelopment.aegis/.ui.MainActivity", "aegis"); }
    @Test public void enteRestoredTokenComputesExpectedCode() throws Exception { verify("io.ente.auth.independent/.IconDefault", "ente"); }
    @Test public void bitwardenRestoredTokenComputesExpectedCode() throws Exception { verify("com.bitwarden.authenticator/.MainActivity", "bitwarden-auth"); }
}
