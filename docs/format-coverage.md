# 格式覆盖与互通证据

> 本文保留此前基线和验证记录。1.3.0 的实现变更与最新验收以 [实施记录](implementation-status.md) 为准。

更新：2026-12-06，RosettaPass 1.2.0。34 个格式入口；同一产品的明文、加密及不同容器单独计数，
并不表示已验证 34 款应用。测试全部使用公开合成凭证，不读取用户密码库。

## 如何理解验证结果

- **原版恢复**：目标应用实际打开/恢复文件。验证器还检查实际验证码；密码管理器列表恢复不等于网站登录。
- **官方解析器**：运行官方 Bitwarden CLI 2026.11.1 中的导入器，检查解析后的字段。
  加密 JSON 同时经过官方 KDF、解密和 SDK WASM。没有登录 Bitwarden 账户，不算云端完整恢复。
- **独立实现**：Python CSV/JSON/ZIP、PyKeePass、PyCryptodome 或 libsodium 生成/读取文件。
- **工具回读**：RosettaPass 自己导出再导入，只证明内部一致性，不能独自证明目标软件兼容。

以下表格区分方向与证据，不将未执行的原版账号验收标为通过。

| 格式入口 | 方向及范围 | 证据与限制 |
| --- | --- | --- |
| Monica 加密 ZIP | 导入 V1/V2，导出 V1；登录、OTP、笔记、卡片、可迁移 Passkey | 之前已用隔离的 Monica `1.0.334-26120612-99` 恢复；独立 AES-GCM 向量。附件、设置、历史和 MDBX 不支持 |
| Monica ZIP | 双向；凭证分类文件 | ZIP 结构、独立解码、工具回读；Passkey 私钥须用加密 ZIP |
| Monica JSON、旧 CSV | 仅导入 | 原生结构及特殊字符回归；转回 Monica 用 ZIP |
| KeePass KDBX4 | 双向；密码、OTP、分组及自定义字段 | KeePassDX 4.5.9 libre 打开解锁；PyKeePass 精确读密码。Passkey 仅字段映射，未验证实际登录 |
| Bitwarden 明文/密码保护 JSON | 双向 | 官方解析器接受，特殊字符密码精确保留；加密版经过官方解密。不是账户绑定导出，未验证真实账户恢复与 Passkey 登录 |
| 1Password 1PUX | 双向；登录、OTP、卡片、笔记、自定义字段 | Bitwarden 官方 1PUX 解析器接受且密码精确；未验证 1Password 账号导入。附件、Passkey 不支持 |
| 1Password CSV | 双向，按列映射 | 工具回读；旧版反斜杠转义方言不同，优先 1PUX，不能宣称所有旧版 CSV 通用 |
| Chrome/Edge、Via、Firefox、Safari | 双向密码 CSV | 格式与编码回归、release 分享流程、Bitwarden 对应官方解析器。Via 7.5.0 表头已核对；未逐一执行所有浏览器版本的原版恢复 |
| Bitwarden、KeePass CSV | 双向 | 官方对应解析器及工具回读；CSV 不包含 Passkey，部分字段会丢失 |
| Proton Pass CSV | 双向，既有列映射 | 工具回读，缺少原版账号验收；迁出优先选择下面的原生 JSON/ZIP |
| Proton Pass 原生 JSON/ZIP | **新增，仅导入**未加密 v1；登录、笔记、卡片、分组、多网址、自定义字段 | Python 独立样本与 Bitwarden 官方 Proton 解析器交叉校验；回收站显式跳过。身份等类型、附件、Passkey、PGP 加密备份不支持 |
| LastPass CSV | **新增，双向**；登录、笔记、分组、收藏、OTP | 官方 LastPass 解析器、独立输入。结构化安全笔记保留原文，不拆为身份/卡片；不代表 LastPass 原版账户恢复 |
| NordPass CSV | **新增，双向**；登录、笔记、卡片、分组、多网址、文本/隐藏自定义字段 | 官方 NordPass 解析器、独立输入；身份记录会跳过并提示，未验证 NordPass 原版账户 |
| Dashlane CSV | **新增，导入**登录/笔记/卡片，**导出仅登录 CSV** | 官方 Dashlane 解析器接受登录输出；额外账号映射自定义字段，未验证 Dashlane 原版账户 |
| Dashlane CSV ZIP | **新增，仅导入** credentials/securenotes/payments | 独立 ZIP 分类样本；其他分类与附件明确提示未转换，`.dash` 加密备份不支持 |
| 2FAS 明文/加密备份 | **新增，双向** schema 3/4，导出 4；TOTP/HOTP、分组 | 官方 2FAS 6.1.0 成功恢复加密输出并计算正确 SHA256/8 位/60 秒验证码；PyCryptodome 独立加密输入。图标、备注不导出 |
| Ente 明文 TXT/items JSON | **新增，导入两种、导出 TXT**；TOTP/HOTP/Steam、标签、备注、收藏 | 官方 Ente 4.4.27 成功恢复 TXT 并计算正确验证码；使用原生 `codeDisplay` 与 `otpauth://steam` |
| Ente 加密 JSON | **新增，仅导入** v1 | 18 组 libsodium 独立向量、64 MiB KDF 独立备份、错误密码/篡改/超限检查。支持最高 256 MiB、32 轮，内存×轮数不超过 4 GiB；更高参数需先在 Ente 导出明文 |
| Bitwarden Authenticator JSON | **新增，双向** TOTP/Steam、收藏 | 官方 2025.1.0（466）恢复并计算正确验证码。原版不支持 HOTP、备注、分组；不受支持记录会提示跳过 |
| Bitwarden Authenticator CSV | 导入原生 CSV；导出中转 CSV | 修复原生六列表头、九列数据的兼容；校验额外发行方/周期/位数。导回验证器必须选 JSON |
| Aegis JSON | 导入明文/加密，导出明文 | 官方 Aegis 3.4.3 恢复并计算正确验证码；独立 Scrypt/AES-GCM 加密输入。未知类型及错误参数提示跳过，Scrypt 参数有资源边界 |
| OTP URI TXT / Google 迁移二维码 | 双向标准 URI；Google 迁移链接仅导入 | 解析/二维码/分片/冲突设备测试。不是所有特殊 OTP 都适用于所有接收方；向 Ente/2FAS 迁移优先专用格式 |
| Stratum / Authenticator Pro | 仅导入 JSON、加密、TXT/HTML | 既有结构测试，尚无这一轮原版恢复验收 |
| Steam maFile | 仅导入验证码密钥 | 既有解析测试；不是 Steam 完整登录/交易确认数据迁移 |
| 密码键盘 CSV | 仅导入 | 既有列映射测试，缺少原版真实样本验收 |
| CXF JSON | 双向可映射凭证 | 编解码、字段检查；不代表所有 CXF 消费者均兼容 |
| CXF 系统直传 | 取决于系统和服务提供方 | 仍缺实际两应用系统互传验收，不作为已验证路径推荐 |

