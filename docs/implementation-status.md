# 1.3.0 迁移工作台实施与验收

范围沿用 2026-12-07 产品审查的十五个工作包。MDBX 按用户要求排除。
这是实现清单，不是“所有厂商的所有版本均可无损迁移”的承诺。

| 工作包 | 本次实现 | 边界或待验收 |
| --- | --- | --- |
| P0-1 来源核算、整批导出核对 | 实际输出按完整字段多重集核对，检查重复数量和一对多拆分；Monica、KeePass、1PUX、Bitwarden、Proton、浏览器/管理器 CSV、CXF、2FAS、Ente、Aegis、Stratum 等来源核算 | 未知归档内容、损坏 CSV 等使 `sourceAccountingComplete=false`，不能推断原库没有其他内容；CXF 的原始条数与拆分后导入条数可以不同；目标恢复另验 |
| P0-2 替换/清空与格式范围 | 外部文件追加/替换/取消；未保存清空确认；格式覆盖仅限当前选择；成功替换可撤销 | 清空故意不可撤销；进程结束清除 RAM |
| P0-3 CXF 共用主管线 | 共用有上限的文件/密钥读入、解密、冲突、取消与批量输出核对；界面标实验性 | 仍缺两个真实应用间的系统互传验收 |
| P0-4 后台保护、任务与结果状态 | 设备锁屏验证、返回时超时清空、进程中断提示、分享 5/15/60 分钟；清空覆盖 Main/CXF 全部待处理数据；区别保存与发起分享 | 不持久化凭证、不提供磁盘任务恢复；文件选择器有明确豁免；运行中的系统交付结束后才能清空 |
| P0-5 构建发布与设备验收 | 仓库 CI、API 32/35 模拟器矩阵、环境变量正式签名入口、APK 体积/权限/ABI/SHA256 检查；MuMu 验收 | 本机 APK 是测试签名；CI 远端运行、ARM64 vivo X100/Android 17 需单独确认 |
| P1-1 向导、推荐及设置 | 三步向导、来源导出指引、保守目标建议；保留用户目标选择；语言/默认目标/隐私设置复用 Monica 设置组件 | 菜单随厂商版本变化；原有 Monica 调色、日夜、DPI 继续使用 |
| P1-2 CSV 映射与模板 | 编码、分隔符、表头、逐列映射、掩码样本；模板仅保存映射配置 | 最多 100 列、100,000 行；未知非空列提示忽略；不得把模板名称当密码输入 |
| P1-3 批量队列 | 最多 100 文件，逐个处理、解密暂停、错误重试、取消暂停；失败保留此前成功结果 | URI 只在当前内存会话可用 |
| P1-4 编辑与整理 | 编辑标题/账号/密码/网址/分组/备注/自定义与结构化字段；标签、批量分组/标签、筛选全选/反选、一步撤销 | 附件内容和历史版本仅保留及审计，不提供二进制编辑器；不做密码保险库 |
| P1-5 字段合并 | 保留/跳过/替换外增加选择字段合并、只看未处理；多匹配禁止覆盖 | OTP、卡片、自定义字段、历史等按字段组选择，默认保留原值 |
| P1-6 迁移报告 | 匿名 JSON、可选标题；源格式与核算状态、逐项字段结果、当前选择是否通过实际输出校验 | 默认无凭证值、文件名和自定义字段名；生成校验不等于接收应用恢复成功 |
| P2-1 结构化类型 | 身份、地址、SSH、Wi-Fi、许可证模型；Bitwarden 原生身份/SSH，Proton 身份/SSH/Wi-Fi，NordPass 身份，1PUX 类别保留 | KeePass 用受保护扩展字段承载结构化数据，其他应用不会自动识别为原生类型；1PUX 字段 ID/名称按原样保留 |
| P2-2 附件、历史、标签、关联 | KeePass 附件/历史/标签双向；1PUX 引用附件导入，附件导出为关联 Document 记录，密码历史/标签；Bitwarden 密码历史；继续保留 Monica 原生关联逻辑 | 单附件 16 MiB、附件合计 32 MiB，内存中有界处理；1PUX 导出增加 Document 条目；其他厂商附件和通用关联转换未覆盖，原版 1Password 附件恢复未验，不宣称完整迁移 |
| P2-3 验证器迁移工作区 | 标准 TOTP/HOTP 二维码、账号分页、默认隐藏、临时验证码、逐账号确认；RFC 4226/6238 向量 | Google 专有二维码仍为导入；导出使用标准 OTP；Steam/Yandex/mOTP 使用原生备份，HOTP 不自动递增 |
| P2-4 Passkey/加密容器 | 保留既有容器能力；增加迁移后 ES256/RSA/Ed25519 私钥对原公钥的签名验证 | 真网站注册/登录、系统提供方、硬件绑定密钥不可用本机格式测试代替；Proton PGP 等尚不支持 |

