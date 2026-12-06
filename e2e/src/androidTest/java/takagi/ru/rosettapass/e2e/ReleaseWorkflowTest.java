package takagi.ru.rosettapass.e2e;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.*;
import org.json.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ReleaseWorkflowTest {
    private UiDevice device;
    private Context context;
    private File documents;
    private static final String APP="takagi.ru.rosettapass";
    private static final String PASSWORD="  synthetic,\"secret\"\r\nline2  ";
    @Before public void setup() throws Exception {
        device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        documents=new File(context.getFilesDir(),"documents"); documents.mkdirs();
        for(File f:documents.listFiles()) f.delete();
        new File(context.getFilesDir(),"received.bin").delete();
        write("edge.csv", "name,url,username,password,note\r\nEdge Login,https://example.invalid, user ,\"" + PASSWORD.replace("\"","\"\"") + "\",\" note\r\nend \"\r\nSecond Login,https://second.invalid,second,p2,n2\r\n");
        write("empty.csv","name,url,username,password,note\n");
        write("broken.csv","name,password\nBad,\"unterminated");
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(new File(documents,"monica.zip")))) {
            entry(zip,"database_export.json","{\"version\":1,\"source\":\"LOCAL\"}");
            entry(zip,"passwords/password_1.json",new JSONObject().put("id",1).put("title","Monica Login").put("username","monica-user").put("password"," monica secret ").put("website","https://monica.invalid").toString());
            entry(zip,"notes/item_2.json",new JSONObject().put("id",2).put("title","Monica Note").put("itemType","NOTE").put("itemData",new JSONObject().put("content","synthetic note").toString()).toString());
        }
        byte[] salt=new byte[32], nonce=new byte[12];
        byte[] key=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
            new javax.crypto.spec.PBEKeySpec("test-master-password".toCharArray(),salt,100000,256)).getEncoded();
        javax.crypto.Cipher cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,new javax.crypto.spec.SecretKeySpec(key,"AES"),new javax.crypto.spec.GCMParameterSpec(128,nonce));
        try(FileOutputStream out=new FileOutputStream(new File(documents,"monica.enc"))) {
            out.write("MONICA_ENC_V1".getBytes(StandardCharsets.US_ASCII)); out.write(salt); out.write(nonce);
            out.write(cipher.doFinal(Files.readAllBytes(new File(documents,"monica.zip").toPath())));
        }
        device.executeShellCommand("am force-stop " + APP);
        device.executeShellCommand("am start -W -f 0x10008000 -n " + APP + "/.MainActivity");
        find("打开备份文件|Open a backup");
    }
    private void write(String name,String text) throws Exception { Files.write(new File(documents,name).toPath(),text.getBytes(StandardCharsets.UTF_8)); }
    private void entry(ZipOutputStream z,String name,String text) throws Exception { z.putNextEntry(new ZipEntry(name)); z.write(text.getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
    private UiObject2 find(String text) throws Exception {
        BySelector selector=By.text(Pattern.compile(text));
        UiObject2 obj=device.wait(Until.findObject(selector),2000);
        if(obj==null && (APP.equals(device.getCurrentPackageName()) || device.getCurrentPackageName().endsWith("documentsui"))) {
            UiScrollable scroll=new UiScrollable(new UiSelector().scrollable(true));
            if(scroll.exists()) {
                scroll.scrollToBeginning(10);
                for(int n=0;n<12 && (obj=device.findObject(selector))==null;n++) { if(!scroll.scrollForward()) break; }
            }
        }
        if(obj==null) obj=device.wait(Until.findObject(selector),5000);
        if(obj==null) { device.dumpWindowHierarchy(new File(context.getFilesDir(),"failure.xml")); fail("UI missing: " + text); }
        return obj;
    }
    private void click(String text) throws Exception {
        for(int attempt=0;attempt<3;attempt++) {
            try { device.waitForIdle(); find(text).click(); device.waitForIdle(); return; }
            catch(StaleObjectException stale) { if(attempt==2) throw stale; }
        }
    }
    private void root() throws Exception {
        device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))),10000);
        device.waitForIdle();
        if(device.hasObject(By.text("edge.csv"))) return;
        UiObject2 nav=device.wait(Until.findObject(By.desc(Pattern.compile("显示根目录|Show roots|打开导航抽屉|Open navigation drawer"))),5000);
        if(nav!=null) nav.click();
        UiObject2 roots=device.wait(Until.findObject(By.res(Pattern.compile(".*:id/roots_list"))),5000);
        assertNotNull("SAF roots drawer",roots);
        UiObject2 item=roots.findObject(By.text("Rosetta E2E")); assertNotNull(item);
        while(!item.isClickable() && item.getParent()!=null) item=item.getParent();
        item.click(); device.waitForIdle();
        find("edge.csv");
    }
    private void pick(String name,boolean append) throws Exception {
        if(!device.hasObject(By.text(Pattern.compile("打开备份文件|Open a backup")))) {
            if(append) click("追加合并|Add / Merge");
            else { find("追加合并|Add / Merge"); device.findObject(By.desc(Pattern.compile("清空内存|Wipe RAM"))).click(); }
        }
        click("打开备份文件|Open a backup");
        root(); click(name);
    }
    private void selected(int count) throws Exception { find("已选 " + count + " / 共 " + count + " 项|"+count+" of "+count+" selected"); }
    private void target(String search,String label) throws Exception {
        UiObject2 change=find("点击切换导出格式|Tap to change the export format");
        if(change==null) { device.dumpWindowHierarchy(new File(context.getFilesDir(),"failure.xml")); fail("target chooser absent"); }
        change.click();
        UiObject2 field=device.wait(Until.findObject(By.clazz("android.widget.EditText")),5000);
        assertNotNull(field); field.setText(search);
        click(label);
    }
    private void encrypt() throws Exception {
        List<UiObject2> fields=device.wait(Until.findObjects(By.clazz("android.widget.EditText")),5000);
        assertEquals(2,fields.size()); fields.get(0).setText("test-master-password"); fields.get(1).setText("test-master-password");
        click("继续|Continue");
    }
    private File save(String name,boolean encrypted) throws Exception {
        click("转换并保存|Convert & Save"); if(encrypted) encrypt();
        device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))),10000);
        if(!device.hasObject(By.text("Rosetta E2E"))) root();
        UiObject2 field=device.wait(Until.findObject(By.res(Pattern.compile(".*:id/title"))),5000);
        if(field==null || !field.getClassName().equals("android.widget.EditText")) field=device.findObject(By.clazz("android.widget.EditText"));
        assertNotNull(field); field.setText(name);
        UiObject2 button=device.findObject(By.res(Pattern.compile(".*:id/button1")));
        if(button!=null) button.click(); else click("保存|SAVE|Save");
        find("转换导出完成|Conversion complete");
        File result=new File(documents,name); assertTrue("Saved through SAF",result.length()>0); return result;
    }
    private String text(File file) throws Exception { return new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8); }
    private void unlock(String password) throws Exception {
        UiObject2 field=device.wait(Until.findObject(By.clazz("android.widget.EditText").enabled(true)),15000); assertNotNull(field); field.setText(password); click("继续|Continue");
        assertTrue("Decrypt completed", device.wait(Until.gone(By.clazz("android.widget.EditText").enabled(false)),60000));
    }
    private void sendFixture(String name) {
        android.net.Uri uri=android.provider.DocumentsContract.buildDocumentUri("takagi.ru.rosettapass.e2e.documents",name);
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND)
            .setComponent(new android.content.ComponentName(APP,APP+".MainActivity"))
            .setType("application/octet-stream").putExtra(android.content.Intent.EXTRA_STREAM,uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(android.content.ClipData.newRawUri(name,uri));
        context.startActivity(intent);
    }
    @After public void restoreRotation() throws Exception { device.unfreezeRotation(); }

    private void clickSetting(String title) throws Exception {
        device.waitForIdle();
        for (UiObject2 label : device.findObjects(By.text(Pattern.compile(title)))) {
            UiObject2 row = label;
            while (row != null && !row.isClickable()) row = row.getParent();
            if (row != null) { row.click(); device.waitForIdle(); return; }
        }
        fail("Clickable setting missing: " + title);
    }

    @Test public void appearanceSurvivesProcessRestart() throws Exception {
        device.findObject(By.desc(Pattern.compile("外观设置|Appearance"))).click();
        click("恢复默认外观|Reset appearance"); click("恢复|Reset");
        clickSetting("主题|外观|Appearance"); click("夜间|Dark"); click("关闭|Close");
        clickSetting("配色方案|颜色方案|Color Scheme");
        find("经典|Classic"); clickSetting("海洋蓝|Ocean [Bb]lue");
        assertNotNull("Ocean applied", device.wait(Until.findObject(By.checkable(true).checked(true)
            .hasDescendant(By.text(Pattern.compile("海洋蓝|Ocean [Bb]lue")))), 5000));
        click("海洋蓝|Ocean [Bb]lue");
        click("鲜艳|鲜明|Vivid"); click("保存|Save");
        device.pressBack(); device.waitForIdle();
        clickSetting("界面缩放|Interface scale");
        UiObject2 slider=device.wait(Until.findObject(By.clazz("android.widget.SeekBar")),5000);
        assertNotNull("Monica DPI slider",slider);
        android.graphics.Rect bounds=slider.getVisibleBounds();
        device.click(bounds.left + bounds.width()*3/4, bounds.centerY());
        device.waitForIdle();
        String savedScale=find("1[012][0-9]%").getText();
        device.pressBack(); device.waitForIdle();
        device.executeShellCommand("am force-stop " + APP);
        device.executeShellCommand("am start -W -f 0x10008000 -n " + APP + "/.MainActivity");
        find("打开备份文件|Open a backup");
        device.findObject(By.desc(Pattern.compile("外观设置|Appearance"))).click();
        clickSetting("界面缩放|Interface scale"); find(Pattern.quote(savedScale));
        device.pressBack(); device.waitForIdle();
        clickSetting("主题|外观|Appearance");
        UiObject2 mode=find("夜间|Dark");
        while(!mode.isChecked() && mode.getParent()!=null) mode=mode.getParent();
        assertTrue("Night mode survived process death",mode.isChecked());
        click("关闭|Close"); clickSetting("配色方案|颜色方案|Color Scheme");
        find("经典|Classic");
        assertNotNull("Ocean palette survived process death", device.wait(Until.findObject(
            By.checkable(true).checked(true).hasDescendant(By.text(Pattern.compile("海洋蓝|Ocean [Bb]lue")))), 5000));
        click("海洋蓝|Ocean [Bb]lue");
        UiObject2 vivid=find("鲜艳|鲜明|Vivid");
        while(!vivid.isChecked() && !vivid.isSelected() && vivid.getParent()!=null) vivid=vivid.getParent();
        assertTrue("Palette adjustment survived process death",vivid.isChecked() || vivid.isSelected());
        click("取消|Cancel"); device.pressBack(); device.waitForIdle();
        click("恢复默认外观|Reset appearance"); click("恢复|Reset");
        find("跟随系统|System");
    }

    @Test public void incomingEncryptedShareAndRecipientRead() throws Exception {
        sendFixture("edge.csv"); selected(2);
        sendFixture("empty.csv"); find("未找到可导入.*|No supported credentials.*"); selected(2);
        sendFixture("broken.csv"); find("CSV contains.*"); selected(2);
        sendFixture("monica.enc"); unlock("wrong"); find(".*密码错误.*");
        unlock("test-master-password"); selected(2);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
        JSONArray items=new JSONObject(text(new File(context.getFilesDir(),"received.bin"))).getJSONArray("items");
        assertEquals(2,items.length()); assertEquals(" monica secret ",items.getJSONObject(0).getJSONObject("login").getString("password"));
    }

    @Test public void googleQrImageImportAndAegisExport() throws Exception {
        File fixture = new File(documents, "otp-migration.png");
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("otp-migration.png")) {
            Files.copy(in, fixture.toPath());
        }
        android.net.Uri uri = android.provider.DocumentsContract.buildDocumentUri("takagi.ru.rosettapass.e2e.documents", fixture.getName());
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND)
            .setComponent(new android.content.ComponentName(APP, APP + ".MainActivity"))
            .setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        share.setClipData(android.content.ClipData.newRawUri("synthetic QR", uri));
        context.startActivity(share);
        find("已识别 3 个账号|Recognized 3 account\\(s\\)");
        click("加入转换列表|Add to conversion list"); selected(3);
        target("Aegis", "Aegis 验证器 JSON|Aegis Authenticator JSON");
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click();
        click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
        JSONArray entries = new JSONObject(text(new File(context.getFilesDir(), "received.bin"))).getJSONObject("db").getJSONArray("entries");
        assertEquals(3, entries.length());
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", entries.getJSONObject(0).getJSONObject("info").getString("secret"));
        assertEquals("alice@example.com", entries.getJSONObject(0).getString("name"));
        assertEquals("测试用户", entries.getJSONObject(1).getString("name"));
        assertEquals("SHA512", entries.getJSONObject(1).getJSONObject("info").getString("algo"));
        assertEquals(8, entries.getJSONObject(1).getJSONObject("info").getInt("digits"));
        assertEquals("hotp", entries.getJSONObject(2).getString("type"));
        assertEquals(123456789L, entries.getJSONObject(2).getJSONObject("info").getLong("counter"));
    }

    @Test public void browserCsvShareConvertAndPreserveFields() throws Exception {
        String[] names = {"via.csv", "firefox.csv", "safari.csv"};
        String[] contents = {
            "name,url,username,password,note\r\nVia synthetic,https://via.example.invalid, user ,\"" + PASSWORD.replace("\"", "\"\"") + "\", via note \r\n",
            "url,username,password,httpRealm,formActionOrigin,guid,timeCreated,timeLastUsed,timePasswordChanged\r\nhttps://firefox.example.invalid, user ,\"" + PASSWORD.replace("\"", "\"\"") + "\",Members,https://firefox.example.invalid/login,{synthetic-guid},1600000000000,1700000000000,1650000000000\r\n",
            "Title,URL,Username,Password,Notes,OTPAuth\r\nSafari synthetic,https://safari.example.invalid, user ,\"" + PASSWORD.replace("\"", "\"\"") + "\", note ,otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example&algorithm=SHA256&digits=8&period=60\r\n"
        };
        for (int n = 0; n < names.length; n++) {
            write(names[n], contents[n]); sendFixture(names[n]); selected(1);
            target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
            UiObject2 shareButton = device.wait(Until.findObject(By.desc(Pattern.compile("分享|Share"))), 5000);
            assertNotNull("Share action after browser conversion", shareButton);
            shareButton.click(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
            JSONObject item = new JSONObject(text(new File(context.getFilesDir(), "received.bin"))).getJSONArray("items").getJSONObject(0);
            assertEquals(PASSWORD, item.getJSONObject("login").getString("password"));
            assertEquals(" user ", item.getJSONObject("login").getString("username"));
            if (n == 0) assertEquals(" via note ", item.getString("notes"));
            if (n == 1) {
                JSONArray fields = item.getJSONArray("fields"); boolean realm = false;
                for (int i = 0; i < fields.length(); i++) if (fields.getJSONObject(i).getString("name").equals("Browser:httpRealm")) {
                    assertEquals("Members", fields.getJSONObject(i).getString("value")); realm = true;
                }
                assertTrue("Firefox realm retained", realm);
            }
            if (n == 2) {
                String otp = item.getJSONObject("login").getString("totp");
                assertTrue(otp.contains("algorithm=SHA256")); assertTrue(otp.contains("digits=8")); assertTrue(otp.contains("period=60"));
                assertEquals(" note ", item.getString("notes"));
            }
            device.pressBack(); device.waitForIdle();
        }
    }

    @Test public void qrCameraPreviewSurvivesBackgroundAndRotation() throws Exception {
        device.executeShellCommand("pm grant " + APP + " android.permission.CAMERA");
        try {
            click("导入验证器二维码|Import authenticator QR codes");
            click("扫描二维码|Scan a QR code");
            find("将验证器二维码完整放入相机预览区域。|Align the authenticator QR code inside the camera preview\\.");
            device.waitForIdle();
            assertFalse("Camera error on open", device.hasObject(By.text(Pattern.compile("相机暂不可用.*|Camera unavailable.*"))));
            device.setOrientationLeft(); device.waitForIdle();
            device.setOrientationNatural(); device.waitForIdle();
            device.pressHome();
            device.executeShellCommand("am start -W -n " + APP + "/.MainActivity");
            find("将验证器二维码完整放入相机预览区域。|Align the authenticator QR code inside the camera preview\\.");
            assertFalse("Camera error on resume", device.hasObject(By.text(Pattern.compile("相机暂不可用.*|Camera unavailable.*"))));
            Files.write(new File(context.getFilesDir(), "qr-camera-state.txt").toPath(),
                device.executeShellCommand("dumpsys media.camera").getBytes(StandardCharsets.UTF_8));
            click("关闭|Close");
            find("选择二维码图片|Choose QR images");
        } finally { device.executeShellCommand("pm revoke " + APP + " android.permission.CAMERA"); }
    }

    @Test public void selectionIncomingShareRotationAndWipe() throws Exception {
        pick("edge.csv",false); selected(2);
        click("查看并勾选|Inspect & Select"); click("全不选|Clear Selection");
        find("已选 0 / 共 2 项|0 of 2 selected");
        UiObject2 search=device.findObject(By.clazz("android.widget.EditText")); search.setText("Second");
        click("Second Login"); find("已选 1 / 共 2 项|1 of 2 selected");
        device.pressBack(); device.waitForIdle();
        sendFixture("empty.csv"); find("未找到可导入.*|No supported credentials.*");
        find("已选 1 / 共 2 项|1 of 2 selected");
        sendFixture("monica.zip"); selected(2);
        click("查看并勾选|Inspect & Select"); find("Monica Login"); assertFalse(device.hasObject(By.text("Second Login"))); device.pressBack();
        click("追加合并|Add / Merge"); click("打开备份文件|Open a backup"); root();
        device.setOrientationLeft(); device.waitForIdle(); click("edge.csv"); selected(4);
        device.setOrientationNatural(); device.waitForIdle(); selected(4);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        click("转换并保存|Convert & Save"); device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))),10000);
        device.setOrientationLeft(); device.waitForIdle(); device.setOrientationNatural(); device.waitForIdle();
        device.pressBack(); selected(4);
        assertEquals(APP,device.getCurrentPackageName());
        find("追加合并|Add / Merge"); device.findObject(By.desc(Pattern.compile("清空内存|Wipe RAM"))).click();
        find("打开备份文件|Open a backup");
    }
    @Test public void realPickerSaveAppendErrorsEncryptionAndShare() throws Exception {
        pick("edge.csv",false); selected(2);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        File json=save("01-bitwarden.json",false);
        JSONArray items=new JSONObject(text(json)).getJSONArray("items");
        assertEquals(2,items.length()); assertEquals(PASSWORD,items.getJSONObject(0).getJSONObject("login").getString("password"));
        assertEquals(" user ",items.getJSONObject(0).getJSONObject("login").getString("username"));
        assertEquals(" note\r\nend ",items.getJSONObject(0).getString("notes"));
        pick("01-bitwarden.json",false); selected(2);
        pick("empty.csv",true); find("未找到可导入.*|No supported credentials.*"); selected(2);
        pick("broken.csv",true); find("CSV contains.*"); selected(2);
        click("追加合并|Add / Merge"); click("打开备份文件|Open a backup"); device.pressBack(); selected(2);
        pick("monica.zip",true); selected(4);
        target("Chrome","Chrome / Edge 浏览器 CSV|Chrome / Edge CSV");
        File csv=save("02-chrome.csv",false); assertTrue(text(csv).contains("Monica Login"));
        find("已将 3 条记录导出.*|Exported 3 items.*");
        target("KeePass","KeePass KDBX4 数据库|KeePass KDBX4");
        File kdbx=save("03-keepass.kdbx",true); assertEquals(3,Files.readAllBytes(kdbx.toPath())[0]);
        pick("03-keepass.kdbx",false); unlock("wrong");
        find("Wrong key used for decryption.*");
        unlock("test-master-password"); selected(4);
        target("Monica","Monica 加密备份|Monica Encrypted Backup");
        File monica=save("04-monica.enc",true); assertTrue(text(monica).startsWith("MONICA_ENC_V1"));
        pick("04-monica.enc",false); unlock("wrong"); find(".*密码错误.*"); unlock("test-master-password"); selected(4);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        click("转换并保存|Convert & Save"); device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))),10000); device.pressBack(); selected(4);
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
        assertEquals(4,new JSONObject(text(new File(context.getFilesDir(),"received.bin"))).getJSONArray("items").length());
    }
}
