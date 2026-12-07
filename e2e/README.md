# 实际 APK 流程测试

这是独立 Android 应用和 UiAutomator 测试，不依赖 RosettaPass 的代码或测试 Activity。
测试运行在自己的进程中，直接操作已安装的 debug 或 R8 release；不用放宽混淆规则。
只使用合成账号。`FixtureProvider` 仅暴露测试应用私有目录中的文件，`ShareReceiver`
验证另一应用能否凭分享 URI 真正读到导出内容。

模块默认不加入工程；传入 `-Pe2e` 才启用，永远不会打包进正式 APK。

1.3.0 工作台的设备验证包含：`downloadsAndAnonymousReportThroughReleaseUi`（实际下载与匿名报告）、
`customCsvMappingTemplateThroughReleaseUi`（映射与模板复用）、`selectiveMergeKeepsUncheckedFieldsThroughReleaseUi`（只替换勾选字段）、
`editorUndoWizardAndOtpWorkspaceThroughReleaseUi`（编辑/撤销/向导/默认隐藏二维码）、
`workflowSettingsAndLanguageSurviveRestart`（语言、隐私设置重启保持）。
`backgroundLockUsesActualAndroidCredentialPrompt` 必须显式传入 `-e testDevicePin true`：仅在未设锁屏密码的专用可丢弃模拟器中运行，
临时设置合成 PIN `246810`、验收系统认证，并在结束时清除；不得指向个人设备。
所有操作使用 ADB + instrumentation/UiAutomator，不依赖电脑鼠标。

固定回归入口为 `python tools/run-release-e2e.py --serial <isolated-serial>`：
包含 14 项分享/下载/工作台场景及 5 项独立 SAF 场景，检查 instrumentation 的实际结果，
并保留失败层级与 crash 日志。`--suite share` 仅运行前 14 项，不能据此宣称 SAF 通过。
GitHub CI 分别在 API 32/35 上运行 debug 和 R8 release；release 使用临时验收签名。

```powershell
.\gradlew.bat -Pe2e :e2e:assembleDebug :e2e:assembleDebugAndroidTest
adb -s <serial> install -r app/build/outputs/apk/release/app-release-local-test.apk
adb -s <serial> install -r e2e/build/outputs/apk/debug/e2e-debug.apk
adb -s <serial> install -r e2e/build/outputs/apk/androidTest/debug/e2e-debug-androidTest.apk
adb -s <serial> shell am instrument -w -r -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#selectionIncomingShareRotationAndWipe' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> shell am instrument -w -r -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#realPickerSaveAppendErrorsEncryptionAndShare' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
python e2e/verify_exports.py --serial <serial> --output build/practical-exports
```

每个测试开始时会重置**测试应用自己的**合成数据，并冷启动 RosettaPass，
导入两条合成记录后点击应用的“清空内存”，清理上轮测试保留的分享缓存。
这能避免多次执行累积到 16 个分享文件的容量上限；不会禁用容量限制或改写应用私有目录。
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
- `tenThousandCredentialsImportAndShare`：同一万条样本经系统分享面板交给独立接收应用并核对输出；不代替 SAF 保存测试。
- `slowReadCancellationAndDuplicateReviewThroughShare`：慢速文件读取取消后原有两条凭证保留；同文件内密码冲突经旋转、保留两条、分享后核对两个密码。
- `nativeDownloadsPickerImportsAndSavesExactCredentials`：Android 10+ 使用系统原生 Downloads 根目录导入和保存，核对实际文件条数与特殊字符密码。只创建/清理随机目录中的合成文件，不通过测试提供方绕过系统保存流程。
- `appearanceSurvivesProcessRestart`：夜间模式、Ocean 配色、Vivid 调色和 DPI 在进程重启后保留，结束恢复默认外观。
- `qrCameraPreviewSurvivesBackgroundAndRotation`：相机预览、旋转和后台恢复；不代表实物二维码光学扫描验收。
- `googleQrImageImportAndAegisExport`：Google 验证器二维码分享导入、相同密钥的冲突确认、Aegis 导出与参数核对。
- `browserCsvShareConvertAndPreserveFields`：Via、Firefox、Safari 密码 CSV 分享导入和独立接收端校验。
- `expandedNativeBackupsImportAndConvertThroughReleaseUi`：9 个独立生成的原生文件经分享导入，
  覆盖 Proton JSON/ZIP、LastPass、NordPass、Dashlane ZIP、2FAS 明文/加密、Ente 明文/加密；
  错误密码重试、实际 SAF 保存，并独立核对密码或 OTP 参数。样本来自 `app/src/test/resources/native`，仅打入测试 APK。
- `expandedNativeBackupsImportAndShare`：同九份样本改用系统分享及独立接收应用核对，可在 SAF 授权异常的环境单独验收分享路径。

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

另有 `keepassDxOpensSharedDatabase`：RosettaPass 加密分享给独立接收端，接收端以普通
`ACTION_VIEW` 和临时读取授权交给原版 KeePassDX，检查其实际解锁与条目展示。
它独立于 `keepassDxOpensConvertedDatabase` 的文件选择器路径，不能替代后者的失败记录。

Python 校验依赖 `pykeepass` 和 `pycryptodome`，分别使用 Python CSV/JSON、PyKeePass、
独立 PBKDF2/AES-GCM 和 ZIP 解析验证产物，不调用 RosettaPass 导入器。

本机 MuMu API 35 的 DocumentsUI 返回文档时会被 Android 拒绝 URI 授权，
日志为 `the system cannot issue a Uri permission grant`。2026-12-07 专用实例中，
原生 Downloads 的文件导入通过，但 CreateDocument 保存仍未通过，详见
[当日 MuMu 验收](../docs/product-audit-2026-12-07.md)。保留这个失败测试，不将它跳过后宣称全绿。
此前完整 SAF 流程在标准 Android API 32 模拟器通过；两种环境的证据分开记录。
不预授予 SAF 权限，也不申请所有文件访问权限来把这个失败变成成功。

MuMu 每次使用专用空白实例，不能与其他工程同时运行 instrumentation。
本机实例名称为 `RosettaPassAcceptance`（索引 2，当日 ADB 为 `127.0.0.1:16448`）；
端口可能变化，运行前查询 MuMu 实例信息。首次启动时先关闭商店引导/悬浮窗口，
本轮曾出现商店全屏悬浮层使 UiAutomator 只看到状态栏的问题。
测试继续保留主应用的安全窗口与悬浮窗保护；不能通过禁用保护来修复测试定位。

例如执行九份原生样本的 MuMu 分享验收：

```powershell
adb -s <dedicated-mumu-serial> shell am instrument -w -r -e class 'takagi.ru.rosettapass.e2e.ReleaseWorkflowTest#expandedNativeBackupsImportAndShare' takagi.ru.rosettapass.e2e.test/androidx.test.runner.AndroidJUnitRunner
```

ADB 命令退出码为 0 不等于测试通过，必须检查 instrumentation 输出中的测试数量、失败堆栈和 `OK (...)`。

测试不关闭 `FLAG_SECURE`，不截图或打印凭证；出现定位失败时只在测试应用目录输出
合成数据界面层级 `files/failure.xml` 及 `files/failure-<testMethod>.xml`，
后者避免下一测试覆盖同一失败证据。详见 `docs/practical-testing.md`。
