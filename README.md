# StudyMask · 屏幕遮罩与自动滑动（v0.2.0）

原生 Android 练手工程，已在 **一加 10 Pro（NE2210，Android 16 / API 36，1440×3216）** 上安装并实测。

v0.2.0 在 v0.1.0 的整屏黑色遮罩、通知栏控制、双击关闭基础上，加入了**独立运行的自动滑动**：

- 等待期间遮罩保持整屏纯黑，包括状态栏图标、底部手势条和通知栏。
- 到点后**不开孔，直接撤下整块遮罩**；等待页面显示后执行一次“上滑 → 停顿 → 原路下滑”，完成后恢复遮罩。
- **遮罩开关和自动滑动互相独立**：遮罩关着也会到点滑动；暂停自动滑动不会关闭遮罩；在自动滑动运行中关闭遮罩，下一轮仍会继续滑动。
- 主页面可调参数、显示倒计时和最近一次结果；通知栏有“遮罩开关 / 开始或暂停滑动 / 停止服务”三个按钮。

![screenshot](Screenshot.jpg)

## 直接使用

安装包：[dist/StudyMask-v0.2.0.apk](dist/StudyMask-v0.2.0.apk)。手机通过 USB 连接时：

```powershell
F:\platform-tools\adb.exe install -r StudyMask\dist\StudyMask-v0.2.0.apk
```

打开「屏幕遮罩实验」后，页面会自动启动前台服务并留下常驻通知。无障碍服务已在这台手机上为这个包开启；如果页面显示未授权，到「设置 → 无障碍 → 已下载的应用 → 屏幕遮罩 · 全覆盖实验」开启。

### 遮罩

- 主页面或通知栏的“开启遮罩 / 关闭遮罩”控制的是同一个逻辑状态。
- 遮罩开启时双击任意黑色区域可关闭；通知仍保留，可再次开启。
- 顶部下拉通知栏时，遮罩会自动让出，通知卡片和按钮可见；只收起通知栏会恢复遮罩。
- 启用无障碍服务时使用 `TYPE_ACCESSIBILITY_OVERLAY`，整块 1440×3216 纯黑；未启用时退回普通 `TYPE_APPLICATION_OVERLAY`，系统状态栏图标和底部手势条仍会留在上层。

### 自动滑动

1. 确认无障碍服务已连接，按需要开启遮罩。
2. 在“自动滑动参数”里改参数，点“保存参数”。
3. 点“开始自动滑动”（或通知里的“开始滑动”），切到要操作的页面。
4. 默认先等 **5 秒**，显示倒计时；到点后遮罩短暂让出，上滑一次、停顿、再下滑一次，随后自动恢复。
5. 主页面或通知栏均可暂停自动滑动；通知栏的“关闭遮罩”只动遮罩，不影响自动滑动。

其它行为：

- 首次点击“开始自动滑动”使用“首次延迟”；之后每轮结束，再等待“周期间隔”开始下一轮（与原 Python 脚本的等待语义相近）。
- 遮罩打开时：到点先撤下整块遮罩，默认多等 180ms 给页面显示，再注入手势；手势完成后恢复遮罩。
- 遮罩关闭时：照常注入手势，只是没有遮罩需要撤下。
- 遮罩被通知栏或自动手势暂时让出时，逻辑上仍是“已开启”；通知标题保持“已开启”，按钮仍是“关闭遮罩”。
- **遮罩让出原因用集合管理**：通知栏和自动手势可以重叠。例如手势结束但通知栏还开着，遮罩会继续等通知栏关闭后再恢复；手势结束时若用户已关闭遮罩，则不会擅自重新打开。
- 屏幕熄灭、锁屏、无障碍未连接或通知栏正打开时，该轮跳过，并在“最近一次”里显示原因；自动滑动保持运行，下一轮再试。
- 暂停请求若正好发生在一次手势途中，会让当前手势完成并恢复遮罩后再暂停，不截断触摸。无障碍断开或停止服务则强制清理，不会留下无人管理的悬浮窗。
- 进程被系统回收后重新创建服务时，默认恢复为“遮罩关闭、自动滑动已暂停”；用户参数会保留。

## 参数

