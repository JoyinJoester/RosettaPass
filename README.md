# RosettaPass

Android 离线密码与验证器数据转换工具。导入文件后预览、筛选或追加条目，再导出到目标格式。
支持 Android 8.0（API 26）及以上版本。

当前工作台版本：1.3.0。完整实施边界和验收见 [实施记录](docs/implementation-status.md)。

## 功能

- Monica 原生 ZIP、加密 ZIP、JSON / CSV 备份兼容；暂不支持 MDBX。
- Bitwarden、KeePass KDBX、1Password 及多种验证器格式转换。具体导入、导出能力可在应用的「格式」页面查看。
- Proton Pass 原生 JSON/ZIP、LastPass、NordPass、Dashlane CSV/ZIP；2FAS 明文/加密备份、Ente Auth、Bitwarden 验证器 JSON。
- 浏览器密码 CSV：Via、Chrome、Edge、Brave、Opera、Vivaldi、Firefox、Safari / Apple 密码。
- TOTP / HOTP 二维码及 Google 验证器迁移二维码，支持相机、图片、粘贴和分享入口，以及多账号、分片导入。
- Monica 的配色、调色、日间 / 夜间模式和应用内 DPI 设置。
- 迁移向导、多文件队列、自定义 CSV 列映射与无凭证模板。
- 编辑、标签与批量整理、撤销、字段冲突合并、匿名迁移报告。
- 实际输出整批字段/数量核对；保存到下载目录时再次回读落盘字节。
- 身份、SSH、Wi-Fi、许可证等结构化模型；KeePass 附件/历史/标签，1PUX 附件与文档引用，部分原生备份资料保留。
- 标准 OTP 二维码分页导出与本机验证码核验。
- 后台锁定、返回超时清空、默认目标和应用语言设置。
- 导入、解密和转换的阶段/耗时提示与取消；连续分享保留独立文件，最多保留 1 小时，清空暂存立即移除。
- Android Credential Exchange（CXF）入口，实际可用性取决于系统和接收应用。

应用不申请网络权限，转换数据暂存在内存中。文件保存和分享由用户发起；导出前会提示目标格式无法保留的内容。
浏览器入口处理账号密码，不处理书签和完整浏览器备份。

## 构建

使用 JDK 17、Android SDK Platform 37.1 和项目自带的 Gradle Wrapper。
依赖版本集中在 [`gradle/libs.versions.toml`](gradle/libs.versions.toml)。
配置 `ANDROID_HOME`，或在本地 `local.properties` 中指定 `sdk.dir`。

```sh
./gradlew :app:assembleDebug :app:assembleRelease
```

Windows PowerShell 使用 `./gradlew.bat`。产物位于：

- `app/build/outputs/apk/debug/app-debug.apk`：开发测试包。
- `app/build/outputs/apk/release/app-release-unsigned.apk`：启用代码和资源压缩的未签名包，需要自行签名后安装。

源码仓库不包含本地 SDK 配置、签名密钥和构建产物。

## 验证

```sh
./gradlew :app:testDebugUnitTest :kotpass:test :app:lintRelease
python tools/verify-attachment-export.py
```

设备测试源代码位于 `app/src/androidTest`。独立 release 流程测试见
[`e2e/README.md`](e2e/README.md)，通过 `-Pe2e` 启用，不打包进主应用。
测试凭证均为合成数据。

功能与验证记录：

- [新版界面设计](docs/ui-redesign.md)
- [迁移工作台使用说明](docs/migration-workbench.md)
- [1.3.0 实施进度与验收边界](docs/implementation-status.md)
- [历史产品审查、15 个工作包与 MuMu 验收](docs/product-audit-2026-12-07.md)
- [全部格式的支持方向、互通证据与限制](docs/format-coverage.md)
- [取消、分享有效期与大库验证](docs/operation-lifecycle.md)
- [浏览器密码格式](docs/browser-passwords.md)
- [转换检查与重复记录处理](docs/migration-review.md)
- [Monica 备份](docs/monica-backups.md)
- [验证器二维码](docs/otp-qr-import.md)
- [Monica 外观与缩放](docs/appearance-settings.md)
- [实际转换流程测试](docs/practical-testing.md)
- [APK 体积优化与启动修复](docs/apk-optimization.md)

这些文档包含对应日期的验证环境、限制和结果。日志及本地测试签名包保存在被忽略的 `build` 目录中。

## 图标与第三方代码

应用图标原图位于 `artwork/app-icon-source.png`。安装 Pillow 后运行
`python tools/generate-launcher-icon.py` 可重新生成各密度图标与本地预览。

Monica 移植代码的 GPL-3.0-or-later 声明，以及 Material Icons、Material Color Utilities、
ImageToolbox 等来源与许可保存在 [`third_party`](third_party)；KeePass 组件保留
[`kotpass/LICENSE.txt`](kotpass/LICENSE.txt) 中的 MIT 许可。各组件保留原有版权和许可声明。