## M3E 界面与本地验证（2026-12-07）

本轮新的 Claude Code 会话独立重新设计了界面。采用 `MaterialExpressiveTheme`、`MotionScheme.expressive()`、`MaterialShapes` 与 `Morph`，并更新主导航、工作台、设置及相关弹窗。设计与动效说明见 [UI 记录](ui-redesign.md)。

仅使用专用 MuMu 索引 2（RosettaPassAcceptance，Android 15 / API 35 / x86_64）及合成数据；
通过 ADB、instrumentation、UiAutomator 操作，不使用电脑鼠标。

| 检查 | 结果与范围 |
| --- | --- |
| JVM | app 97 项通过；kotpass 11 项基线通过，模块未改动 |
| 构建与 lint | debug、R8 release 与测试包构建成功；lint 0 错误、47 条警告，未将警告算作已清零 |
| Debug 设备 | 12 项通过：启动、取消、分享 provider、队列、CSV、编辑、过期清理、下载回读等 |
| 界面与外观 | 6 项通过：实际 Monica ZIP 导入/导出回读、搜索、按压与导入逐帧采样、日夜/调色/DPI、设置全宽、320dp / 1.5 倍字体、提示条与导出按钮不重叠 |
| OTP 首帧隐藏 | 1 项通过；修改前可检出切换账号后验证码仍留在退出动画，修改后首帧即移除二维码与验证码；动画只保留非敏感卡片内容 |
| R8 常规工作台 | 14 项完整回归中 13 项通过；唯一失败是随后已修正的 OTP 退出动画首帧检查，最终包单独复测该流程，结果见下文 |
| 独立格式基线 | PyKeePass 检查附件字节/标签/历史/UUID；Bitwarden 官方 2026.11.1 解析器 14 条检查；独立 ZIP/JSON 检查 1PUX Document 引用与附件字节。格式代码未因界面重设计而修改 |

完整 R8 回归包含连续分享后回读旧 URI、清空后撤销读取、下载文件与匿名报告实际内容、九份原生备份、一万条记录、Monica 加密、浏览器特殊字段、Google 二维码、相机生命周期、慢读取取消、CSV 模板、字段合并、语言与外观持久化。不能将这些结果解释为每个厂商都已原生恢复。

验收发现的界面缺陷已逐项修正：提示条按真实底栏高度上移，不再遮挡底部分享按钮；OTP 退出动画即时撤销敏感内容；浅色海洋蓝等主题下状态文案与快捷卡片副标题改用高对比度主题色 token；已导入工作台英文迁移向导按钮文案与首页统一为 "Migration guide" 并支持换行；条目筛选底栏补充 `imePadding()` 避免键盘遮挡搜索结果。报告检查等待 MediaStore 的已发布文件并读取内容，避免以短暂提示代替成功证据。

随后根据反馈进一步大幅精简了首页、已导入工作台、格式页与设置页的信息密度（去除冗余标语、嵌套卡片、重复计数、长段副标题与多余筛选条），并在“隐私与会话安全”新增默认开启、可即时开关的“防截屏保护”开关（动态控制 `FLAG_SECURE`，无需重启，已补 `StartupTest.screenshotProtectionToggleUpdatesSecureFlagLive` 实测验证）。

