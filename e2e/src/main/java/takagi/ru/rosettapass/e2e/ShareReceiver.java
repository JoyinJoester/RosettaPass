package takagi.ru.rosettapass.e2e;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;

public class ShareReceiver extends Activity {
    public void onCreate(Bundle state) {
        super.onCreate(state);
        String message;
        try {
            Uri uri = getIntent().getParcelableExtra(android.content.Intent.EXTRA_STREAM);
            Files.write(new File(getFilesDir(), "received-uri.txt").toPath(), uri.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try(InputStream in=getContentResolver().openInputStream(uri)) {
                Files.copy(in, new File(getFilesDir(), "received.bin").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            message = "SHARE_READ_OK";
        } catch(Exception e) { message = "SHARE_READ_FAILED: " + e.getClass().getSimpleName(); }
        TextView view = new TextView(this); view.setText(message); setContentView(view);
    }
}
