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
    @Rule public org.junit.rules.TestName testName = new org.junit.rules.TestName();
    @Rule public org.junit.rules.TestWatcher failureEvidence = new org.junit.rules.TestWatcher() {
        @Override protected void failed(Throwable error, org.junit.runner.Description description) {
            if (device != null && context != null) {
                try { device.dumpWindowHierarchy(new File(context.getFilesDir(), "failure-" + description.getMethodName() + ".xml")); }
                catch (IOException ignored) { /* Keep the original assertion failure. */ }
            }
        }
    };
    private UiDevice device;
    private Context context;
    private File documents;
    private static final String APP="takagi.ru.rosettapass";
    private static final String PASSWORD="  synthetic,\"secret\"\r\nline2  ";
    @Before public void setup() throws Exception {
        device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        device.setOrientationNatural();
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
        device.wait(Until.hasObject(By.text(Pattern.compile("打开备份文件|Open a backup"))), 20000);
        find("打开备份文件|Open a backup");
        // A cold start preserves unexpired shares. Clear prior synthetic runs through the real UI
        // so repeated acceptance runs do not fill the production limit of sixteen share files.
        sendFixture("edge.csv"); selected(2);
        click("清空内存|Wipe RAM"); find("打开备份文件|Open a backup");
    }
    private void write(String name,String text) throws Exception { Files.write(new File(documents,name).toPath(),text.getBytes(StandardCharsets.UTF_8)); }
    private void entry(ZipOutputStream z,String name,String text) throws Exception { z.putNextEntry(new ZipEntry(name)); z.write(text.getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
    private UiObject2 findTextOrDescription(Pattern pattern) {
        // Prefer app controls to same-named system navigation buttons (for example Back).
        UiObject2 match=visibleMatch(device.findObject(By.text(pattern).pkg(APP)));
        if (match == null) match=visibleMatch(device.findObject(By.desc(pattern).pkg(APP)));
        if (APP.equals(device.getCurrentPackageName())) return match;
        if (match == null) match=visibleMatch(device.findObject(By.text(pattern)));
        return match != null ? match : visibleMatch(device.findObject(By.desc(pattern)));
    }
    private UiObject2 visibleMatch(UiObject2 match) {
        // A sliver of a clipped label can exist in the accessibility tree without being tappable.
        if(match == null) return null;
        try { return match.getVisibleBounds().height() >= 8 * context.getResources().getDisplayMetrics().density ? match : null; }
        catch(StaleObjectException movingContent) { return null; }
    }
    private UiObject2 verticalScrollContainer() {
        // New screens also contain horizontal filter strips; scroll the tall content pane.
        UiObject2 best=null;
        for (UiObject2 candidate : device.findObjects(By.scrollable(true))) {
            if(best == null || candidate.getVisibleBounds().height() > best.getVisibleBounds().height()) best=candidate;
        }
        if(best != null) best.setGestureMargin((int)(24 * context.getResources().getDisplayMetrics().density));
        return best;
    }
    private String visibleContent(UiObject2 container) {
        StringBuilder value=new StringBuilder();
        try {
            for(UiObject2 child:container.findObjects(By.clazz(Pattern.compile(".*")))) {
                android.graphics.Rect bounds=child.getVisibleBounds();
                if(!bounds.isEmpty()) value.append(child.getText()).append(child.getContentDescription()).append(bounds);
            }
        } catch(StaleObjectException movingContent) {
            // A replaced node means the viewport changed while the snapshot was being read.
            return "moving:" + android.os.SystemClock.uptimeMillis();
        }
        return value.toString();
    }
    private boolean scrollContent(UiObject2 container, Direction direction) {
        // Compose on MuMu may move without emitting TYPE_VIEW_SCROLLED. Check the visible
        // content after a slow swipe instead of treating a missing event as the list end.
        String before=visibleContent(container);
        for(int attempt=0;attempt<2;attempt++) {
            android.graphics.Rect bounds=container.getVisibleBounds();
            int inset=Math.max(24, bounds.height()/6);
            int start=direction==Direction.UP ? bounds.top+inset : bounds.bottom-inset;
            int end=direction==Direction.UP ? bounds.bottom-inset : bounds.top+inset;
            device.swipe(bounds.centerX(),start,bounds.centerX(),end,100);
            // UiAutomator's idle signal can precede the end of Compose's inertial scroll.
            android.os.SystemClock.sleep(400);
            device.waitForIdle();
            container=verticalScrollContainer();
            if(container==null) return false;
            if(!before.equals(visibleContent(container))) return true;
        }
        return false;
    }
    private UiObject2 find(String text) throws Exception {
        Pattern pattern=Pattern.compile(text);
        BySelector selector=APP.equals(device.getCurrentPackageName()) ? By.text(pattern).pkg(APP) : By.text(pattern);
        UiObject2 obj=visibleMatch(device.wait(Until.findObject(selector),2000));
        if(obj==null) obj=findTextOrDescription(pattern);
        if (obj == null && text.equals("Rosetta E2E Receiver")) {
            // A fresh Android sharesheet may initially show only its first row of apps.
            UiObject2 drag = device.findObject(By.res("android:id/drag"));
            if (drag != null) {
                android.graphics.Rect bounds = drag.getVisibleBounds();
                device.swipe(bounds.centerX(), bounds.centerY(), bounds.centerX(), device.getDisplayHeight() / 5, 30);
                obj = device.wait(Until.findObject(selector), 3000);
            }
        }
        String currentPackage = device.getCurrentPackageName();
        if(obj==null && currentPackage != null && (APP.equals(currentPackage) || currentPackage.endsWith("documentsui"))) {
            UiObject2 scroll = verticalScrollContainer();
            if (scroll != null) {
                for (int n = 0; n < 20; n++) {
                    obj=findTextOrDescription(pattern);
                    if(obj != null) return obj;
                    scroll = verticalScrollContainer();
                    if (scroll == null || !scrollContent(scroll, Direction.UP)) break;
                }
                for (int n = 0; n < 24 && (obj = findTextOrDescription(pattern)) == null; n++) {
                    scroll = verticalScrollContainer();
                    if (scroll == null || !scrollContent(scroll, Direction.DOWN)) break;
                }
            }
        }
        if(obj==null) obj=visibleMatch(device.wait(Until.findObject(selector),5000));
        if(obj==null) obj=findTextOrDescription(pattern);
        if(obj==null) {
            device.dumpWindowHierarchy(new File(context.getFilesDir(),"failure.xml"));
            device.dumpWindowHierarchy(new File(context.getFilesDir(),"failure-" + testName.getMethodName() + ".xml"));
            fail("UI missing: " + text);
        }
        return obj;
    }
    private void click(String text) throws Exception {
        for(int attempt=0;attempt<3;attempt++) {
            try {
                device.waitForIdle();
                if(text.equals("保存到下载目录|Save to Downloads") && findTextOrDescription(Pattern.compile(text))==null) {
                    click("更多导出方式|More export options");
                }
                UiObject2 target = find(text);
                if (APP.equals(target.getApplicationPackage())) {
                    UiObject2 row=target;
                    while(!row.isClickable() && !row.isScrollable() && row.getParent()!=null) row=row.getParent();
                    // Use the control's centre, but never climb into the entire scroll pane.
                    if(row.isClickable() && row.getVisibleBounds().height()<device.getDisplayHeight()/2) target=row;
                } else {
                    while (!target.isClickable() && target.getParent() != null) target = target.getParent();
                }
                target.click();
                device.waitForIdle();
                if(text.equals("Rosetta E2E Receiver") && !device.wait(Until.hasObject(By.pkg("takagi.ru.rosettapass.e2e")),3000)) {
                    if(attempt < 2) continue;
                }
                if(text.equals("清空内存|Wipe RAM")) confirmWipe();
                if(text.equals("转换并保存|Convert & Save")) reviewExport();
                return;
            }
            catch(StaleObjectException stale) { if(attempt==2) throw stale; }
        }
    }
    private void reviewExport() throws Exception { click("确认并继续|Confirm and continue"); }
    private void confirmWipe() throws Exception {
        UiObject2 confirm = device.wait(Until.findObject(By.text(Pattern.compile("确认清空|Clear data"))), 1500);
        if(confirm != null) { confirm.click(); device.waitForIdle(); }
    }
    private void root() throws Exception {
        device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))),10000);
        device.waitForIdle();
        if(device.hasObject(By.text(Pattern.compile("edge.csv|interop-keepass.kdbx")))) return;
        UiObject2 shortcut = device.findObject(By.text("Rosetta E2E"));
        if(shortcut != null) { shortcut.click(); find("edge.csv|interop-keepass.kdbx"); return; }
        BySelector rootsSelector=By.res(Pattern.compile(".*:id/roots_list"));
        UiObject2 roots=device.findObject(rootsSelector);
        if(roots==null) {
            UiObject2 nav=device.wait(Until.findObject(By.desc(Pattern.compile("显示根目录|顯示根目錄|Show roots|打开导航抽屉|Open navigation drawer"))),5000);
            if(nav!=null) nav.click();
            roots=device.wait(Until.findObject(rootsSelector),5000);
        }
        assertNotNull("SAF roots drawer",roots);
        UiObject2 item=roots.findObject(By.text("Rosetta E2E")); assertNotNull(item);
        while(!item.isClickable() && item.getParent()!=null) item=item.getParent();
        item.click(); device.waitForIdle();
        find("edge.csv|interop-keepass.kdbx");
    }
    private void pick(String name,boolean append) throws Exception {
        if(!device.hasObject(By.text(Pattern.compile("打开备份文件|Open a backup")))) {
            if(append) click("追加合并|Add / Merge");
            else { find("追加合并|Add / Merge"); click("清空内存|Wipe RAM"); }
        }
        click("打开备份文件|Open a backup");
        root(); click(name);
    }
    private void selected(int count) throws Exception { find("已选 " + count + " / 共 " + count + " 项|"+count+" of "+count+" selected"); }
    private File shareOutput() throws Exception {
        UiObject2 action = device.wait(Until.findObject(By.desc(Pattern.compile("分享|Share"))), 10000);
        assertNotNull("Share action ready", action);
        action.click(); reviewExport(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
        return new File(context.getFilesDir(), "received.bin");
    }
    private void target(String search,String label) throws Exception {
        UiObject2 change=find("点击切换导出格式|Tap to change the export format");
        if(change==null) { device.dumpWindowHierarchy(new File(context.getFilesDir(),"failure.xml")); fail("target chooser absent"); }
        change.click();
        UiObject2 field=device.wait(Until.findObject(By.clazz("android.widget.EditText")),5000);
        assertNotNull(field); field.setText(search);
        for(int attempt=0;attempt<3;attempt++) {
            click(label);
            if(device.wait(Until.gone(By.text(Pattern.compile("选择导出格式|Choose an export format"))),1500)) return;
        }
        fail("Destination format selection did not close the chooser: " + label);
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
    private void sendFixture(String name) throws Exception {
        android.net.Uri uri=android.provider.DocumentsContract.buildDocumentUri("takagi.ru.rosettapass.e2e.documents",name);
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND)
            .setComponent(new android.content.ComponentName(APP,APP+".MainActivity"))
            .setType("application/octet-stream").putExtra(android.content.Intent.EXTRA_STREAM,uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(android.content.ClipData.newRawUri(name,uri));
        context.startActivity(intent);
        UiObject2 replace = device.wait(Until.findObject(By.text(Pattern.compile("替换|Replace"))), 1500);
        if(replace != null) { replace.click(); device.waitForIdle(); }
    }
    @After public void restoreRotation() throws Exception {
        if (device != null) { device.setOrientationNatural(); device.unfreezeRotation(); }
    }


    private java.util.Set<String> downloadNames() throws Exception {
        java.util.Set<String> ids=new java.util.HashSet<>();
        String rows=device.executeShellCommand("content query --uri content://media/external/downloads --projection _id:_display_name:relative_path:is_pending");
        java.util.regex.Matcher matcher=Pattern.compile("_id=([0-9]+), _display_name=[^\\r\\n]+, relative_path=Download/RosettaPass/, is_pending=0").matcher(rows);
        while(matcher.find()) ids.add(matcher.group(1));
        return ids;
    }
    private String newDownload(java.util.Set<String> before) throws Exception {
        java.util.Set<String> after;
        long deadline=android.os.SystemClock.elapsedRealtime()+10000;
        do {
            after=downloadNames(); after.removeAll(before);
            if(!after.isEmpty()) break;
            android.os.SystemClock.sleep(200);
        } while(android.os.SystemClock.elapsedRealtime()<deadline);
        assertEquals("Exactly one new published download",1,after.size());
        return after.iterator().next();
    }
    @Test public void downloadsAndAnonymousReportThroughReleaseUi() throws Exception {
        sendFixture("edge.csv"); selected(2); target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        java.util.Set<String> before=downloadNames();
        click("保存到下载目录|Save to Downloads"); reviewExport(); find("转换导出完成|Conversion complete");
        String name=newDownload(before);
        try {
            String data=device.executeShellCommand("content read --uri content://media/external/downloads/"+name);
            assertEquals(PASSWORD,new JSONObject(data).getJSONArray("items").getJSONObject(0).getJSONObject("login").getString("password"));
            before=downloadNames(); click("导出匿名报告|Export anonymous report");
            // Published MediaStore output is durable evidence; the Snackbar can already have expired.
            String reportName=newDownload(before);
            try {
                String report=device.executeShellCommand("content read --uri content://media/external/downloads/"+reportName);
                JSONObject json=new JSONObject(report);
                assertTrue(json.getBoolean("generatedOutputVerified"));
                assertEquals(2,json.getInt("selectedRecords"));
                assertFalse(report.contains("Edge Login")); assertFalse(report.contains("synthetic"));
                assertFalse(json.getBoolean("destinationRestoreVerified"));
            } finally { device.executeShellCommand("content delete --uri content://media/external/downloads/"+reportName); }
        } finally { device.executeShellCommand("content delete --uri content://media/external/downloads/"+name); }
    }
    @Test public void editorUndoWizardAndOtpWorkspaceThroughReleaseUi() throws Exception {
        sendFixture("edge.csv"); selected(2);
        click("迁移向导|Migration guide"); click("下一步|Next"); click("上一步|Back"); click("取消|Cancel"); selected(2);
        click("查看并勾选|Inspect & Select");
        click("编辑|Edit");
        List<UiObject2> fields=device.wait(Until.findObjects(By.clazz("android.widget.EditText")),5000);
        assertTrue(fields.size()>=3); fields.get(0).setText("Edited synthetic"); fields.get(2).setText(" changed password ");
        click("保存修改|Save changes"); find("Edited synthetic");
        click("撤销上次修改|Undo last change"); find("Edge Login");
        device.pressBack(); target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        File out=shareOutput(); assertEquals(PASSWORD,new JSONObject(text(out)).getJSONArray("items").getJSONObject(0).getJSONObject("login").getString("password"));
        device.pressBack(); selected(2); click("清空内存|Wipe RAM");
        write("workspace.txt","otpauth://totp/First:a?secret=JBSWY3DPEHPK3PXP&issuer=First\notpauth://totp/Second:b?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=Second\n");
        sendFixture("workspace.txt"); selected(2); click("验证器迁移与核验|Authenticator migration and verification");
        assertFalse(device.hasObject(By.desc(Pattern.compile("验证器迁移二维码|Authenticator transfer QR"))));
        click("显示二维码与验证码|Show QR and code");
        assertTrue(device.wait(Until.hasObject(By.desc(Pattern.compile("验证器迁移二维码|Authenticator transfer QR"))),5000));
        find("[0-9]{6}"); click("下一个|Next");
        assertTrue("Account switch hides the previous QR", device.wait(Until.gone(By.desc(Pattern.compile("验证器迁移二维码|Authenticator transfer QR"))),1000));
        find("2 / 2.*"); click("关闭|Close"); selected(2);
    }
    @Test public void customCsvMappingTemplateThroughReleaseUi() throws Exception {
        write("mapping.csv","title;user;secret\nMapped; user ;\" pass,\"\"q\"\" \"\n");
        click("自定义 CSV 映射导入|Import with CSV mapping"); root(); click("mapping.csv");
        click("分隔符: ,|Delimiter: ,"); click(";");
        click("1 · title: 忽略|1 · title: IGNORE"); click("标题|TITLE");
        click("2 · user: 忽略|2 · user: IGNORE"); click("账号|USERNAME");
        click("3 · secret: 忽略|3 · secret: IGNORE"); click("密码|PASSWORD");
        find("模板名称.*|Template name.*");
        UiObject2 template=device.findObject(By.clazz("android.widget.EditText")); assertNotNull(template); template.setText("synthetic-template");
        click("保存映射模板|Save mapping template");
        click("3 · secret: 密码|3 · secret: PASSWORD"); click("忽略|IGNORE");
        find("删除|Delete");
        UiObject2 savedTemplate=device.wait(Until.findObject(By.text("synthetic-template").clazz("android.widget.TextView")),5000);
        assertNotNull("Saved mapping template",savedTemplate); savedTemplate.click();
        find("3 · secret: 密码|3 · secret: PASSWORD");
        click("导入映射结果|Import mapped records"); selected(1);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        JSONObject login=new JSONObject(text(shareOutput())).getJSONArray("items").getJSONObject(0).getJSONObject("login");
        assertEquals(" user ",login.getString("username")); assertEquals(" pass,\"q\" ",login.getString("password"));
    }
    @Test public void selectiveMergeKeepsUncheckedFieldsThroughReleaseUi() throws Exception {
        sendFixture("edge.csv"); selected(2);
        write("merge-field.csv","name,url,username,password,note\nIncoming title,https://example.invalid, user , new secret ,incoming note\n");
        android.net.Uri uri=android.provider.DocumentsContract.buildDocumentUri("takagi.ru.rosettapass.e2e.documents","merge-field.csv");
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND)
            .setComponent(new android.content.ComponentName(APP,APP+".MainActivity"))
            .setType("application/octet-stream").putExtra(android.content.Intent.EXTRA_STREAM,uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(android.content.ClipData.newRawUri("fixture",uri)); context.startActivity(intent);
        click("追加|Add"); click("选择字段合并|Merge fields");
        click("密码|Password");
        device.waitForIdle();
        UiObject2 passwordChoice=find("密码|Password");
        while(passwordChoice != null && !passwordChoice.isCheckable()) passwordChoice=passwordChoice.getParent();
        assertNotNull("Password field checkbox",passwordChoice);
        assertTrue("Password is selected for replacement", passwordChoice.isChecked());
        click("确认导入.*|Confirm import.*"); selected(2);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        JSONArray records=new JSONObject(text(shareOutput())).getJSONArray("items");
        JSONObject first=records.getJSONObject(0);
        assertEquals("Edge Login",first.getString("name"));
        assertEquals(" note\r\nend ",first.getString("notes"));
        assertEquals(" new secret ",first.getJSONObject("login").getString("password"));
        assertEquals("p2",records.getJSONObject(1).getJSONObject("login").getString("password"));
    }

    @Test public void workflowSettingsAndLanguageSurviveRestart() throws Exception {
        try {
            click("设置|Settings");
            click("应用语言|App language"); click("English");
            settingValue("App language", "English");
            click("Share file lifetime"); click("5 min");
            click("Clear stale task on return"); click("1 min");
            device.executeShellCommand("am force-stop " + APP);
            device.executeShellCommand("am start -W -n " + APP + "/.MainActivity");
            click("Settings"); settingValue("App language", "English");
            settingValue("Share file lifetime", "5 min"); settingValue("Clear stale task on return", "1 min");
            click("App language"); click("简体中文");
            settingValue("应用语言", "简体中文"); settingValue("分享文件有效期", "5 min");
        } finally {
            if (findTextOrDescription(Pattern.compile("应用语言|App language")) == null) {
                UiObject2 settingsTab = findTextOrDescription(Pattern.compile("设置|Settings"));
                if (settingsTab != null) { settingsTab.click(); device.waitForIdle(); }
            }
            click("应用语言|App language"); click("跟随系统|System");
            click("分享文件有效期|Share file lifetime"); click("60 min");
            click("返回时清理过期任务|Clear stale task on return"); click("关闭|Off");
        }
    }

    @Test public void backgroundLockUsesActualAndroidCredentialPrompt() throws Exception {
        Assume.assumeTrue("Explicitly enable only on a disposable acceptance device",
            "true".equals(InstrumentationRegistry.getArguments().getString("testDevicePin")));
        Assume.assumeFalse("Only configure a PIN on an otherwise unsecured acceptance device",
            context.getSystemService(android.app.KeyguardManager.class).isDeviceSecure());
        boolean enabled=false;
        device.executeShellCommand("locksettings set-pin 246810");
        try {
            assertTrue("Test device PIN configured",context.getSystemService(android.app.KeyguardManager.class).isDeviceSecure());
            sendFixture("edge.csv"); selected(2); click("设置|Settings"); click("后台锁定|Lock on background");
            enabled=true;
            assertTrue("Background lock enabled",device.wait(Until.hasObject(By.checkable(true).checked(true)),5000));
            device.pressHome();
            assertTrue("App fully leaves the foreground",device.wait(Until.gone(By.pkg(APP)),5000));
            device.waitForIdle();
            device.executeShellCommand("am start -W -n " + APP + "/.MainActivity");
            find("任务已锁定|Session locked"); click("解锁|Unlock");
            UiObject2 pin=device.wait(Until.findObject(By.clazz("android.widget.EditText")),10000);
            assertNotNull("Android credential prompt",pin); pin.click(); pin.setText("246810"); device.pressEnter();
            assertTrue("Session unlocks only after device authentication",device.wait(Until.gone(By.text(Pattern.compile("任务已锁定|Session locked"))),10000));
            click("设置|Settings");
            find("后台锁定|Lock on background"); click("后台锁定|Lock on background");
            enabled=false;
            device.pressBack(); selected(2);
        } finally {
            device.executeShellCommand("locksettings clear --old 246810");
            // Recover via the real app UI if authentication failed; never edit app preferences from shell.
            device.executeShellCommand("am force-stop " + APP);
            device.executeShellCommand("am start -W -n " + APP + "/.MainActivity");
            if(enabled) { click("设置|Settings"); click("后台锁定|Lock on background"); }
        }
    }
    @Test public void cancelSlowReadAndProviderFailuresKeepExistingCredentials() throws Exception {
        sendFixture("edge.csv"); selected(2);
        write("slow.csv", "synthetic slow source");
        sendFixture("slow.csv");
        find("正在读取文件|Reading file");
        device.setOrientationLeft();
        click("取消操作|Cancel operation");
        assertTrue("Cancellation finishes", device.wait(Until.gone(By.text(Pattern.compile("正在取消|Cancelling"))), 15000));
        device.setOrientationNatural(); selected(2);
        write("disconnect.csv", "synthetic disconnected source");
        sendFixture("disconnect.csv"); find(".*Synthetic provider disconnected.*"); selected(2);
        target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        click("转换并保存|Convert & Save"); root();
        UiObject2 field=device.wait(Until.findObject(By.res(Pattern.compile(".*:id/title"))),5000);
        if (field == null || !field.getClassName().equals("android.widget.EditText")) field=device.findObject(By.clazz("android.widget.EditText"));
        assertNotNull(field); field.setText("fail-write.json");
        device.findObject(By.res(Pattern.compile(".*:id/button1"))).click();
        find(".*保存未完成.*|.*Save failed.*"); selected(2);
        File recovered = save("recovered.json", false);
        JSONArray items = new JSONObject(text(recovered)).getJSONArray("items");
        assertEquals(2, items.length()); assertEquals(PASSWORD, items.getJSONObject(0).getJSONObject("login").getString("password"));
    }

    @Test public void repeatedSharesRemainReadableUntilExplicitWipe() throws Exception {
        sendFixture("edge.csv"); selected(2);
        target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        shareOutput();
        android.net.Uri first = android.net.Uri.parse(text(new File(context.getFilesDir(), "received-uri.txt")));
        // Keep the receiver alive: finishing its Activity legitimately revokes Android's temporary grant.
        device.executeShellCommand("am start -W -f 0x00020000 -n " + APP + "/.MainActivity"); selected(2);
        shareOutput();
        android.net.Uri second = android.net.Uri.parse(text(new File(context.getFilesDir(), "received-uri.txt")));
        assertNotEquals(first, second);
        try (InputStream input = context.getContentResolver().openInputStream(first)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            assertEquals(PASSWORD, new JSONObject(output.toString("UTF-8")).getJSONArray("items").getJSONObject(0).getJSONObject("login").getString("password"));
        }
        device.executeShellCommand("am start -W -f 0x00020000 -n " + APP + "/.MainActivity"); selected(2);
        click("清空内存|Wipe RAM"); find("打开备份文件|Open a backup");
        for (android.net.Uri uri : new android.net.Uri[]{first, second}) {
            try (InputStream ignored = context.getContentResolver().openInputStream(uri)) { fail("Wiped share must not open"); }
            catch (FileNotFoundException expected) { }
        }
    }

    @Test public void tenThousandCredentialsImportReviewAndExport() throws Exception {
        verifyTenThousandCredentials(false);
    }

    @Test public void tenThousandCredentialsImportAndShare() throws Exception {
        verifyTenThousandCredentials(true);
    }

    private void verifyTenThousandCredentials(boolean share) throws Exception {
        StringBuilder csv = new StringBuilder("name,url,username,password,note\n");
        for (int i = 0; i < 10000; i++) csv.append("Synthetic ").append(i).append(",https://example.invalid,user").append(i).append(", password-").append(i).append(" ,note\n");
        write("large.csv", csv.toString());
        long started = android.os.SystemClock.elapsedRealtime();
        sendFixture("large.csv");
        assertTrue("10k import ready", device.wait(Until.hasObject(By.text(Pattern.compile("已准备好转换 10000 项|Ready to convert 10000 items"))), 60000));
        selected(10000);
        long imported = android.os.SystemClock.elapsedRealtime();
        target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        File output = share ? shareOutput() : save("large-output.json", false);
        long exported = android.os.SystemClock.elapsedRealtime();
        JSONArray items = new JSONObject(text(output)).getJSONArray("items");
        assertEquals(10000, items.length());
        for (int i : new int[]{0, 1234, 9999}) assertEquals(" password-"+i+" ", items.getJSONObject(i).getJSONObject("login").getString("password"));
        write("performance.json", new JSONObject().put("records",10000).put("importUiMs",imported-started)
            .put("exportUiMs",exported-imported).put("outputBytes",output.length()).toString());
    }

    @Test public void expandedNativeBackupsImportAndConvertThroughReleaseUi() throws Exception {
        verifyNativeBackups(false);
    }

    @Test public void expandedNativeBackupsImportAndShare() throws Exception {
        verifyNativeBackups(true);
    }

    private void verifyNativeBackups(boolean share) throws Exception {
        String[] fixtures = {"proton.json", "proton.zip", "lastpass.csv", "nordpass.csv", "dashlane.zip",
            "twofas.2fas", "twofas-encrypted.2fas", "ente.txt", "ente-encrypted.json"};
        for (String name : fixtures) {
            try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)) {
                Files.copy(input, new File(documents, name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            // Force-stop removes the prior conversion from RAM, avoiding duplicate-review interference.
            device.executeShellCommand("am force-stop " + APP);
            device.executeShellCommand("am start -W -n " + APP + "/.MainActivity");
            find("打开备份文件|Open a backup");
            sendFixture(name);
            if (name.contains("encrypted")) {
                unlock("wrong"); find(".*密码错误.*|.*Incorrect.*"); unlock("test-master-password");
            }
            selected(1);
            target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
            File output = share ? shareOutput() : save("converted-" + name + ".json", false);
            JSONArray items = new JSONObject(text(output)).getJSONArray("items");
            assertEquals(name, 1, items.length());
            JSONObject login = items.getJSONObject(0).getJSONObject("login");
            if (name.startsWith("ente") || name.startsWith("twofas")) {
                assertTrue(name, login.getString("totp").contains("algorithm=SHA256"));
                assertTrue(name, login.getString("totp").contains("period=60"));
                assertTrue(name, login.getString("totp").contains("digits=8"));
                assertTrue(name, login.getString("totp").contains("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"));
            } else {
                assertEquals(name, PASSWORD, login.getString("password"));
                assertEquals(name, " user ", login.getString("username"));
            }
        }
    }

    private void clickSetting(String title) throws Exception {
        find(title);
        for (UiObject2 label : device.findObjects(By.text(Pattern.compile(title)).pkg(APP))) {
            UiObject2 row=label;
            while(row != null && !row.isClickable() && !row.isScrollable()) row=row.getParent();
            if(row != null && row.isClickable() && row.getVisibleBounds().height() < device.getDisplayHeight()/2) {
                row.click(); device.waitForIdle(); return;
            }
        }
        fail("Clickable setting missing: " + title);
    }

    private void settingValue(String title, String expected) throws Exception {
        UiObject2 row=find(title);
        while(row != null && !row.isClickable() && !row.isScrollable()) row=row.getParent();
        assertNotNull("Setting row: " + title,row);
        assertTrue("Setting value for " + title + ": " + expected,
            row.hasObject(By.text(expected)));
    }

    @Test public void nativeDownloadsPickerImportsAndSavesExactCredentials() throws Exception {
        org.junit.Assume.assumeTrue("MediaStore Downloads requires Android 10", android.os.Build.VERSION.SDK_INT >= 29);
        String folder = "RosettaPass-Audit-" + java.util.UUID.randomUUID();
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "synthetic-input.csv");
        values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/csv");
        values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/" + folder);
        android.net.Uri source = context.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        assertNotNull(source);
        try {
            try (OutputStream out = context.getContentResolver().openOutputStream(source)) {
                out.write(Files.readAllBytes(new File(documents, "edge.csv").toPath()));
            }
            click("打开备份文件|Open a backup"); nativeDownloadsFolder(folder);
            click("synthetic-input.csv"); selected(2);
            target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
            click("转换并保存|Convert & Save");
            device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))), 10000);
            // CreateDocument normally remembers the selected input folder; explicitly choose it otherwise.
            if (!device.hasObject(By.text("synthetic-input.csv"))) nativeDownloadsFolder(folder);
            UiObject2 title = device.findObject(By.clazz("android.widget.EditText"));
            assertNotNull(title); title.setText("synthetic-output.json");
            device.waitForIdle();
            UiObject2 saveButton = device.findObject(By.res(Pattern.compile(".*:id/button1")));
            assertNotNull(saveButton); saveButton.click();
            // IME inset animations can move DocumentsUI's save button after editing the filename.
            if (!device.wait(Until.hasObject(By.pkg(APP)), 5000)) {
                device.waitForIdle();
                UiObject2 retry = device.findObject(By.res("android:id/button1").text(Pattern.compile("保存|儲存|SAVE|Save")));
                if (retry != null && device.hasObject(By.text("synthetic-output.json"))) retry.click();
            }
            find("转换导出完成|Conversion complete");
            // Read only this test's unique output using the shell's normal shared-storage access.
            String output = device.executeShellCommand("cat /sdcard/Download/" + folder + "/synthetic-output.json");
            JSONArray rows = new JSONObject(output).getJSONArray("items");
            assertEquals(2, rows.length());
            assertEquals(PASSWORD, rows.getJSONObject(0).getJSONObject("login").getString("password"));
        } finally {
            context.getContentResolver().delete(source, null, null);
            // Fixed basename inside the freshly generated test directory; no wildcard or recursive removal.
            device.executeShellCommand("rm -f /sdcard/Download/" + folder + "/synthetic-output.json");
            device.executeShellCommand("rmdir /sdcard/Download/" + folder);
        }
    }

    private void nativeDownloadsFolder(String folder) throws Exception {
        device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui"))), 10000);
        // The drawer button is exposed by description across DocumentsUI versions.
        UiObject2 nav = device.wait(Until.findObject(By.desc(Pattern.compile("显示根目录|顯示根目錄|Show roots|打开导航抽屉|開啟導覽抽屜|Open navigation drawer"))), 5000);
        if (nav != null) nav.click();
        UiObject2 roots = device.wait(Until.findObject(By.res(Pattern.compile(".*:id/roots_list"))), 5000);
        assertNotNull("Native SAF roots", roots);
        UiObject2 downloads = roots.findObject(By.text(Pattern.compile("下载|下载内容|下載|下載內容|下載項目|Downloads")));
        assertNotNull("Native Downloads root", downloads);
        while (!downloads.isClickable() && downloads.getParent() != null) downloads = downloads.getParent();
        downloads.click(); click(folder);
    }

    @Test public void slowReadCancellationAndDuplicateReviewThroughShare() throws Exception {
        sendFixture("edge.csv"); selected(2);
        write("slow.csv", "synthetic slow source"); sendFixture("slow.csv");
        find("正在读取文件|Reading file"); click("取消操作|Cancel operation");
        assertTrue(device.wait(Until.gone(By.text(Pattern.compile("正在取消|Cancelling"))), 15000));
        selected(2);
        // Include duplicate rows inside one source so conflict review is exercised through ACTION_SEND.
        write("duplicates.csv", "name,url,username,password\nFirst,https://same.invalid,user,old\nSecond,https://same.invalid,user,new\n");
        sendFixture("duplicates.csv"); find("重复与冲突|Duplicates and conflicts");
        device.setOrientationLeft(); device.setOrientationNatural();
        click("全部保留两条|Keep all copies"); click("确认导入.*|Confirm import.*"); selected(2);
        target("Bitwarden", "Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        JSONArray rows = new JSONObject(text(shareOutput())).getJSONArray("items");
        assertEquals(2, rows.length());
        assertEquals("old", rows.getJSONObject(0).getJSONObject("login").getString("password"));
        assertEquals("new", rows.getJSONObject(1).getJSONObject("login").getString("password"));
    }

    @Test public void appearanceSurvivesProcessRestart() throws Exception {
        device.findObject(By.desc(Pattern.compile("外观设置|Appearance"))).click();
        click("恢复默认外观|Reset appearance"); click("恢复|Reset");
        clickSetting("主题|外观|Appearance"); click("夜间|Dark"); click("关闭|Close");
        clickSetting("配色方案|颜色方案|Color Scheme");
        find("经典|Classic"); clickSetting("海洋蓝|Ocean [Bb]lue");
        assertNotNull("Ocean applied", device.wait(Until.findObject(By.checkable(true).checked(true)
            .hasDescendant(By.text(Pattern.compile("海洋蓝|Ocean [Bb]lue")))), 5000));
        click("微调配色|Adjust palette");
        click("鲜艳|鲜明|Vivid"); click("保存|Save");
        device.pressBack(); device.waitForIdle();
        clickSetting("界面缩放|Interface scale");
        UiObject2 slider=device.wait(Until.findObject(By.clazz("android.widget.SeekBar")),5000);
        assertNotNull("Monica DPI slider",slider);
        String originalScale=find("1[012][0-9]%").getText();
        android.graphics.Rect bounds=slider.getVisibleBounds();
        device.click(bounds.left + bounds.width()*3/4, bounds.centerY());
        device.waitForIdle();
        String savedScale=find("1[012][0-9]%").getText();
        assertNotEquals("DPI slider actually changed the scale", originalScale, savedScale);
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
        click("微调配色|Adjust palette");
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
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click(); reviewExport(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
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
        click("加入转换列表|Add to conversion list");
        // Synthetic accounts deliberately share a secret; preserving all requires an explicit decision.
        find("重复与冲突|Duplicates and conflicts");
        click("全部保留两条|Keep all copies"); click("确认导入.*|Confirm import.*"); selected(3);
        target("Aegis", "Aegis 验证器 JSON|Aegis Authenticator JSON");
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click(); reviewExport();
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
            shareButton.click(); reviewExport(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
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
        click("查看并勾选|Inspect & Select"); click("取消筛选结果|Clear visible");
        find("已选 0 / 共 2 项|0 of 2 selected");
        UiObject2 search=device.findObject(By.clazz("android.widget.EditText")); search.setText("Second");
        device.wait(Until.gone(By.text("First Login")), 5000);
        device.waitForIdle();
        // Tap the title node directly so an open soft keyboard cannot intercept the lower half of the taller card.
        find("Second Login").click();
        device.waitForIdle();
        find("已选 1 / 共 2 项|1 of 2 selected");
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
        find("追加合并|Add / Merge"); click("清空内存|Wipe RAM");
        find("打开备份文件|Open a backup");
    }
    @Test public void duplicateReviewSurvivesRotationAndExportsChoice() throws Exception {
        pick("edge.csv",false); selected(2);
        pick("edge.csv",true);
        find("重复与冲突|Duplicates and conflicts");
        device.setOrientationLeft(); device.waitForIdle();
        find("重复与冲突|Duplicates and conflicts");
        device.setOrientationNatural(); device.waitForIdle();
        click("全部跳过|Skip all"); click("确认导入.*|Confirm import.*"); selected(2);
        pick("edge.csv",true); click("全部保留两条|Keep all copies"); click("确认导入.*|Confirm import.*"); selected(4);
        target("Bitwarden","Bitwarden 明文 JSON|Bitwarden Plaintext JSON");
        File json=save("duplicates.json",false);
        JSONArray items=new JSONObject(text(json)).getJSONArray("items");
        assertEquals(4,items.length());
        int matches=0;
        for(int i=0;i<items.length();i++) if(PASSWORD.equals(items.getJSONObject(i).getJSONObject("login").getString("password"))) matches++;
        assertEquals(2,matches);
    }

    @Test public void monicaRestoresConvertedBackup() throws Exception {
        String monica=InstrumentationRegistry.getArguments().getString("monicaPackage");
        org.junit.Assume.assumeNotNull(monica);
        org.junit.Assume.assumeTrue("Use an isolated initialized Monica test profile",monica.startsWith("takagi.ru.monica."));
        String marker=Long.toString(System.currentTimeMillis());
        String nativeTitle="Native Migration " + marker;
        write("edge.csv","name,url,username,password,note\r\n"+nativeTitle+",https://native-"+marker+".invalid, user ,\"" + PASSWORD.replace("\"","\"\"") + "\",\" note\r\nend \"\r\nNative Second "+marker+",https://native-second-"+marker+".invalid,second,p2,n2\r\n");
        pick("edge.csv",false); selected(2);
        target("Monica","Monica 加密备份|Monica Encrypted Backup");
        save("interop-monica.enc.zip",true);
        device.executeShellCommand("am start -W -n " + monica + "/takagi.ru.monica.ModernVisibleLauncherAlias");
        device.waitForIdle();
        for(int back=0;back<5 && !device.hasObject(By.text("Pwd"));back++) { device.pressBack(); device.waitForIdle(); }
        click("Set"); click("Database & Backup"); click("Import Data");
        click("Files|文件");
        click("Tap to select file|File selected|点击选择文件");
        root(); click("interop-monica.enc.zip");
        click("Start Import|开始导入");
        click("Restore|恢复");
        UiObject2 field=device.wait(Until.findObject(By.clazz("android.widget.EditText")),10000);
        assertNotNull("Monica backup password",field); field.setText("test-master-password"); device.waitForIdle();
        click("Confirm|确认");
        assertTrue("Monica imported two records",device.wait(Until.hasObject(By.text(Pattern.compile("Successfully imported 2 data entries|.*2 imported.*0 skipped.*0 failed.*"))),30000));
        device.dumpWindowHierarchy(new File(context.getFilesDir(),"monica-restore.xml"));
    }

    @Test public void keepassDxOpensConvertedDatabase() throws Exception {
        checkKeePassDx(false);
    }

    @Test public void keepassDxOpensSharedDatabase() throws Exception {
        checkKeePassDx(true);
    }

    private void checkKeePassDx(boolean openFromSender) throws Exception {
        org.junit.Assume.assumeTrue("Pass -e keepassDx true with KeePassDX installed on an isolated device",
            "true".equals(InstrumentationRegistry.getArguments().getString("keepassDx")));
        if (openFromSender) sendFixture("edge.csv"); else pick("edge.csv",false);
        selected(2);
        target("KeePass","KeePass KDBX4 数据库|KeePass KDBX4");
        if (openFromSender || "true".equals(InstrumentationRegistry.getArguments().getString("nativeShare"))) {
            click("分享|Share"); reviewExport(); encrypt(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
            Files.copy(new File(context.getFilesDir(),"received.bin").toPath(), new File(documents,"interop-keepass.kdbx").toPath());
        } else save("interop-keepass.kdbx",true);
        device.executeShellCommand("am force-stop com.kunzisoft.keepass.libre");
        if(openFromSender) {
            // A normal sender's ACTION_VIEW grant tests native KDBX decryption independently
            // of DocumentsUI. It does not stand in for the separate SAF acceptance test.
            android.net.Uri uri=android.provider.DocumentsContract.buildDocumentUri("takagi.ru.rosettapass.e2e.documents","interop-keepass.kdbx");
            android.content.Intent view=new android.content.Intent(android.content.Intent.ACTION_VIEW)
                .setPackage("com.kunzisoft.keepass.libre").setDataAndType(uri,"application/x-kdbx")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(android.content.ClipData.newRawUri("Synthetic KeePass database",uri));
            context.startActivity(view);
        } else {
        device.executeShellCommand("am start -W -f 0x10008000 -n com.kunzisoft.keepass.libre/com.kunzisoft.keepass.activities.FileDatabaseSelectActivity");
        click("打开已有.*|打开现有.*|選擇已存在之資料庫|Open existing vault|Open existing database");
        root(); click("interop-keepass.kdbx");
        }
        UiObject2 field=device.wait(Until.findObject(By.clazz("android.widget.EditText")),10000);
        assertNotNull("KeePassDX password prompt",field); field.click(); field.setText("test-master-password");
        device.waitForIdle();
        BySelector imeDone=By.res("com.google.android.inputmethod.latin","key_pos_ime_action");
        if(device.wait(Until.hasObject(imeDone),3000)) {
            device.pressBack(); device.wait(Until.gone(imeDone),5000); device.waitForIdle();
        }
        UiObject2 unlock=device.wait(Until.findObject(By.res("com.kunzisoft.keepass.libre","activity_password_open_button")),5000);
        assertNotNull("KeePassDX unlock action",unlock);
        boolean opened=false;
        // Wait for keyboard/window transitions before retrying the same native action.
        for(int attempt=0; attempt<4 && !opened; attempt++) {
            device.waitForIdle();
            UiObject2 action=device.findObject(By.res("com.kunzisoft.keepass.libre","activity_password_open_button"));
            if(action != null) action.click();
            opened=device.wait(Until.hasObject(By.text("Edge Login")),5000);
            if(!opened && device.hasObject(By.text(Pattern.compile("稍後再說|以后再说|稍后再说|Later|Not now")))) {
                // Invoke the native dialog's accessibility action; Back cancels opening
                // on KeePassDX versions that ask before decrypting the database.
                android.view.accessibility.AccessibilityNodeInfo root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
                List<android.view.accessibility.AccessibilityNodeInfo> buttons=root.findAccessibilityNodeInfosByViewId("android:id/button2");
                assertFalse("KeePassDX notification choice",buttons.isEmpty());
                assertTrue(buttons.get(0).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));
                opened=device.wait(Until.hasObject(By.text("Edge Login")),20000);
            }
            if(device.hasObject(By.res("com.kunzisoft.keepass.libre","activity_password_info_text"))) break;
        }
        if(!opened) device.dumpWindowHierarchy(new File(context.getFilesDir(),"keepass-failure.xml"));
        assertTrue("KeePassDX recovered login titles",opened);
        assertTrue("KeePassDX recovered username",device.wait(Until.hasObject(By.text(" user ")),5000));
        device.dumpWindowHierarchy(new File(context.getFilesDir(),"keepass-success.xml"));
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
        find(".*回读校验 3 条凭证.*|.*read back 3 credentials.*");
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
        device.findObject(By.desc(Pattern.compile("分享|Share"))).click(); reviewExport(); click("Rosetta E2E Receiver"); find("SHARE_READ_OK");
        assertEquals(4,new JSONObject(text(new File(context.getFilesDir(),"received.bin"))).getJSONArray("items").length());
    }
}