随后围绕“MonicaPass 离线辅助工具”定位完成二次精简与功能扩展：
- 重构「查看并勾选」：单行搜索框、类型不足两种时自动隐藏类型筛选条、合并批量操作进单行轻量栏与溢出菜单、无编辑记录时隐藏撤销按钮、去除无意义的密码掩码胶囊与每行底栏，列表单屏可见条数大幅提升。
- 重构「重复与冲突」：去除重复文件名与免责段落、新增安全的一键「全部替换」全局策略、以 1 排 4 选 1 M3E 连接式分段条取代两排大药丸、替换内部字段术语并加大列表底部留白避免被确认按钮遮挡。
- 底部 Dock 新增第 2 个 Tab「工具」：提供离线「重复项清理」「备份差异对比」「备份校验与重加密」「导入前体检」四项 MonicaPass 互补工具（均纯内存运行，支持撤销与一键带入工作台导出），补齐 `VaultToolsEngineTest` JVM 单测。

随后新增三项 MonicaPass 离线高阶辅助工具并复用 Monica 原生组件（`SettingsSection` 分组、`MonicaSlider` 滑块、零权限 `MediaStore.Downloads` 与 `ShareExportCache`/`FileProvider`）：
- 「分组拆分与批量整理」（`BatchOrganizeSplitPage`）：按分组/标签一键拆分子库进工作台导出、批量精简登录路径与跟踪参数、主域名美化空标题/纯网址标题，以及全库批量重命名或删除标签（支持撤销）。
- 「门限分片与还原」（`ShamirSplitToolPage` + `ShamirSecretSharing`）：纯离线 GF(256) Shamir M-of-N 分片（AES 不可约多项式 `0x11B` + 生成元 `3` + CRC32 校验，`rp-sss-v1:...`），支持二维码与 Android 13+ `EXTRA_IS_SENSITIVE` 剪贴板标记。
- 「应急恢复卡与加密分享」（`EmergencyAndShareToolPage` + `EmergencyKitPdfGenerator` + `EncryptedShareSnippet`）：离线生成可打印 A4 PDF 恢复卡（手写主密码区、关键账号清单、2FA 恢复二维码网格）与口令加密密文（PBKDF2-HMAC-SHA256 210k + AES-256-GCM + GZIP，`rp-share-v1:...`），支持离线解密直接导入工作台。
- 工具主页按 `数据清洗与整理`（3 项）与 `备份与灾备`（4 项）重新分组，并同步修复 `AppearanceSettingsTest`、`OtpQrImportTest` 与 `ReleaseWorkflowTest` 筛选动画竞态。

- 「备份差异对比」重构（`BackupDiffSplitScreen.kt`）：直接复用 Monica `DatabaseManagerScreen` 的左右双栏分屏架构（支持分屏/单栏一键切换、触摸激活焦点栏高亮、`settingsSectionItemShape` 分段列表、左右栏独立搜索与排序、长按多选、点选条目弹出字段级并排对比 Sheet、支持一键载入当前工作台备份，以及 Monica 风格底部操作栏一键导入增量或所选条目）。

- 进一步补全离线闭环能力：双栏对比新增跨栏复制（复制到右栏/复制到左栏）、整栏导入工作台导出、双库无损合并（保留新备份并补回仅旧有条目）与分组/标签搜索；Shamir 分片新增「可裁剪 A4 纸质分片卡 PDF」（虚线裁剪框 + 独立二维码 + 备用文本 + 手写保管栏），并在 Shamir 还原与加密密文解密页复用 `OtpCameraScanner` 与 `OtpQrImageDecoder` 打通「相机扫码 / 相册识图」全流程；分组拆分新增「未分组条目」子库入口，并补齐 `ToolsScreenUiTest` 自动化界面测试。

- 新增内置「CSV 整理与 CXF 导入」工具（`CsvVaultStore.kt` + `CsvOrganizerScreen.kt` + `CredentialExportActivity.kt`）：
  - 支持打开任意 CSV/TSV 文件、直接粘贴表格文本或从工作台载入，自动识别编码/分隔符及中英文列映射；支持一键去重、精简网址与标题、批量设分组、新增/逐条编辑/删除记录。
  - 采用 AndroidKeyStore 硬件密钥 AES-256-GCM + GZIP + AAD 加密持久化存储多个命名 CSV 整理库至应用私有目录（磁盘零明文、零新增存储权限）。
  - 支持一键标记「CXF 导入 Monica」（自动加密保存、载入内存并更新系统 CXF 导出源副标题）；在 `CredentialExportActivity` 中同步支持列表选择或自动载入已加密暂存的 CXF 就绪 CSV 库，即便切换应用期间后台进程被回收也能直接通过 CXF 确认发送给 MonicaPass（仍需用户显式确认，未实测双应用真机 CXF 握手）。

