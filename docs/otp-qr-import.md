# 验证器二维码导入

首页和已有数据的来源区域均有“导入验证器二维码”入口。支持相机扫码、
选择一张或多张图片、粘贴 OTP 链接，以及从其他应用分享图片或链接。
扫描结果先留在独立预览中，点击“加入转换列表”后追加到当前暂存数据。
关闭页面会丢弃未确认的扫描结果；旋转屏幕保留结果，结束进程不保留。

## 支持的内容

- 普通 `otpauth://totp` 和 `otpauth://hotp` 二维码。
- Google 验证器“转移账号 → 导出账号”生成的
  `otpauth-migration://offline?data=...` 二维码。
- 单张码中的多个账号，以及同一批导出分成多张的二维码。
  支持任意扫描顺序，自动忽略重复扫描；缺片或分片冲突时禁止确认。
- PNG/JPEG 图片，包括一张图片中的多个二维码；无需读取全部相册的权限。
- 含完整迁移链接的 TXT 文件。该入口要求文件内包含完整批次，
  分次扫描多张二维码请使用二维码页面。

保留密钥、发行者、账号、SHA1/SHA256/SHA512、6/8 位、普通 TOTP 的周期
及 HOTP 计数器。Google 迁移协议没有周期字段，按其固定 30 秒处理。
不支持的算法、类型、版本和损坏输入明确报错，不静默回退默认值。
普通文本文件原有的 Steam/mOTP 等导入功能保持可用。

可继续转换为 Monica ZIP、KeePass KDBX、Aegis JSON 和 OTP URI 文本等格式。
当前没有生成 Google 批量迁移二维码的导出功能。

## 实现与边界

采用 ZXing core 和 JourneyApps BarcodeView 离线识别，无网络权限、ML 模型
或额外 protobuf 运行时。扫描与导入页面使用现有 Monica 配色和界面缩放。
相机仅在扫码页面前台启用；拒绝权限时仍能选择图片或粘贴链接。
保留 FLAG_SECURE 和遮盖窗口防护。敏感链接不写入 SavedState、磁盘或日志。

单张图片最多 16 MiB，解码最长边限制为 3072 像素；单次选择最多 64 张图片。
单个迁移载荷最多 48 KiB / 256 个账号；扫描会话最多 4096 个不同账号。
选中图片中的任一二维码无效会拒绝本次选择，先前扫描结果仍保留。

## 测试入口

测试素材由 `tools/generate-otp-qr-fixtures.py` 生成，只含公开合成密钥。
生产 APK 不打包这些素材。

- `OtpQrCodecTest`：普通 URI、Unicode / 加号、Google 多账号与分片、重复和
  冲突、损坏 protobuf、非法参数、TXT 自动识别、四种格式往返保真。
- `OtpQrImportTest`：PNG、旋转 JPEG、多码图片、空白/损坏图片、真实页面
  导入确认、旋转、错误恢复、取消和已有暂存数据保护、无相机权限回退。
- 独立 `ReleaseWorkflowTest.googleQrImageImportAndAegisExport`：外部进程
  通过授权 content URI 分享 Google 迁移码图片，确认导入、导出 Aegis，
  接收方校验密钥、账号、算法、位数和 HOTP 计数器。
- `ReleaseWorkflowTest.qrCameraPreviewSurvivesBackgroundAndRotation`：相机
  预览启动、旋转和前后台恢复。实物相机对码能力仍需连接真机验证。

## 2026-12-06 验证结果

- JVM：38 项通过，其中 8 项为新增二维码解析与转换测试。
- Debug 模拟器：12 项通过；最终布局调整后再次运行 4 项二维码设备测试通过。
- Release：上述 2 项独立端到端测试通过。系统相机服务记录确认 RosettaPass
  实际打开相机，并在旋转和前后台切换时释放、重新打开设备。
- Lint：0 errors / 30 warnings；主要为现有弃用 API、资源和依赖版本提示。
- 设备：MuMu / Android 15 (API 35) / x86_64。vivo X100 未连接，未宣称真机实拍扫码验证通过。
- 本地测试签名 release：6,429,046 bytes（6.13 MiB），较上版增加 151,552 bytes。
  SHA-256：`f8dede63a7b0fc94f5bfd5ceb0363752a9b07a69116f01af5208edf588d65d2f`。
- 日志：`build/otp-qr-final-build.log`、`build/otp-qr-layout-build.log`、
  `build/otp-qr-device-all.log`、`build/otp-qr-final-device.log`、
  `build/otp-qr-release-e2e.log`、`build/otp-qr-camera-state.txt`。
