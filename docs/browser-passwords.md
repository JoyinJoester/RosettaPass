# 浏览器账号密码 CSV

首页“浏览器密码”可选 Via、Chrome / Edge、Firefox、Safari / Apple 密码。
也可以直接“打开备份文件”自动检测，或者从其他应用分享 CSV。
这些格式均可作为导出目标。所有解析离线完成，不增加生产依赖。

| 浏览器 | 密码文件 | 保留的内容 |
| --- | --- | --- |
| Via 7.5.0 | `name,url,username,password,note` | 网站名称、网址、账号、密码、备注 |
| Chrome、Edge、Brave、Opera / Opera GX、Vivaldi | Chromium 密码 CSV，四列或五列 | 名称、网址、账号、密码；源文件有 note 时保留备注 |
| Firefox / 火狐衍生浏览器 | `url,username,password,httpRealm,formActionOrigin,guid,timeCreated,timeLastUsed,timePasswordChanged` | 密码、网址、HTTP 认证域、表单地址、GUID、时间信息；兼容旧 hostname 表头 |
| Safari / Apple 密码 | `Title,URL,Username,Password,Notes,OTPAuth` | 标题、网址、账号、密码、备注；有 OTPAuth 时保留验证码 |

Via 与 Chromium 的表头相同，自动检测会使用 Chrome / Edge 格式标签。
需要显示 Via 来源时，从“浏览器密码”入口选择 Via 即可。不能仅凭相同
CSV 表头判断来自哪款浏览器，也不再凭 `passwords.csv` 文件名误判 Monica。

选择浏览器的“密码管理器 → 导出密码”，不要选择书签、完整浏览器备份、
Firefox 的加密 logins.json 或 Chromium 的 Login Data 数据库。移动端没有
密码导出菜单时，可使用同账号同步后的桌面浏览器导出。

## 数据完整性

2026-12-06 实测：Bitwarden 官方 CSV 导入器会将密码内部 CRLF 改为 LF，即使文件本身保留原文。
应用检测到密码含 CR 时会提示优先用 Bitwarden JSON 或 KDBX；详情见 [互通证据](format-coverage.md)。

- UTF-8、UTF-8 BOM、带 BOM 的 UTF-16 LE/BE；逗号、分号和制表符分隔。
- 兼容“名称、网址、账号/用户名、密码、备注”等中文表头。
- 密码、用户名、网址和备注不 trim、不 URL 解码，保留逗号、引号、空格、
  CR/LF 和制表符；空密码与仅含空格的密码不会被丢弃。
- 重复/歧义列、截断记录、引号不完整、无法解码的字节明确报错，
  不以替代字符悄悄修改密码。导入失败不会替换现有暂存数据。
- Firefox 等浏览器的扩展列作为 `Browser:<原列名>` 自定义字段保留，
  可继续转换到 KeePass 或 Bitwarden JSON；导出回 Firefox 时恢复其专用列。
- Firefox CSV 本身没有标题、备注或 OTP 列，导出前显示对应信息损失提示。
  浏览器 CSV 通常每条记录仅保存一个网址，并且不能保存 Passkey。
- Firefox 内部 `chrome://FirefoxAccounts` 同步凭据会跳过并提示数量。

## 格式核对依据

2026-12-06 核对：

- Via 官方 [本地化资源](https://github.com/tuyafeng/Via/blob/master/app/src/main/res/values/strings.xml)
  确认当前密码 CSV 导入/导出功能。旧 README 的“不支持保存密码”说明已过时。
- Via [官方安装包](https://res.viayoo.com/v1/via-release-cn.apk)：7.5.0，
  versionCode 20261125，SHA-256
  `47cc578541dbfa9ed6b65072565e2ef258a246c4eff7a60b6d8db626f15f1587`。
  使用其 `c6.v0` CSV 序列化器及 `AndroidPasswordCsv` 读取器，与 RosettaPass
  双向校验公开合成数据。官方 APK 只保存在 build 目录，不随产品分发。
- [Chromium PasswordCSVWriter](https://github.com/chromium/chromium/blob/main/components/password_manager/core/browser/export/password_csv_writer.cc)
  确认五列格式和 Android 应用 URI 字段。
- [Firefox LoginExport](https://github.com/mozilla-firefox/firefox/blob/main/toolkit/components/passwordmgr/LoginExport.sys.mjs)
  与 [LoginCSVImport](https://github.com/mozilla-firefox/firefox/blob/main/toolkit/components/passwordmgr/LoginCSVImport.sys.mjs)
  确认九列格式与字段语义。
- [Safari 导入器](https://github.com/bitwarden/clients/blob/main/libs/importer/src/importers/safari-csv-importer.ts)
  交叉核对 `URL/Url`、`Notes`、`OTPAuth` 字段。
- [Vivaldi 官方文档](https://help.vivaldi.com/desktop/tools/import-and-export-browser-data/)
  确认密码 CSV 导入、导出入口。

## 测试

`BrowserCsvTest` 覆盖浏览器原生表头、中文列、BOM/分隔符、非法编码、
无损凭证与备注、Firefox→KeePass→Firefox 元数据、Safari→Monica 的 OTP。
`via-7.5.0.csv` 是由 Via 官方序列化器生成的合成样本，不包含用户密码。

可选设备测试 `ViaCompatibilityTest` 接受 `-e viaApkPath <设备上的官方 APK>`，
先验证 SHA-256，再在独立类加载器中运行其中的 CSV 编解码代码。
没有 APK 时该项明确跳过，常规 JVM 测试仍使用已保存的原生样本。

`ConverterUiTest.browserShortcutAndFormatSearchExposeNativeDialects` 验证入口与搜索。
独立 `ReleaseWorkflowTest.browserCsvShareConvertAndPreserveFields` 验证外部分享
Via / Firefox / Safari 文件、导出 Bitwarden JSON，以及接收方校验密码、
Firefox 扩展字段、Safari OTP 参数。

2026-12-06 验证结果：47 项 JVM 测试通过；设备上的 Via 官方编解码器兼容
测试通过；应用回归测试与浏览器入口/搜索测试通过；release 的三种浏览器
外部分享→Bitwarden JSON→接收方校验端到端测试通过。Lint 为 0 errors / 30 warnings。
设备为 MuMu Android 15 / x86_64，未连接 vivo X100。

本地测试签名 release：6,445,430 bytes（6.15 MiB），较二维码功能版本增加
16,384 bytes。SHA-256：
`3eedcdff6f6b17cdddb4d2824e84dd361d69053593ae2595c9f7aee47811ed8d`。
日志：`build/browser-final-build.log`、`build/browser-device-tests.log`、
`build/browser-ui-final.log`、`build/browser-release-e2e-final.log`。