## 实测中发现的区别

**CSV 被接受并不保证密码不变。** Bitwarden 官方 CSV 解析器会把引号包围的密码内部 CRLF 换成 LF。
在本轮 9 个 CSV 路径中都复现了该行为；RosettaPass 导出的 CSV 本身保留原始字符。
应用在密码含 CR 时提示选择 JSON/KDBX。普通密码的首尾空格在上述官方解析器中保留。
JSON、加密 JSON 和 1PUX 的同一特殊字符密码逐字一致。

**验证器 CSV 与 JSON 的用途不同。** Bitwarden Authenticator Android 的原生导出 CSV 包含未命名的额外
发行方/周期/位数列，原版导入则使用 JSON。仅对该精确表头兼容九列记录，额外元数据矛盾时报错；
其他 CSV 仍严格校验列数。

**不猜测未知验证码类型。** Aegis 未知类型不再落入 TOTP 默认分支；新格式对不支持的类型提示跳过，
错误密钥或数据结构拒绝导入。OTP 不只比较条数，还应核对密钥、算法、位数、周期和 HOTP 计数器。

**额外 CSV 列可追溯。** LastPass、NordPass、Dashlane 的非空未知列保留为带来源前缀的隐藏文本字段，
并提示映射。导出到不能存这些字段的格式时，逐项检查仍会报告损失。

## 本轮验收结果

- 应用 JVM 74 项、kotpass JVM 11 项通过；包括独立加密输入、全部可导出格式、异常列数/未知类型/参数超限。
- 原版验证器恢复后实际验证码核对 4 项通过：2FAS 6.1.0、Aegis 3.4.3、Ente 4.4.27、Bitwarden Authenticator 2025.1.0。
- R8 release 的九种新样本导入、错误密码重试、SAF 保存和字段核对通过。
- 既有浏览器、Google 迁移二维码、重复记录与旋转 3 项 release 回归通过。
- Bitwarden 官方解析器 13 条路径核对完成：12 种导出产物及共享的 Proton 原生输入。
  CSV 特殊换行差异如上，不计作逐字保真。
- Debug 启动及安全窗口设备测试 2 项通过；Debug/Release 构建成功，Lint 0 错误、31 警告，没有新增生产依赖。

