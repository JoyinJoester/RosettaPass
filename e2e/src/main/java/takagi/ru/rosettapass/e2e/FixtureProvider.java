package takagi.ru.rosettapass.e2e;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Test-only SAF root, containing synthetic credentials and test outputs only. */
public class FixtureProvider extends DocumentsProvider {
    private File root() { File f = new File(getContext().getFilesDir(), "documents"); f.mkdirs(); return f; }
    private File file(String id) throws FileNotFoundException {
        if (id.equals("root")) return root();
        if (id.contains("/") || id.contains("\\") || id.equals("..")) throw new FileNotFoundException(id);
        return new File(root(), id);
    }
    public boolean onCreate() { return true; }
    public Cursor queryRoots(String[] projection) {
        MatrixCursor c = new MatrixCursor(projection != null ? projection : new String[]{Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES, Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES});
        c.newRow().add(Root.COLUMN_ROOT_ID, "root").add(Root.COLUMN_DOCUMENT_ID, "root")
            .add(Root.COLUMN_TITLE, "Rosetta E2E").add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_LOCAL_ONLY | Root.FLAG_SUPPORTS_IS_CHILD)
            .add(Root.COLUMN_MIME_TYPES, "*/*").add(Root.COLUMN_ICON, android.R.drawable.ic_menu_save).add(Root.COLUMN_AVAILABLE_BYTES, root().getFreeSpace());
        return c;
    }
    private MatrixCursor cursor(String[] p) { return new MatrixCursor(p != null ? p : new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED}); }
    private void add(MatrixCursor c, File f, String id) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, id.equals("root") ? "Rosetta E2E" : f.getName())
            .add(Document.COLUMN_MIME_TYPE, f.isDirectory() ? Document.MIME_TYPE_DIR : mime(f.getName()))
            .add(Document.COLUMN_FLAGS, f.isDirectory() ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE | Document.FLAG_SUPPORTS_DELETE)
            .add(Document.COLUMN_SIZE, f.length()).add(Document.COLUMN_LAST_MODIFIED, f.lastModified());
    }
    private String mime(String name) {
        if(name.endsWith(".png")) return "image/png";
        if(name.endsWith(".zip")) return "application/zip";
        if(name.endsWith(".csv")) return "text/csv";
        if(name.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }
    public Cursor queryDocument(String id, String[] p) throws FileNotFoundException { MatrixCursor c=cursor(p); add(c,file(id),id); return c; }
    public Cursor queryChildDocuments(String id, String[] p, String sort) throws FileNotFoundException {
        MatrixCursor c=cursor(p); File[] files=file(id).listFiles();
        if (files != null) for (File f:files) add(c,f,f.getName()); return c;
    }
    public boolean isChildDocument(String parent, String child) { return parent.equals("root") && !child.equals("root"); }
    public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        if (id.equals("fail-write.json") && mode.contains("w")) throw new FileNotFoundException("Synthetic provider write failure");
        if (mode.equals("r") && (id.equals("slow.csv") || id.equals("disconnect.csv"))) {
            try {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
                new Thread(() -> {
                    try {
                        java.io.OutputStream output = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]);
                        output.write("name,url,username,password\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        if (id.equals("disconnect.csv")) { pipe[1].closeWithError("Synthetic provider disconnected"); return; }
                        for (int i = 0; i < 400; i++) {
                            output.write(("Slow" + i + ",https://example.invalid,slow" + i + ",synthetic\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            output.flush(); Thread.sleep(75);
                        }
                        output.close();
                    } catch (Exception ignored) { try { pipe[1].close(); } catch (IOException ignoredClose) { } }
                }, "synthetic-provider").start();
                return pipe[0];
            } catch (IOException error) { throw new FileNotFoundException("Cannot create test pipe"); }
        }
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode));
    }
    public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
        File f=file(name);
        try { if (!f.exists() && !f.createNewFile()) throw new IOException("create failed"); }
        catch(IOException e) { throw new FileNotFoundException(e.toString()); }
        return name;
    }
    public void deleteDocument(String id) throws FileNotFoundException { if (!file(id).delete()) throw new FileNotFoundException(id); }
}