| 字段 | 默认 | 允许范围 | 含义 |
|---|---:|---:|---|
| 周期间隔 秒 | 20 | 1–3600 | 上一轮手势结束并恢复遮罩后，等待多久开始下一轮 |
| 首次延迟 秒 | 5 | 0–600 | 点击“开始自动滑动”后，到第一轮手势的时间 |
| 中心 X % | 50 | 10–90 | 手势中轴线相对屏幕宽度的位置 |
| 中心 Y % | 58 | 20–80 | 手势中心相对屏幕高度的位置 |
| 滑动距离 % | 24 | 4–60 | 整段上滑（或下滑）的纵向距离，按屏幕高度百分比计；还会受中心 Y 约束，保证路径留在 5%–95% 高度内 |
| 单程时长 ms | 320 | 100–2000 | 上滑一次或下滑一次的持续时间 |
| 往返停顿 ms | 500 | 0–5000 | 上滑结束到开始下滑之间的停顿 |
| 让出等待 ms | 180 | 0–2000 | 撤下遮罩后，到开始注入手势前的等待 |

界面输入非数字时保存按钮不可用；超出安全范围时提示会在保存时自动收窄到可用范围；空字段也不会写入。

路径计算：中心 `(宽×X%, 高×Y%)`，半程 `高×距离%/2`。上滑从中心下方滑到上方，停顿后再沿同一竖线滑回下方。所有坐标取当前显示尺寸的像素，方向为竖屏测试时的方向。参数保存后对下一轮生效。

存储用 `SharedPreferences` + `StateFlow`，实现位于 `AutomationSettings.kt`；没有网络请求。当前这台手机里如果之前保存过参数会继续沿用；重新安装清数据后回到上表默认值。

## 工程结构

```text
StudyMask/
├─ app/src/main/kotlin/com/example/studymask/
│  ├─ MainActivity.kt                    入口，初始化参数存储
│  ├─ MaskService.kt                     前台服务：通知、逻辑遮罩、让出原因集合、自动滑动调度
│  ├─ MaskAccessibilityService.kt        无障碍全覆盖窗口、通知栏检测、dispatchGesture 手势执行
│  ├─ MaskOverlay.kt / MaskView.kt       WindowManager 窗口与纯黑双击 View
│  ├─ MaskRuntime.kt                     进程内 StateFlow 状态
│  ├─ AutomationSettings.kt              参数、归一化、路径几何、SharedPreferences 存储
│  └─ ui/
│     ├─ StudyMaskScreen.kt              主页面骨架、权限、实验说明
│     ├─ AutomationComponents.kt         自动滑动状态卡片、参数表单
│     └─ theme/Theme.kt                  Material 3 主题
├─ app/src/debug/                       仅 debug 包包含的 SwipeProbeActivity，滚动验证用
├─ app/src/test/                         AutomationSettings 单元测试
├─ dist/StudyMask-v0.2.0.apk             debug 签名安装包
└─ README.md
```

分层：

- **界面层**：Compose；直接观察 `MaskRuntime` 与 `AutomationSettingsStore.settings`，按钮只向 `MaskService` 发 `Intent` 动作或调用存储保存。
- **状态层**：`MaskRuntime` 中 `maskVisible` 表示用户意图，`maskMode` 表示此刻实际在屏幕上的遮罩模式（让出时为 `NONE`）；另有 `automationRunning`、`automationPhase`、`automationNextRunInMs`、`automationLastResult`。服务与无障碍服务都是同进程组件，状态通过 StateFlow 同步。
- **服务/调度层**：`MaskService` 是遮罩和自动滑动的唯一调度入口。自动滑动由 `SupervisorJob + Dispatchers.Main.immediate` 的协程循环驱动，暂停时取消等待；每 200ms 更新一次剩余毫秒供倒计时显示。
- **窗口/手势层**：`MaskOverlay` 只管加/删窗口；`MaskAccessibilityService` 用 `GestureDescription` 把上滑和下滑组成两个不重叠的 `StrokeDescription` 一次下发，回调/取消/超时都转成布尔结果返回调度器。
- **存储层**：`AutomationSettingsStore` 做归一化与持久化，不引入数据库或网络依赖。

## 构建环境与命令

已在这台电脑安装/验证：

- JDK：`D:\Users\74650\.jdks\ms-17.0.19`（Microsoft OpenJDK 17.0.19）
- Android SDK：`F:\Android\Sdk`（cmdline-tools 24.0.0、platforms android-36 / android-37.0、build-tools 36.0.0、platform-tools 37.0.3）
- Gradle **9.7.1**；AGP 9.5.3（内置 Kotlin）；Compose 编译器插件 / Kotlin 2.4.21；Compose BOM 2026.09.00
- minSdk 31 / targetSdk 36 / compileSdk 37（Compose 1.12 要求至少 compileSdk 37；targetSdk 仍是 Android 16 对应的 36）

```powershell
cd D:\Users\74650\PycharmProjects\pythonProject\刷学时\StudyMask
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain
```

