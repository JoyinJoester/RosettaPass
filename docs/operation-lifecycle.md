# 取消、分享有效期与大库验证

版本：1.2.1（versionCode 4），2026-12-06。

## 行为

- 读取、识别、解析、解密、查重、导出与回读校验显示当前阶段和已用时间。取消保留原有暂存数据；解密取消后保留加密输入，可重试密码。
- 读取、CSV/ZIP 解析和合并循环有取消检查；重复检查与合并解析在后台执行。提交前检查取消状态及暂存基线，避免过期结果覆盖新数据。
- 原生密码派生或不响应关闭的文件提供方不能保证立即停止。界面会显示正在取消，等待当前步骤结束并丢弃结果，期间不启动第二个转换任务。
- 保存目标文件期间不开放取消；写入异常提示目标文件可能不完整，保留暂存以便重新导出。不能保证任意 SAF 提供方的事务写入，也未模拟真实磁盘耗尽。
- 每次分享生成独立文件，下一次分享不删除上一次。最多保存 16 个文件、总计 128 MiB；满额时提示保存到文件或清空暂存，不静默移除仍有效的分享。
- 分享文件最长有效 1 小时，清空暂存立即删除。应用启动时及进程运行期间每 15 分钟清理过期文件；进程未运行时，物理清理延后到下一次启动。
- 内容提供方每次打开文件都检查有效期，只允许只读访问。即使过期文件尚未清理也拒绝新读取。已经打开的文件描述符、接收方已经保存的副本不受此规则撤销。
- Android 的临时 URI 授权仍受接收 Activity 生命周期控制。1 小时是应用允许读取的上限，不承诺接收方始终持有授权。缓存也可能由系统提前回收。

## 测试边界

使用隔离 API 32 x86_64 模拟器及公开合成凭证，不操作个人密码库。Debug 测试覆盖启动、安全窗口、提供方实际拒绝过期/可写访问及取消后重试；独立 e2e 应用验证 R8 release 的真实文件分享与 SAF 流程。

`OperationLifecycleTest` 覆盖读取/解析/查重/校验取消、缓存上限及过期、暂存基线变化后拒绝提交。
`OperationCancellationTest` 覆盖加密导出与解密取消后重试；主线程在发起后立即取消，明确覆盖工作线程结果返回时的竞争，不声称密码派生能够中途停止。
`ExportProviderTest` 保留已过期文件、不调用清理，直接验证内容提供方拒绝访问，并检查写入和删除后的读取被拒绝。

设备耗时包含自动化操作、格式选择与系统文件选择器等待，不是编解码微基准。内存采样只能代表采样观测值，不能保证捕获瞬时峰值。

复现大库设备测试和内存采样：

```powershell
python tools/measure-large-workflow.py --adb D:/AndroidSDK/platform-tools/adb.exe --serial emulator-5582 --output build/lifecycle-performance
```

必须先在专用模拟器安装主应用、e2e 应用和 e2e instrumentation APK，见 [e2e 说明](../e2e/README.md)。脚本只接受模拟器序列号，仍需使用专门用于测试的实例。

vivo X100 / Android 17、ARM64 原生密码派生、真实低内存和磁盘不足仍待专门验收。

## 本轮结果

- 应用 JVM 80 项、kotpass JVM 11 项通过；Debug/Release 构建成功，Lint 0 错误、31 警告，无新增生产依赖。
- Debug 设备 5 项通过：启动、安全窗口/悬浮窗保护、内容提供方有效期/只读检查、加密导出取消重试、解密取消重试。
- R8 release 慢速提供方取消/旋转、提供方中断、保存失败恢复和连续分享/清空 2 项通过。
- R8 release 既有流程回归 6 项通过：SAF/Monica/KeePass 加密往返，选择/旋转/追加，重复记录确认，Google 迁移二维码，Via/Firefox/Safari 密码，九份新增原生备份。首轮 4 项通过，横屏滚动定位和系统分享标签点击两项失败；修正测试定位后这两项单独复测通过，生产 APK 未更改。
- R8 release 10,000 条凭证导入并保存为 Bitwarden JSON，通过独立 JSON 条数检查与首/中/末密码逐字检查。导入 UI 耗时 8,961 ms，随后选择格式、转换、校验、SAF 保存合计 29,506 ms；输出 7,426,696 字节。
- 大库流程以约 1 秒间隔加 `dumpsys` 耗时采集 27 个 PSS 样本，最大观测值 126,284 KiB（123.32 MiB）。不是瞬时峰值，也不代表真机性能。

证据位于忽略目录：`build/lifecycle-final-build.log`、`build/lifecycle-verified-build.log`、
`build/lifecycle-debug-final.log`、`build/lifecycle-release-new.log`、
`build/lifecycle-release-regression.log`、`build/lifecycle-release-retries.log`、
`build/lifecycle-performance/instrumentation.log` 和 `build/lifecycle-performance/performance.json`。
前期分享测试先后受 Activity 临时授权回收、系统分享面板折叠影响而失败；修正测试后重新验证，没有预授予 URI 权限或放宽生产权限。

交付包 `app/build/outputs/apk/release/app-release-local-test.apk` 使用本机测试签名，
大小 6,568,539 字节（6.264 MiB），比 1.2.0 增加 16,384 字节；含 arm64-v8a、armeabi-v7a、x86、x86_64。
SHA256：`6182e70943a3c5c217d1186547b79eace8c1302979cbede563f45e6c6abb297d`。
