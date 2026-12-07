# Material 3 Expressive 界面（1.3.0）

本轮由新的 Claude Code 会话重新设计并实现。首页、工作台、设置、格式选择及迁移相关弹窗使用原生 Material 3 Expressive 组件、图形插值和弹簧过渡。配色仍从主题读取，已有 Monica 配色、自定义颜色、调色、日夜、OLED 纯黑和应用内 DPI 设置继续可用。

## 主要变化

- 首页以文件导入为主操作，四个常用来源使用不同图形。二维码、CSV 映射及系统接收在下方“更多导入通道”，页面可滚动。
- 导入后用连接图形串起来源与目标，接着显示记录选择、核对和报告。切换目标时，连接图形旋转并变形，目标内容同步过渡。
- 底部使用原生 `SplitButtonLayout`：左侧“转换并保存”打开系统另存为，右侧箭头“更多导出方式”包含“保存到下载目录”和“分享文件”；旁边有直接分享按钮。
- 格式页与迁移向导使用连接式切换按钮；格式行可展开，选择和展开时改变图形及颜色。
- 设置页显示完整宽度，分为迁移工作流、隐私与会话安全、外观。调色子页保留返回路径，子页切换有方向过渡。
- 记录检查、编辑、字段合并、CSV 映射、密码弹窗和 OTP 工作区使用一致的标题层级与控件。进度使用图形加载指示器和波浪进度条。

## 动画机制

`MaterialExpressiveTheme` 使用 `MotionScheme.expressive()`；空间移动和颜色效果分别读取对应的 motion specs。

`ExpressiveShapes.kt` 通过 `androidx.graphics.shapes.Morph` 在 `MaterialShapes` 的 Cookie、SoftBurst、Clover、Sunny、Gem 等轮廓之间插值。容器在按下时改变圆角，图标同步变形；首页背景有缓慢形变。原生按钮及图标按钮使用 expressive `shapes()` API，实际按压会改变轮廓。

首页与已导入工作台、主标签、QR 页面、设置子页、向导步骤、OTP 账号及显隐状态使用 `AnimatedContent` / `AnimatedVisibility`。移动、缩放、透明度和内容尺寸变化由同一 motion scheme 驱动。

## 设备证据与复现

设备为专用 MuMu Android 15 / API 35 / x86_64；仅通过 ADB、instrumentation、UiAutomator 操作。所有数据均为合成样本。

- `ConverterUiTest` 与 `AppearancePreviewTest`：6 项通过，包括真实 Monica ZIP 导入、选择、导出回读、格式搜索、日夜/调色/DPI、全宽设置和 320dp / 1.5 倍字体布局。
- `captureActualImportTransition` 按住并释放真实导入按钮，用 Compose 测试时钟每 48ms 采样，保存按压轮廓和导入过渡。采样用来检查动画状态变化，不是帧率或性能测量。
- 图像来自非导出的 debug 测试 Activity；生产窗口的 `FLAG_SECURE` 与悬浮窗保护保持启用。
- 本地帧：`build/m3e-preview/ui-preview/motion-press-*.png`、`motion-import-*.png`；实际帧合成：`build/m3e-preview/press-and-import.gif`。
- 设置截图：`build/m3e-preview/appearance-preview/`。测试日志：`build/m3e-compose-final.log`、`build/m3e-debug-device.log`。

验收发现并修正了提示条覆盖导出按钮的问题：提示条按实际测得的底栏高度上移，包含后台返回后的定位断言。报告验收等待 MediaStore 发布的新文件并读取内容，不依赖短暂提示文字。

OTP 账号卡片可以继续完成退出动画，但关闭显示或切换账号时，二维码与验证码立即移除。`OtpWorkspaceUiTest` 在第一帧检查敏感内容已消失；修改前可稳定检出验证码残留。

R8 release 工作流、第三方恢复、云端 API 32/35 和真机的结果分别记录在 [实施与验收](implementation-status.md)，不以 Compose 预览测试替代。

## 自动化入口

设置行的标题和当前值是不同节点。查找标题后，在同一行核对当前值。
导入后的二维码和 CSV 入口在“追加合并”菜单；“保存到下载目录”在“更多导出方式”菜单。
选择器关闭后再断言目标格式；首屏以下的控件先滚动到可见区域再点击。
UI 自动化不应依赖裁切文本的边缘坐标或单次滚动事件。