本机最终测试签名 APK：6,900,315 字节（6.58 MiB），包含 arm64-v8a、armeabi-v7a、x86、x86_64；
没有网络及存储权限，v2/v3 签名（Android 调试密钥本地测试签名，同时输出至 `app/build/outputs/apk/release/app-release-local-test.apk` 与 `build/deliverables/RosettaPass-1.3.0-m3e-local-test.apk`）。SHA256：`30698825b93c36118b7b216f41a42d6da664ddeca61a86d7532f92150d29d7e1`。
验证记录：JVM 单测 107/107（含 `CsvVaultStoreTest` 磁盘零明文与篡改校验）通过、`lintRelease` 零错误通过、`assembleRelease`（R8）通过；专用 MuMu（`127.0.0.1:16448`）全量 debug instrumentation 34/34（含 `ToolsScreenUiTest` 3/3，覆盖实机 AndroidKeyStore 加密保存与 CXF 就绪载入）通过，R8 release 冷启动 340ms，CSV 整理页实机截屏检查无异常，logcat 无 RosettaPass 崩溃或 ANR。

此前 [CI 47795661353](https://github.com/JoyinJoester/RosettaPass/actions/runs/47795661353) 中 `verify` 通过，但暴露了三类问题：`OtpWorkspaceUiTest` 在小屏模拟器的冻结时钟滚动报错、已导入工作台英文按钮文案不一致（"Guide" 与 "Migration guide"），以及 `Inspect & Select` 搜索键盘弹起后点击卡片下半部被遮挡。本次已一并修正，并在 MuMu 上复测通过 `OtpWorkspaceUiTest` + `ConverterUiTest`（6/6）及定向 R8 release 回归（3/3）；云端 API 32/35 将在新提交推送后重跑验证。

本地证据：

- `build/m3e-otp-fix-build.log`：最终构建/lint。
- `build/m3e-debug-device.log`：12 项 debug。
- `build/m3e-compose-final.log`：6 项界面；`build/m3e-preview/`：截图与真实采样帧 GIF。
- `build/m3e-otp-first-frame-before.log`、`build/m3e-otp-first-frame-after.log`：首帧缺陷及修复回归。
- `build/m3e-release-full/instrumentation.log`：首次 14 项中的两项失败，保留证据。
- `build/m3e-snackbar-debug-fix.log`：连续分享与下载报告两项修正后通过。
- `build/m3e-release-final/instrumentation.log`：13/14 项通过，OTP 动画失败随后修复。
- `build/m3e-apk-check.json`、`build/m3e-apk-signature.txt`：体积/权限/ABI/SHA256 与签名。

MuMu 原生 CreateDocument 仍有 URI 授权失败基线；KeePassDX 自身的文件选择器亦有相同失败。
下载/分享成功不能替代 SAF 验收。vivo X100 / Android 17 ARM64、真实网站 Passkey 登录、两个真实应用的 CXF 传输、原版 1Password 附件恢复均未实测。
MuMu 的 `app_process` / `uiautomator` 辅助命令退出存在 SIGSEGV 记录，不能将它误报成 RosettaPass 闪退。

## 交付约束

正式签名从 `ROSETTA_KEYSTORE`、`ROSETTA_STORE_PASSWORD`、`ROSETTA_KEY_ALIAS`、`ROSETTA_KEY_PASSWORD` 环境变量读取。
四项应作为受保护的发布环境配置；密钥和密码不入库。未配置时 release 保持 unsigned。
本地验收 APK 使用 Android 测试密钥，不能冒充正式发布签名。

MuMu 原生 CreateDocument 的 URI 授权失败保留为环境限制；新增“保存到下载目录”通过 MediaStore 创建、回读核对后发布文件，无新增存储权限。
此替代入口的成功不能抹去原系统选择器保存失败。标准 Android SAF、ARM64 真机、外部账号恢复与光学扫码分别记录。
