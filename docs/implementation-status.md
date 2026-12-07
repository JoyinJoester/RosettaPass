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

## 本地验证

本次仅使用专用 MuMu 索引 2（RosettaPassAcceptance，Android 15/API 35，x86_64）及合成数据。
只用 ADB、instrumentation、UiAutomator 操作 Android，不使用电脑鼠标，不触碰索引 0 或其他模拟器。

- JVM：97 项通过；kotpass：11 项通过。
- lintRelease：0 错误、42 条建议，依赖更新/版本目录等建议仍保留。
- 独立 PyKeePass：附件字节、标签、历史版本及 UUID 一致。
- Bitwarden 官方 2026.11.1 解析器：14 条检查通过，包括既有 13 条格式路径和原生身份与 SSH 字段，脚本 `tools/verify-official-importers.cjs`。
- 独立 Python ZIP/JSON：1PUX 同名附件的不同字节、Document 引用、路径和大小校验通过，脚本 `tools/verify-attachment-export.py`。
- MuMu debug：原有 11 项通过，含下载落盘、CSV 特殊字符、队列失败继续、撤销、跨页面清空、过期清空、过期导出审查拒绝及有损导出保留未保存标记；另增加标签逐行输入 UI 回归，1 项通过。
- 最终 R8 release：后台锁定/系统 PIN 解锁、原版 KeePassDX 4.5.9 打开转换后的 KDBX 两项通过。KeePassDX 使用接收端正常 ACTION_VIEW 临时读取授权；核对两条标题与用户名，不替代其 SAF 选择器路径。
- R8 release 14 项工作台回归全部通过（496.875 秒）：编辑/撤销/向导/OTP、CSV 模板、字段合并、语言/隐私、连续分享、Monica 加密、外观、Google 二维码、浏览器、慢读取取消、相机生命周期、一万条凭证、下载报告及九份原生备份。
- 随后的来源核算补丁增加 Proton 附件/降级计数和被跳过 Bitwarden 记录的历史计数；新包的原生备份、下载报告、系统锁定、KeePassDX 四项复核通过（294.628 秒）。标签编辑修正后的最终 release 编辑/撤销/向导/OTP 回归通过（31.466 秒）；这组结果属于 UI 重设计前的基线，新界面需重新验收。
- MuMu 原生另存为仍失败；KeePassDX 自身的文件选择器同样因未取得 URI 权限失败，保留失败日志。

本机测试签名 APK：6,638,171 字节（6.33 MiB），四种 ABI；v2/v3 签名通过，没有网络及存储权限。
最终标签编辑修正产物 SHA256：`ab3f0942721aabcf5f02a6626a93c8623bad52f6fd226d0ca9e29ffc8aefc6ea`。

验收脚本：`tools/run-release-e2e.py`，默认 14 项工作台 + 5 项 SAF，用 `--serial` 指定专用设备，
检查实际测试结果而非 ADB 退出码。CI 对 API 32/35 分别运行 debug 和 R8 release，
并使用固定版本的 Bitwarden 官方解析器、PyKeePass 和独立 ZIP/JSON 验证。
所有密码、OTP、附件与账号样本均为合成数据；正式发布签名未配置。

远端基线 [CI 47778862486](https://github.com/JoyinJoester/RosettaPass/actions/runs/47778862486)：
构建/JVM/lint/官方解析器/独立附件检查通过，API 32 与 API 35 debug 设备测试通过；
release API 32 有 12/19 项失败，API 35 有 10/19 项失败。大多为滚动后未点击到按钮、控件被裁切、设置切换时序，以及目标格式选择未生效。
已据失败 XML 修复滚动稳定性和可见控件定位；新自动化在 MuMu 320dp 的编辑、外观/DPI 与下载三项通过。
云端尚需重跑，不能视为完整验收通过。首轮 UI 已被用户否定，正在由新的 Claude Code 会话重新设计真正的 M3E 界面。
首次云端运行暴露的旧 SDK `tools` 包和测试模块 SDK 版本不一致问题已修正，不依赖本机 SDK 缓存。

本地证据：

- `build/workbench-final-release/instrumentation.log`：14 项 release 完整回归。
- `build/workbench-mumu-delivery-verification.log`：来源核算修正后的四项复核。
- `build/workbench-mumu-editor-tags.log`：标签换行输入设备测试。
- `build/workbench-mumu-editor-release.log`：最终 release 编辑/撤销/向导/OTP 复核。
- `build/workbench-mumu-debug-final.log`：debug 11 项。
- `build/workbench-mumu-keepass-native.log`、`build/keepass-permission-diagnostics.log`：KeePassDX SAF 失败。
- `build/workbench-mumu-release-regression.log`：原生 CreateDocument 失败。
- `build/workbench-apk-check.json`、`build/workbench-apk-signature.txt`：体积/权限/ABI/SHA256 与签名。

检查 crash 缓冲未发现 RosettaPass 崩溃；MuMu 的 `app_process` / `uiautomator` 辅助命令退出时有 SIGSEGV，
不能把该环境的日志说成完全无崩溃，也不能将它误记为 RosettaPass 闪退。

## 交付约束

正式签名从 `ROSETTA_KEYSTORE`、`ROSETTA_STORE_PASSWORD`、`ROSETTA_KEY_ALIAS`、`ROSETTA_KEY_PASSWORD` 环境变量读取。
四项应作为受保护的发布环境配置；密钥和密码不入库。未配置时 release 保持 unsigned。
本地验收 APK 使用 Android 测试密钥，不能冒充正式发布签名。

MuMu 原生 CreateDocument 的 URI 授权失败保留为环境限制；新增“保存到下载目录”通过 MediaStore 创建、回读核对后发布文件，无新增存储权限。
此替代入口的成功不能抹去原系统选择器保存失败。标准 Android SAF、ARM64 真机、外部账号恢复与光学扫码分别记录。
