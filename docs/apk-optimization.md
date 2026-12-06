# APK 体积与启动修复

后续真实文件流程、最终 APK 大小和新发现的修复记录见 [practical-testing.md](practical-testing.md)。
下文的数字保留各阶段测量值，便于对比。

## 启动闪退

原始 debug APK 在 Android 12L（API 32）模拟器上复现了启动崩溃：

```text
java.lang.SecurityException: Permission denial: setHideOverlayWindows: HIDE_OVERLAY_WINDOWS
at takagi.ru.rosettapass.MainActivity.onCreate(MainActivity.kt:50)
```

`MainActivity` 和 `CredentialExportActivity` 在 Android 12 以上调用
`Window.setHideOverlayWindows(true)`，但原 Manifest 没有声明对应权限。
现在已添加 `android.permission.HIDE_OVERLAY_WINDOWS`，保留防覆盖和
`FLAG_SECURE` 保护。这是普通安装权限，不需要用户在运行时授权。
相同启动代码也用于 release，因此此问题与是否为 debug 包无关。

新增 `StartupTest` 验证安装权限、首页启动和安全窗口标记。
用户报告的 vivo X100 / Android 17 未连接到本次测试环境，仍需真机复测。

## 体积优化

同一工程配置、全部 ABI 的实际 APK 对比（MiB = 1,048,576 字节）：

| 构建 | 修改前 | 修改后 | 减少 |
| --- | ---: | ---: | ---: |
| debug | 30.39 MiB | 20.71 MiB | 31.9% |
| release（未签名） | 6.65 MiB | 5.78 MiB | 13.1% |

- 将完整 `material-icons-extended` 替换为 `material-icons-core` 和实际使用的
  35 个扩展图标源码，图形路径保持一致，许可证见 `third_party/material-icons`。
- 移除未使用的 Compose 预览/调试工具，以及 Biometric、Window 的直接依赖。
  其他库需要的传递依赖仍由 Gradle 解析。
- Compose 页面使用平台日间/夜间窗口主题，移除仅为 XML 主题引入的 Material
  Views 库；页面继续使用原有 Material 3 Expressive Compose 主题。
- 删除 serialization、kotpass 和直接调用的 Java XML 桥接类的整包 R8 保留规则。
  serialization 自带 consumer rules；Bouncy Castle 仍保留必要的动态算法加载支持。
- debug 仍保持可调试、不混淆；release 继续启用 R8 和资源压缩。
  保留所有原有 ABI，未通过删除 ARM 或 x86 支持缩小体积。

## 构建与验证

2026-12-05 验证：debug/release 构建成功；5 项应用格式转换测试和
11 项 kotpass 测试全部通过；Lint 0 错误、24 项警告（依赖版本、资源和 API
使用建议等）。修复后的 debug 在 API 32 上验证启动和权限；release 使用
本机测试证书签名后通过 ADB 冷启动，并验证无请求参数的导出入口安全返回。

debug 的 AndroidX instrumentation APK 不能直接复用于该混淆后的 release：
runner 自身需要未混淆的 Kotlin 运行时，所以 release 使用独立安装启动检查。
这没有通过添加保留规则或关闭混淆来改变正式产物。

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :kotpass:test :app:lintDebug
adb -s <设备序列号> install -r app\build\outputs\apk\debug\app-debug.apk
adb -s <设备序列号> install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -s <设备序列号> shell am instrument -w -r -e class takagi.ru.rosettapass.StartupTest takagi.ru.rosettapass.test/androidx.test.runner.AndroidJUnitRunner
```

正常构建产物：

- `app/build/outputs/apk/debug/app-debug.apk`：可直接安装的 debug 包。
- `app/build/outputs/apk/release/app-release-unsigned.apk`：待正式签名的 release 包。
- `app-release-local-test.apk`（如存在）：同一 release 产物使用本机 debug
  keystore 签名的安装测试副本，不是正式发布签名；Gradle 的 release 签名配置未改变。

本次原始 APK、启动崩溃日志和修改前源码快照保存在被 Git 忽略的
`build/optimization-baseline/`；验证日志和体积对比保存在 `build/`。

## 加入 Monica 备份支持后的产物

同日后续加入 Monica ZIP、加密 ZIP、JSON/CSV 导入支持，没有新增运行库或
原生引擎，MDBX 按要求暂不接入。上述对比表保留单独体积优化的测量值；
加入新功能后 debug 约 20.84 MiB，release 未签名约 5.80 MiB，本机测试签名版
约 5.83 MiB。新的格式范围与验证记录见 [monica-backups.md](monica-backups.md)。

最终验证日志：`build/monica-final-verification.log`、
`build/monica-startup-debug.log`、`build/monica-startup-release.log`。