也可直接使用下载好的 Gradle：`F:\tools\gradle-9.7.1\bin\gradle.bat` 执行同样任务。Wrapper 的 `distributionUrl` 指向本机 `F:\tools\gradle-9.7.1-bin.zip`；移动工程后改回官方 https 地址即可。本机 `gradle.properties` 已指定 JDK 17，`local.properties` 指定 SDK；中文目录需要已设置的 `android.overridePathCheck=true`，AGP 会给出 experimental warning，不影响构建。

v0.2.0 最终检查结果：`:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug` 全部成功（lint：0 errors，8 warnings；均为非阻断的旧版本/API 提示和 KTX 建议）。

## 本轮真机验证记录

以下均是在一加 10 Pro / Android 16 上通过连接手机的 ADB 实测，不只看编译是否通过。

1. **遮罩关闭时自动滑动**：打开 debug 专用滚动测试页 `SwipeProbeActivity`，从主页面开始自动滑动，第一轮约 5 秒后到达。`dispatchGesture accepted=true`，`gesture completed`；测试列表 `firstVisibleItemIndex` 从 0 上滑到 2，再下滑回到 0（完整记录到中间偏移变化）。说明确实生成了先上后下两次触摸，不是只调用了 API。
2. **遮罩开启时自动滑动**：先开始自动滑动，再开启遮罩。日志顺序为 `hold added: AUTOMATION_GESTURE` → `mask yielded for AUTOMATION_GESTURE` → 手势 plan `x=720 upperY=1479.36 lowerY=2251.2 duration=320 gap=500` → `dispatchGesture accepted=true` → `gesture completed` → `hold removed` → `mask shown mode=ACCESSIBILITY_OVERLAY` → `mask restored after AUTOMATION_GESTURE`。本次遮罩实际撤下约 1.38 秒；期间列表从第 0 项滚动到第 2 项又回到第 0 项。恢复后截图 1440×3216 的 **4,631,040 个像素全是 (0,0,0)**，窗口类型仍为 `ACCESSIBILITY_OVERLAY`。
3. **独立开关（遮罩关、自动滑动运行）**：只开始自动滑动、不打开遮罩，连续多轮都成功滑动；通知栏显示“遮罩已关闭 · 自动滑动运行中”，动作是“开启遮罩 / 暂停滑动 / 停止服务”。
4. **独立开关（暂停自动滑动、遮罩保持开启）**：自动滑动运行时开启遮罩、下拉通知栏（遮罩按既有逻辑暂时让出），点通知里的“暂停滑动”。通知仍为“屏幕遮罩 · 已开启”，动作变为“关闭遮罩 / 开始滑动 / 停止服务”；收起通知栏后，纯黑 `ACCESSIBILITY_OVERLAY` 自动恢复，之后没有继续出现滑动日志。
5. **通知栏打开时不误滑**：自动滑动运行时下拉通知栏，该轮日志记录 `automation cycle finished: 已跳过：通知栏正打开`，没有注入手势。
6. **恢复遮罩上双击**：暂停自动滑动、遮罩保持纯黑恢复后，双击屏幕中心约 120ms 间隔，遮罩关闭，通知标题变“已关闭”，自动滑动仍是“开始滑动”的暂停状态。
7. **参数页保存**：滚动主页面检查 8 个输入框均可编辑；把首次延迟从 5 临时改为 6，点保存后 `shared_prefs/automation_settings.xml` 的实际值随之变为 6，再改回 5 保存恢复。注意这是测试 UI 临时改动；周期值沿用手机当时已有设置。
8. **单元测试**：默认值安全、越界值归一化、极端中心和距离仍不越出屏幕、默认路径坐标计算通过。

说明：`SwipeProbeActivity` 只在 `src/debug` 中，release 构建不会包含；它导入了 `android.util.Log` 记录列表滚动位置，仅用于本轮验证。自动滑动完成的判断依据是系统 `GestureResultCallback.onCompleted`，它表示系统完成了注入的手势，并不保证任意目标 App 的业务逻辑一定接受该手势。

## 当前边界

- 目前是固定的一次上滑 + 一次下滑；未做随机位置抖动、多组位置轮换或按图片识别结果决定滑动，如需要可继续加。
- 未实现强制常亮；手机自动熄屏/锁屏后该轮会跳过，建议测试时把系统息屏时间调长，或后续增加“自动滑动时保持亮屏”参数。
- 本版没有在遮罩上开孔，也不存在开孔窗口；手势前撤下整个无障碍遮罩，所以这约 1.3 秒内下方页面是完整可见的。
- 无障碍悬浮窗可盖住系统界面并拦截触摸，属于系统高权限能力；本项目仅本地使用、不联网、不读取屏幕文字或通知内容。需要无障碍权限的窗口读取能力只用于检测通知栏窗口是否激活/聚焦。
- 目前仍是 debug 签名的实验包，不是上架发行版。
