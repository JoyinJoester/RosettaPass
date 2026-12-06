# Monica 外观页面、配色微调与 DPI

2026-12-06。

## 当前实现

全部配色来自 Monica，已移除 Rosetta 草木绿和之前的自定义色值修正。
保留 Monica 的原始颜色生成、纯黑层级及动画算法。

- **18 项配色**：默认、6 套经典、6 套莫奈、4 套 Catppuccin、自定义；无 Plus 门槛。
- **默认配色**：Android 12+ 随系统壁纸取色，旧系统使用 Monica 原始紫色。
- **配色微调**：再次点选当前配色，打开 Monica 原版面板；支持原色/柔和/鲜明/单色、
  反转色相、主要颜色、-100%～100% 对比度、实时预览、保存/取消、恢复默认。
  每套配色分别保存微调；取消不会写入。
- **自定义配色**：自定义项 → 再次点击 → 种子颜色。五类种子色和 HEX/HSV 取色器直接移植；
  可以调整主色、辅助色、第三色、中性色和中性变体，预览后应用。
- **DPI/界面缩放**：直接复用 Monica 的面板、滚轮滑块及密度计算，显示范围 90%～130%。
  Monica 的显示 100% 对应系统密度 90%；例如系统 440 DPI 时显示 396 DPI。
  拖动实时预览，松手保存，支持恢复默认。只改本应用，不改系统或键盘设置。
- 保留系统/白天/夜间、Amoled 纯黑；主页面和系统凭证导出页统一应用配色与缩放。
- 原 ROSETTA 配色和启用的旧动态色开关迁移为 Monica DEFAULT；原有经典预设继续保留。
- 恢复默认清空所有外观、微调、自定义种子色、缩放设置，保留暂存凭证。

## 移植与包体积

页面和组件按源码移入，仅适配包名、状态绑定、导航、安全区、资源和少量无障碍语义。
底栏选中文字使用 onSurface，避免修改 Monica 灰色主题的色值。
引用和许可记录：`third_party/monica-theme/README.md`。

Monica 使用的 Material 1.11.0 颜色算法仅移入 16 个必要 Java 类；没有引入整套
Material Views。仅移入 7 个本页实际使用的扩展图标，不重新依赖整个扩展图标库。
外观通过 IO 队列串行提交，磁盘写入成功后再发布状态，支持显示选中后立即强停再启动。

## 验证

- `build/monica-full-tests-build.log`：debug、androidTest 和 app JVM 测试构建。
- `build/monica-full-device.log`：8 项设备测试通过，包含真实页面切换、微调保存/取消、
  主色取色器、自定义种子色、DPI 和 Activity 重建、恢复默认以及原转换/启动回归。
- 全部 18 配色 × 明暗/纯黑 × 对比度极值的对比度与错误色语义检查通过。
- `build/monica-full-small-device.log`：实际 320dp + 系统 1.5 字号下操作通过，含微调和 DPI 面板。
  测试后恢复模拟器原密度和字号。

连接设备为 MuMu API 35 x86_64。vivo X100 / Android 17 未连接，不能据此声称真机通过。

### 预览半屏问题

旧截图测试把 Scaffold 固定为 320dp/400dp，底部面板却占整个 Android 窗口，
因此截图右侧有黑区。已移除测试宿主固定宽度；窄屏通过模拟器真实密度控制。
新增断言验证预览和真实 MainActivity 设置页（调整 DPI 后）宽度等于窗口宽度。
`build/monica-full-viewport-device.log` 两项真实页面测试通过。

### 最终构建与 release 验证

- 30 项 app JVM 测试通过，含 Monica 的原始 InterfaceScale 边界/映射测试。
- `build/monica-full-final-build.log`：debug/release 构建成功，lint 0 errors（26 warnings）。
- `build/monica-full-release-restart.log`：R8 release 实际点击日夜、预设、配色风格、DPI，
  强停后重启全部保留，并恢复默认成功。
- `build/monica-full-release-device.log`：加密 Monica 分享导入、坏文件保护、导出接收并核对内容通过；
  同次运行的外观测试曾因选中单选行不暴露 clickable 被测试定位误判，已改用实际触摸，见上一个最终通过日志。
- `build/monica-full-preview-final.log`：最终全窗口预览通过；真实 MainActivity 全宽测试见上节。
- release **6,277,494 bytes（5.99 MiB）**；
  debug **22,742,548 bytes（21.69 MiB）**。
- release SHA-256：`3e8aeac30e00407af66563fefc9037c44f3f2c326e8a7a1e98db582598cb51d9`。
- release 使用本机测试 keystore 签名，可安装验证；不是正式发布签名。

安装包：`app/build/outputs/apk/release/app-release-local-test.apk`。
全窗口截图：`build/monica-full-preview-final/overview.png`（配色、扩展配色、微调、DPI）。
