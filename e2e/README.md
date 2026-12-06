# 实际 APK 流程测试

这是独立 Android 应用和 UiAutomator 测试，不依赖 RosettaPass 的代码或测试 Activity。
测试运行在自己的进程中，直接操作已安装的 debug 或 R8 release；不用放宽混淆规则。
只使用合成账号。`FixtureProvider` 仅暴露测试应用私有目录中的文件，`ShareReceiver`
验证另一应用能否凭分享 URI 真正读到导出内容。

模块默认不加入工程；传入 `-Pe2e` 才启用，永远不会打包进正式 APK。

```powershell
.\gradlew.bat -Pe2e :e2e:assembleDebug :e2e:assembleDebugAndroidTest
adb -s <serial> install -r app/build/outputs/apk/release/app-release-local-test.apk
adb -s <serial> install -r e2e/build/outputs/apk/debug/e2e-debug.apk
adb -s <serial> install -r e2e/build/outputs/apk/androidTest/debug/e2e-debug-androidTest.apk
adb -s <serial> shell am instrument -w -r -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#selectionIncomingShareRotationAndWipe' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> shell am instrument -w -r -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#realPickerSaveAppendErrorsEncryptionAndShare' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
python e2e/verify_exports.py --serial <serial> --output build/practical-exports
```

每个测试开始时会重置**测试应用自己的**合成数据，并冷启动 RosettaPass。
默认测试不会读取或修改已安装 Monica 的数据库；下述可选 Monica 恢复测试会向指定的测试环境导入合成数据。
请在专用测试设备上运行；冷启动会清掉
RosettaPass 中尚未导出的内存暂存数据。最终流程测试应最后运行，因为独立 Python
校验需要它保留的四个实际导出文件。

- `realPickerSaveAppendErrorsEncryptionAndShare`：系统 OpenDocument / CreateDocument、
  CSV 特殊字符、Bitwarden JSON 重导入、空文件与损坏 CSV、取消选择、追加 Monica、
  Chrome 实际导出数量、KeePass 与 Monica 加密往返、错误密码重试、取消保存、分享读取。
- `selectionIncomingShareRotationAndWipe`：搜索和勾选、外部 ACTION_SEND、空导入保留原选择、
  替换导入、选择器中旋转后追加、旋转后取消保存、清空暂存。
- `incomingEncryptedShareAndRecipientRead`：外部分享导入、独立生成的 Monica V1 加密文件、
  错误密码重试、真实分享接收端验证。可在不支持第三方 SAF 根目录的测试环境单独运行。
- `duplicateReviewSurvivesRotationAndExportsChoice`：重复导入、旋转、全部跳过、保留两条，以及导出数量和密码一致性。
- `cancelSlowReadAndProviderFailuresKeepExistingCredentials`：慢速提供方读取时旋转/取消、读取中断、保存失败后重新导出；原有两条凭证及特殊字符密码不变。
- `repeatedSharesRemainReadableUntilExplicitWipe`：连续同名分享产生不同 URI，接收 Activity 保持存活时仍能读取首个文件；清空后两个 URI 都不能再次打开。结束接收 Activity 会由 Android 正常回收临时授权，不作为缓存缺陷。
- `tenThousandCredentialsImportReviewAndExport`：10,000 条合成凭证经实际分享入口导入和 SAF 保存，独立 JSON 核对条数与首/中/末密码；结果写入测试应用 `files/documents/performance.json`，下一个测试会清除此文件。
- `googleQrImageImportAndAegisExport`：Google 验证器二维码分享导入、相同密钥的冲突确认、Aegis 导出与参数核对。
- `browserCsvShareConvertAndPreserveFields`：Via、Firefox、Safari 密码 CSV 分享导入和独立接收端校验。
- `expandedNativeBackupsImportAndConvertThroughReleaseUi`：9 个独立生成的原生文件经分享导入，
  覆盖 Proton JSON/ZIP、LastPass、NordPass、Dashlane ZIP、2FAS 明文/加密、Ente 明文/加密；
  错误密码重试、实际 SAF 保存，并独立核对密码或 OTP 参数。样本来自 `app/src/test/resources/native`，仅打入测试 APK。

原版验证器恢复与验证码核对使用 `NativeAuthenticatorTest`，先用 `InteropCorpusTest` 生成文件，
只在专用空白模拟器安装并初始化官方应用，再按原版入口恢复一次：

| 原版应用 | 恢复文件与入口 |
| --- | --- |
| 2FAS 6.1.0 | Settings → 2FAS Backup → Import；选择 `TWO_FAS_ENCRYPTED.2fas`，密码 `test-master-password`，返回 Tokens |
| Aegis 3.4.3 | 初始设置 Import Aegis vault；选择 `AEGIS_JSON.json`，完成向导 |
| Ente Auth 4.4.27 | Use without backups → Import codes → Plain text；选择 `ENTE_AUTH_TXT.txt`，返回账号列表 |
| Bitwarden Authenticator 2025.1.0 | Settings → Import → Bitwarden (.json)；选择 `BITWARDEN_AUTH_JSON.json`，返回 Verification codes |

```powershell
adb -s <isolated-serial> shell am instrument -w -r -e nativeAuth true -e class takagi.ru.rosettapass.e2e.NativeAuthenticatorTest takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
```

该测试独立计算 SHA256/8 位/60 秒验证码，与四个应用显示的当前值比较；不把准备阶段的手动导入
声称为自动化覆盖。只读取上述测试环境中的合成账号，不能指向个人正在使用的验证器。

可选原生恢复验收只在隔离模拟器中运行：

```powershell
adb -s <isolated-serial> shell am instrument -w -e keepassDx true -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#keepassDxOpensConvertedDatabase' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
adb -s <isolated-serial> shell am instrument -w -e monicaPackage <test-package> -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#monicaRestoresConvertedBackup' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
```

KeePassDX 需要安装 `com.kunzisoft.keepass.libre`；测试通过它自己的文件选择器打开 KDBX、输入密码、
检查账号列表的标题和用户名。Monica 需要已初始化且已解锁的英文测试环境，并使用
`ModernVisibleLauncherAlias` 启动入口；测试从备份页面恢复加密 ZIP 并确认 2 条成功、0 跳过、0 失败。
不要将 `monicaPackage` 指向真实密码库。两个测试都不验证实际网站登录，密码精确值由文件测试单独覆盖。

Python 校验依赖 `pykeepass` 和 `pycryptodome`，分别使用 Python CSV/JSON、PyKeePass、
独立 PBKDF2/AES-GCM 和 ZIP 解析验证产物，不调用 RosettaPass 导入器。

本机 MuMu API 35 的 DocumentsUI 以系统身份返回第三方文档时被 Android 拒绝 URI 授权，
日志为 `the system cannot issue a Uri permission grant`。因此完整 SAF 流程使用标准
Android API 32 模拟器；MuMu 用来验证 debug/release 启动、显式分享导入和分享读取。
没有预授予 SAF 权限来把这个失败变成成功。

测试不关闭 `FLAG_SECURE`，不截图或打印凭证；出现定位失败时只在测试应用目录输出
合成数据界面层级 `files/failure.xml`。详见 `docs/practical-testing.md`。