本轮设备为隔离的 API 32 x86_64 模拟器。正式发布签名尚未配置，交付 APK 使用本机测试签名。
Release 安装包 6,552,155 字节（6.249 MiB），比上一版增加 16,384 字节；包含四种 ABI。
测试样本和测试依赖没有进入正式 APK。SHA256：
`b8d2ba560d66c4d74242321acc94d2b8fd69290a194c9820e90953889ead8bcf`。

## 复现和证据文件

```powershell
./gradlew.bat :app:testDebugUnitTest :kotpass:test :app:lintDebug :app:assembleDebug :app:assembleRelease
./gradlew.bat -Pe2e :e2e:assembleDebug :e2e:assembleDebugAndroidTest
node tools/verify-official-importers.cjs
```

官方解析器脚本需要从 npm 获取 `@bitwarden/cli@2026.11.1`，解压到 `build/compat-sources/package`，
在该目录执行 `npm install --ignore-scripts`。脚本固定核对 `build/bw.js` 的 SHA256：
`5fdd56c7497a68ef3ec782f709df6409eae9167e5babdd65747cf02e394068d3`。
只将 CLI 最终 `main()` 调用替换成导出解析器类，不改解析实现，不连接账户或写入密码库。

- `InteropCorpusTest` 为每个可导出文件格式生成公开合成输出，供外部解析器/原版应用读取。
- `NativeFixtureImportTest` 读取独立 Python 生成的原生格式；`EnteCryptoTest` 读取 libsodium 密文。
- `tools/generate-native-fixtures.py` 和 `tools/generate-ente-vectors.py` 可重新生成测试资源。
  PyNaCl、PyCryptodome 仅用于开发验证，没有增加生产依赖。
- `ReleaseWorkflowTest#expandedNativeBackupsImportAndConvertThroughReleaseUi` 经分享 URI 输入九种样本，
  测错误密码重试、预览、真实 SAF 保存，用 Android JSON 独立检查实际输出的密码或 OTP 参数。
- `NativeAuthenticatorTest` 只在 `nativeAuth=true` 时操作隔离模拟器中已恢复的合成账号，独立 Java HMAC
  使用设备时间计算验证码；导入前的原版设置/恢复步骤见 [e2e/README.md](../e2e/README.md)。
- 日志位于忽略目录 `build/expanded-final-build.log`、`build/official-importers-final.log`、
  `build/native-auth-final.log`、`build/expanded-release-final.log`、`build/expanded-release-regression.log`、
  `build/expanded-debug-startup.log`；失败尝试另存，不计入通过结果。

## 格式依据

实现参考格式和公开解析行为，未引入各厂商 SDK 或完整应用代码：

- [Bitwarden clients](https://github.com/bitwarden/clients/tree/51b9d34dd2ec973aa33ec74bdf8143edf4698fb2/libs/importer/src/importers)：经理软件 CSV/Proton JSON 结构与样本。
- [Bitwarden Authenticator Android](https://github.com/bitwarden/authenticator-android/tree/1fa1322827a4fefc1cac4666402e6ef3b4aceded)：JSON 模型、原生 CSV 输出、TOTP/Steam 导入约束。
- [2FAS Android](https://github.com/twofas/2fas-android/tree/4ad83b2b94967993db55dd36dcb2e258646eb7b6)：schema 3/4、256 字节 salt、PBKDF2-SHA256/AES-GCM 和 reference 校验值。
- [Ente](https://github.com/ente/ente/tree/bfdc3fb93ff9e241eee855726ec35744fac9bc08)：codeDisplay、原生 Steam URI、Argon2id 参数及 v1 加密容器。
- [libsodium secretstream](https://doc.libsodium.org/secret-key_cryptography/secretstream)：单消息格式；实现使用现有 Bouncy Castle 的 ChaCha/Poly1305 和现有 Argon2Kt，独立 PyNaCl 向量覆盖历史 padding 与 TAG_MESSAGE/TAG_FINAL。

## 下一步按价值排序

1. ARM64 真机，尤其用户的 vivo X100 / Android 17：debug/release 启动、SAF、扫码、原生 Argon2、大库内存。
2. Bitwarden / 1Password / Proton / NordPass / LastPass / Dashlane 原版账号沙箱的双向恢复；目前官方解析器不能代替账户验收。
3. Passkey 实际网站登录与 CXF 两应用互传，覆盖算法、PRF/blob 和不可迁移密钥边界。
4. 大库取消、提供方断开、写入失败和分享缓存有效期已补充到 [1.2.1 验证记录](operation-lifecycle.md)；真实低内存、磁盘耗尽与 ARM64 大库性能仍需专项验收。
5. 基于真实但脱敏的原生样本，扩充身份、SSH/Wi-Fi 等类型和其他加密容器；先补数据模型与损失报告，再开放格式入口。

目前没有连接 vivo X100，不宣称已完成该机型/Android 17 的验收。MDBX 仍按用户要求排除。
