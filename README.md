# 幕控台 · ShadeDeck v1.0.0

**简体中文** | [English](README_EN.md)

**无需 Root，把多个真实 Android 应用的实时画面和触控装进一块自建控制中心。**  
通过 Shizuku 启动 shell 侧服务，为每个应用创建独立的 **TRUSTED 虚拟屏**；画面由 SurfaceFlinger 直接合成进卡片，触控和返回键再注入回对应虚拟屏。不是截屏轮播，也不是系统的小窗 / 分屏。

**GitHub 仓库：** https://github.com/639469715/ShadeDeck  
**发布页 / Releases：** https://github.com/639469715/ShadeDeck/releases/tag/v1.0.0

![幕控台实机模拟器截图总览](docs/screenshots/overview.png)

> 图中是 Android 16（API 36）模拟器上的真实运行画面：6 个同时运行的第三方/系统应用、四格、六格、铺满焦点切换，以及被加入系统下拉快捷设置后的「幕控台」磁贴。

---

## 1. 最重要的边界：没有把卡片写进系统原生下拉栏

**这一点必须说清楚：本 APK 不是把可触摸的应用卡片嵌进 vivo / 原生 Android 的通知栏面板内部，而是通过下拉快捷设置里的「幕控台」磁贴打开一个独立的自建控制中心。**

- 系统通知栏 / 快捷设置面板属于 `SystemUI`，是平台签名、系统特权组件。普通第三方 APK 没有受支持的 API 向里面添加自定义实时 View。
- Shizuku 给普通应用的是 **shell（uid 2000）权限**，不是系统平台签名；它可以创建可信虚拟屏、把应用启动到虚拟屏、注入输入事件，但**不能修改 SystemUI 的布局**。
- 要在原厂下拉面板内部真正嵌入任意可交互应用，需要改系统镜像 / SystemUI（或 LSPosed / Root 等破坏无 Root 前提的方案）。这与你“不用 Root”的要求冲突，所以我没有伪造一个“已嵌入”的假界面。
- 本版本做到的是：**下拉栏里放真实快捷磁贴 → 点按后打开完整控制台 → 里面是真实、在跑、可单指触控的应用虚拟屏**。收起控制台后虚拟屏和托管的 App 仍在后台运行；点按通知或磁贴可以再次打开。

如果你能接受“下拉磁贴入口 + 独立控制中心”而不是“系统下拉面板内部嵌入”，下面这个 APK 已经实现了其余核心体验。

---

## 2. 下载文件

| 文件 | 说明 |
|---|---|
| [ShadeDeck-v1.0.0.apk](dist/ShadeDeck-v1.0.0.apk) | **幕控台 APK**，100,010 字节，v3 签名已验证，可直接安装 |
| [幕控台.7z](dist/幕控台.7z) | 整合包：幕控台 APK + 完整源码压缩包 |
| [源码ShadeDeck-v1.0.0-source.zip](dist/源码ShadeDeck-v1.0.0-source.zip) | 完整可构建源码、资源、Shizuku 依赖 jar、截图与文档（不含构建密钥和 build 临时目录） |
| [overview.png](docs/screenshots/overview.png) | 运行截图总览；单张原图见 `docs/screenshots/` |

**运行前置：** 从 [RikkaApps/Shizuku 官方 Releases](https://github.com/RikkaApps/Shizuku/releases) 或 [Shizuku 官网](https://shizuku.rikka.app/) 安装 Shizuku（本文验证版本为 v13.6.0）。本仓库不附带第三方 Shizuku APK。

校验值（SHA-256）：

```text
ShadeDeck-v1.0.0.apk
BE9A517CCF5F5012C3E7B30766AD7398193E1630651A17EFCAAF838437370F15

Shizuku v13.6.0 官方 release APK（在 RikkaApps/Shizuku Releases 下载后核对）
6E273AB0E991C4E79BC8B1BBB9B9DD739CCAC1A8712A541A214078886B7B790F
```

APK 信息：

```text
package      com.shadedeck.app
versionName  1.0.0 (versionCode 1)
minSdk       34  (Android 14)
targetSdk    36  (Android 16)
compileSdk   37
签名证书     CN=ShadeDeck, O=ShadeDeck, C=CN (RSA-2048，自签名)
证书 SHA-256 03526cc2acd4b5c7e9fc71dda8d9cf1e04fa39eaa5e7ed66cf4b6c6a49c9839d
```

> 推荐 Android 15 / 16；Android 14 为最低版本，未在实体 Android 14 手机实测。你发的截图看起来是 vivo OriginOS 风格，**OriginOS 实机没有条件测试**，见第 6 节。

---

## 3. 安装与首次使用

### 3.1 准备

1. 一台 Android 14 及以上手机。
2. 安装官方 [Shizuku](https://github.com/RikkaApps/Shizuku/releases)（若已装可跳过）和 [ShadeDeck-v1.0.0.apk](dist/ShadeDeck-v1.0.0.apk)。建议允许「幕控台」的通知权限，否则后台运行时不会显示常驻通知。
3. **启动 Shizuku**（每次手机重启后都要重新启动一次）：
   - 在 Shizuku 内按“通过无线调试启动”的向导操作；或
   - 按 Shizuku 内“通过电脑连接启动”的指引，用 ADB 执行它显示的启动命令。

   在 Android 11+ 上，如果会用无线调试，Shizuku 可以完全在手机上启动，无需电脑；不同厂商 ROM 对无线调试的入口/限制不同，必要时用电脑 ADB。

### 3.2 在幕控台里授权

1. 打开「幕控台」。
2. 首页「连接」卡片会显示 Shizuku 状态：连接后点按 **授权 Shizuku**，在弹窗选 **始终允许**。
3. 点「添加应用」，从已安装应用中点选要托管的 App（最多 6 个）。点已选中的 App 可移除。
4. 在首页「已选应用」中用 ↑ ↓ 调整顺序；在「布局」或控制中心顶部选择 **四格 / 六格 / 铺满**。
5. 点 **启动并打开控制中心**，或下拉快捷设置点「幕控台」磁贴打开。

### 3.3 把入口加到顶部下拉列表

- 首页有 **＋ 添加下拉磁贴** 按钮，点它并确认系统弹窗（Android 13+ 支持）。
- 如果系统没有弹出或机型不允许自动添加：下拉快捷设置 → 点编辑（铅笔）→ 找到「幕控台」磁贴 → 拖到快捷设置区域。
- 之后下拉顶部快捷设置，点按「幕控台」即可直接打开控制中心。也可以点常驻通知回到控制中心。

> 模拟器上通过 `adb shell cmd statusbar add-tile com.shadedeck.app/.DeckTileService` 添加后验证过：磁贴可见，点按会打开控制中心（`topResumedActivity=com.shadedeck.app/.DeckActivity`）。

---

## 4. 控制中心里能做什么

### 4.1 三种布局与后台运行

| 布局 | 排布 | 说明 |
|---|---|---|
| **四格 · 2×2** | 2 列 × 2 行 | 显示排序最前的 4 个已选应用；第 5、6 个如果已选仍在后台虚拟屏中运行 |
| **六格 · 3×2** | 3 列 × 2 行 | 同时显示 6 个真实应用画面 |
| **铺满 · 单屏** | 单个卡片占满内容区 | 顶部出现已选应用焦点条，点按切换铺满哪个应用；其他已选应用继续在后台运行 |

“占满”占的是控制中心顶部布局栏与底部工具条之间的**整个内容区**，顶部品牌/布局切换与底部操作条仍保留，方便随时切回或收起。截图见 [deck-fill.png](docs/screenshots/deck-fill.png)。

选择了 6 个应用但用四格时，后两个**仍在后台运行**；切到六格会立即显示它们的当前状态。虚拟屏在布局切换时使用 `VirtualDisplay.resize` + 调整缓冲尺寸，不销毁应用任务，所以已打开的子页面/滚动位置会保留。

> 这里是全局布局预设 + 首页排序决定槽位。**没有实现每个卡片任意拖拽、任意像素尺寸的手工布局编辑器**；同一时间只用一种布局管理所有可见槽位。

### 4.2 正常操作卡片

- **默认是干净模式**：卡片里只显示应用自己的画面，不再被幕控台的标题栏遮住；应用自己的顶部工具条、返回箭头、FAB、输入框都在。
- **单指触控**：点按、滑动经过坐标映射注入对应虚拟屏。已实测：
  - 在六格卡片中点击 Contacts 的 `ALLOW`，权限弹窗消失并进入联系人界面；
  - 在 Calendar 卡片中左滑，日历切换到后一天；
  - 点 Messaging 卡片右下角的 `+` FAB，在卡片内打开新建消息的收件人页面。
- **整理模式**：点顶部状态行右侧的 **整理**。每张卡片顶部出现应用名、`‹`（向该虚拟屏注入系统返回键）和 `×`（移除该应用）。点 `完成` 恢复干净交互模式。`×` 会移除配置并强制停止对应应用，包含主屏上该应用的同一进程（`am force-stop`），这是有意避免任务逃到主屏；重新使用需再点选。
- **应用自身返回键**放在整理模式里，而不是一直覆盖卡片的右上角；整理模式截图见 [deck-organize.png](docs/screenshots/deck-organize.png)。
- 默认只实现**单指触控**。双指缩放/多指手势、外接鼠标、实体键盘没有实现，见限制。

### 4.3 启动 / 收起 / 停止

- **首页：“启动并打开控制中心”**：写入运行开关、启动前台服务、连接虚拟屏服务并打开控制中心。
- **控制中心右上角电源按钮**：关闭全部显示。释放所有虚拟屏、强制停止托管的 App、停止前台服务并返回首页。已实测停止后 ShadeDeck 虚拟屏数量为 0。
- **底部“收起”**：只关闭控制中心界面；前台服务和 6 个虚拟屏继续运行。隐藏期间虚拟屏输出接到一个常驻的 1×1 `ImageReader` 占位 Surface 上，所以应用仍在后台绘制/运行；再次打开会重接回 `TextureView`。已实测收起后 `dumpsys display` 仍显示 ShadeDeck-1…6，`DeckService` 的 `isForeground=true`。
- **唤醒**：向所有托管虚拟屏重新发送启动 Intent，把各自的任务带回前台。适合应用被内部返回键退到黑屏时使用。
- **应用**：打开应用选择页；返回后布局自动刷新。
- **系统返回键**：在控制中心里按系统返回只会收起控制中心，不会停止后台虚拟屏。

### 4.4 应用选择页

- 列出带 Launcher 入口的已安装应用（不列出幕控台自己）；支持按应用名或包名搜索。
- 点按加入，再点按移除；最多 6 个；计数 `n / 6`。
- 选中的应用顺序就是网格槽位顺序；首页可以 ↑/↓ 重排。

---

## 5. 实现原理（为什么不是截屏或小窗）

```text
App 进程（com.shadedeck.app，普通应用 uid）
  MainActivity / AppPickerActivity      设置、授权、选应用、排序
  DeckActivity                          控制中心 UI、TextureView、触控坐标映射
  DeckController                        会话状态、Surface/触控/生命周期编排
  DeckService                           前台服务，防后台被杀
  DeckTileService                       系统快捷设置磁贴入口
        │  AIDL (IDeckService)，Surface 直接跨 Binder
        ▼
Shell 进程（uid 2000，由 Shizuku bindUserService 启动）
  DeckGuestService
    ├─ DisplayManager.createVirtualDisplay(TRUSTED | OWN_DISPLAY_GROUP |
    │     SUPPORTS_TOUCH | OWN_FOCUS | ROTATES_WITH_CONTENT | PUBLIC | OWN_CONTENT_ONLY)
    ├─ am start -W --display <id> -n 包名/入口Activity
    ├─ IWindowManager.setDisplayImePolicy(id, LOCAL)
    ├─ InputManagerGlobal.injectInputEvent(MotionEvent/KeyEvent, setDisplayId)
    ├─ Surface 直接交给 VirtualDisplay → SurfaceFlinger 渲染到 TextureView
    └─ linkToDeath(宿主 Binder)；宿主死亡时停止托管 App、释放全部虚拟屏并退出
```

关键点：

- **真实虚拟屏，不是 MediaProjection 录屏**：每个应用在独立 `displayId` 上运行自己的 Activity，窗口显示的是该虚拟屏的实时 Surface。
- **无需 root**：依赖用户主动安装、每次重启后主动启动并授权的 [Shizuku](https://shizuku.rikka.app/)；使用 `shell` 身份调用系统隐藏/特权能力，不利用漏洞提权。
- **画面零拷贝式转接**：`VirtualDisplay` 的输出 Surface 就是卡片 `TextureView` 的 `SurfaceTexture`；切换布局时用 `VirtualDisplay.resize`，调整逻辑分辨率到与卡片同宽高比、约 400dp 逻辑宽度的“正常手机尺寸”，以保留第三方应用的正常排版。`TextureView` 需要由应用侧 `setDefaultBufferSize` 对齐虚拟屏输出尺寸，否则 Android 会按 1:1 绘制导致裁切（已修复）。
- **保活与防孤儿**：收起到后台用 1×1 dummy `ImageReader` 接住画面，避免 `setSurface(null)` 后黑屏；宿主进程死亡时 shell 进程通过 `linkToDeath` 自动清理所有虚拟屏和托管应用，避免虚拟屏越积越多。已实测 `am force-stop com.shadedeck.app` 后 guest 进程退出、ShadeDeck 虚拟屏数量归零。
- **并行冷启动**：`am start -W` 是阻塞的，放到独立的启动线程池并行执行；6 个应用在模拟器上从逐个串行约二十多秒降到约 10 秒全部就绪，先完成的应用先显示画面。
- **本地隐私**：APK 不声明 `INTERNET` 权限，无广告、无统计、无网络上传；配置只存在本机 `SharedPreferences`。

---

## 6. 已知限制（请先看）

### 6.1 与最初需求的差距

1. **不在系统原生下拉栏内部嵌入**：原生下拉栏里只有「幕控台」快捷磁贴；点开后是独立控制中心（相当于从顶部下拉一步进入的全屏浮层体验，外观与你的 vivo 控制中心相似，但不是 OriginOS 的系统面板组件）。
2. **没有在 vivo / OriginOS 实体手机上验证**。vivo 系统对虚拟屏、后台启动、自启动、关联启动、无线调试、Shizuku 后台保持可能有更严格限制；不同 ROM 版本表现可能不同。需要你在实体机上安装后根据实际情况调整权限/后台策略。
3. **只支持单指触控**。点击、拖动、滑动已验证；双指缩放/旋转、多指手势、鼠标滚轮、实体键盘、外接显示器没有实现或验证。
4. **虚拟屏里的文字输入未打通**：点击卡片里的输入框可以让应用获得焦点（例如 Messaging 的收件人输入框出现光标），但在本次 Android 16 AOSP 模拟器上 LatinIME 软键盘最终没有在虚拟屏内显示出来（窗口已创建且 `IME policy LOCAL` 生效，但 `mIsInputViewShown=false`）。因此**目前不能依赖卡片内软键盘打字**；这是明确的功能缺口，不算通过项。建议使用已有列表/按钮/手势能完成的操作，例如打开会话、看列表、切页、时钟/日历等。
5. **不是“应用分身”**：同一个包只允许添加一次；`am start --display` 可能把该应用已有的任务拉到虚拟屏里，而不是额外创建独立账号/数据副本。部分单实例 App 可能把原任务带走。
6. **移除 / 停止全部会 `force-stop` 对应包**：主屏幕上该包的进程和任务也会被停掉（数据不清除）。这是为了避免虚拟屏销毁后任务逃到主屏。停止前请注意其他屏幕上是否有该应用未保存的内容。
7. **没有应用保活白名单/休眠管理**：收起时所有已选应用（包括四格下未显示的 2 个）仍持续渲染，可能耗电；需要不用的应用请在整理模式 `×` 移除，或右上角电源关闭全部显示。

### 6.2 兼容性

- 测试环境为 **Android 16（API 36）AOSP x86_64 模拟器、1080×2400 420dpi、WHPX 加速、软件渲染**；没有可用实体手机。Android 14/15 实机理论上允许（已按 `Build.VERSION.SDK_INT >= 34` 处理 OWN_FOCUS 等），但未验证。
- 第三方 App 对虚拟屏的兼容性差异很大：
  - 一些 App 会检测到非默认显示、限制截屏/录屏、隐藏黑屏（FLAG_SECURE）、或要求真实设备/Play Integrity，可能显示黑屏、退出或报错；
  - 银行、支付、DRM 视频、部分登录/扫码/推送/自更新页面可能无法正常使用；
  - 系统权限弹窗在虚拟屏尺寸较窄时可能显示不完整；本版本将逻辑宽度调到约 400dp 后实测改善；
  - AOSP 自带的旧版 Messaging 首次在 API 36 虚拟屏上启动时曾弹过一次“built for an older version of Android”的兼容提示，该提示出现在主显示上而不是卡片内；其他旧 targetSdk 应用也可能出现类似系统提示。现代普通 App 通常不会。
- 首次在虚拟屏冷启动某些应用可能需要几秒，期间卡片显示“正在启动 …”，不是卡死。模拟器上 6 个冷启动全部就绪约 10 秒；避免在首次加载时连续切换布局。

---

## 7. 本次实际测试记录

环境：Windows + Android SDK Platform 37 / Build-Tools 37.0.0，Android Emulator API 36（`sdk_phone64_x86_64`），Shizuku v13.6.0（ADB 启动，`shizuku_server` uid 2000，弹窗选择 Allow all the time），幕控台 `com.shadedeck.app` 1.0.0（先 `adb install -r`）。测试日期：2026-12-17。

| 测试项 | 结果 |
|---|---|
| APK 构建、v3 签名验证、安装 | 通过（`apksigner verify`、`adb install -r` Success） |
| Shizuku 绑定 guest 服务 | 通过，日志 `guest service connected uid=2000`、`ready uid=2000 ctx=com.android.shell` |
| 选择 6 个应用并创建可信虚拟屏 | 通过：Calendar、Clock、Contacts、Messaging、Files、Gallery，显示 6 个独立虚拟屏并渲染真实画面 |
| 六格 3×2 布局 | 通过；6 个真实应用同屏，见 [deck-six.png](docs/screenshots/deck-six.png) |
| 四格 2×2 布局 + 后台运行 | 通过；4 个显示、2 个后台，状态栏实测“4 个显示中 · 2 个后台运行”，见 [deck-four.png](docs/screenshots/deck-four.png) |
| 铺满 + 焦点切换 | 通过；点 Calendar 占满内容区，其余 5 个后台运行，见 [deck-fill.png](docs/screenshots/deck-fill.png) |
| 单指触摸注入到指定虚拟屏 | 通过：在 Contacts 卡片内点 ALLOW 权限选项，弹窗消失/联系人界面出现；六格布局下同样通过 |
| 滑动注入 | 通过：在 Calendar 卡片内左滑，日期前进一天 |
| 返回键注入 | 通过：整理模式点 ‹，日志 `injectKey display=… code=4 action=0/1 ok=true`，Contacts 返回/退出到根外（卡片变黑，可用“唤醒”带回） |
| 应用内点击打开新页面 | 通过：Messaging 卡片内 + FAB 打开收件人输入页面 |
| 收起到后台仍运行 | 通过：收起后 ShadeDeck-1…6 仍在 `dumpsys display`，`DeckService.isForeground=true` |
| 关闭全部显示 | 通过：电源按钮后 `DisplayDeviceInfo{"ShadeDeck-…` 数量 = 0，前台服务停止；首页显示待机 |
| 宿主进程异常死亡清理 | 通过：`am force-stop com.shadedeck.app` 后 guest 进程退出，ShadeDeck 虚拟屏数量 = 0；日志出现 `host died; cleaning up all screens and exiting` / `resetAll released=6` |
| 下拉快捷设置磁贴 | 通过：系统快捷设置中出现「幕控台」磁贴；点按后 `topResumedActivity=com.shadedeck.app/.DeckActivity` |
| 并行冷启动计时 | 6 个会话约 1.8 秒全部创建开始启动；几秒后各应用陆续报告启动完成，约 10 秒全部就绪 |
| 虚拟屏内软键盘 / 打字 | **未通过/未实现稳定链路**：可聚焦，键盘未在卡片内显示；限制见 6.1 |
| 实体 vivo 手机 / Android 14 真机 / 第三方商业 App（微信、银行等） | 未测试 |

测试日志（原始摘要）：

```text
I/ShadeDeck: guest service connected uid=2000
I/ShadeDeckSvc: ready uid=2000 ctx=com.android.shell
I/ShadeDeckSvc: display created key=1 id=58 720x1800@288 flags=0x4cc9
I/ShadeDeckSvc: IME policy LOCAL display=58
I/ShadeDeck: session started id=1 display=58 720x1800@288 initialHost=true
...
I/ShadeDeck: launch finished id=1 ok=true state=RUNNING
...
I/ShadeDeckSvc: resize key=1 720x1199@288
I/ShadeDeckSvc: input injection API ready
I/ShadeDeckSvc: injectKey key=3 display=24 code=4 action=0 ok=true
W/ShadeDeckSvc: host died; cleaning up all screens and exiting
I/ShadeDeckSvc: resetAll released=6
```

> 以上全部在 Android 16 AOSP 模拟器上实测；“通过”不代表在 vivo/其他厂商 ROM 或所有第三方 App 上都能得到相同结果。

---

## 8. 从源码构建

工程位于 `shadedeck/`，纯 Java + 原生 Android 框架 API，**不依赖 Gradle/AndroidX**；使用 aapt2 → aidl → javac → d8 → zipalign → apksigner 直接出包（与参考社区虚拟屏项目同一思路，但本工程代码为独立实现）。

要求：

- JDK 17+（本机用 Java 21，javac 指定 `-source/-target 17`）
- Android SDK：Platform `android-37.0`（或 `android-37`）、Build-Tools `37.0.0`
- `libs/` 已包含来自 Shizuku 官方 release 的 4 个 Apache-2.0 运行库 jar：`shizuku-api.jar`、`shizuku-provider.jar`、`shizuku-shared.jar`、`shizuku-aidl.jar`

PowerShell（Windows）：

```powershell
# 先把工程放到纯 ASCII 路径，或创建目录联接；aapt2 对含中文的参数路径可能无法打开。
# 例：工程在 E:\ShadeDeck，SDK 在 E:\AndroidSdk
$env:ANDROID_SDK_ROOT = 'E:\AndroidSdk'
powershell -NoProfile -ExecutionPolicy Bypass -File E:\ShadeDeck\tools\build.ps1
# 产物：dist\ShadeDeck-v1.0.0.apk
```

说明：`tools/build.ps1` 里默认 SDK 路径是 `E:\AndroidSdk`，并假定 `platforms/android-37.0/android.jar`（新 SDK 包名）或 `platforms/android-37/android.jar` 存在；如需别的路径，设置 `ANDROID_SDK_ROOT`。密钥首次运行时用 `keytool` 生成在 `keys/shadedeck.keystore`（口令写在构建脚本中，仅用于本地自签名，不是发布密钥）；若要发布到应用商店请换自己的正式密钥。

### 目录结构

```text
shadedeck/
├─ app/
│  ├─ AndroidManifest.xml
│  ├─ aidl/com/shadedeck/app/IDeckService.aidl
│  ├─ aidl/android/view/Surface.aidl
│  ├─ java/com/shadedeck/app/
│  │  ├─ MainActivity.java          首页/授权/布局/应用排序
│  │  ├─ AppPickerActivity.java     应用选择与搜索
│  │  ├─ DeckActivity.java          控制中心、卡片、触控、焦点条、整理模式
│  │  ├─ DeckController.java        Shizuku 会话、虚拟屏生命周期、Surface、输入
│  │  ├─ DeckService.java           前台服务与常驻通知
│  │  ├─ DeckTileService.java       快捷设置磁贴
│  │  ├─ DeckStore.java / DeckEntry.java  本地配置
│  │  ├─ DeckBackgroundView.java / Ui.java  自绘背景和设计系统
│  │  └─ server/DeckGuestService.java  shell uid 2000 侧特权服务
│  └─ res/                          图标、主题、颜色、字符串
├─ libs/                            Shizuku API jar（Apache-2.0）
├─ tools/build.ps1                  构建脚本
├─ tools/make_overview.py           截图总览生成
├─ docs/screenshots/                实测截图
├─ dist/                            ShadeDeck APK、源码归档和 7z 整合包
└─ README.md
```

### 第三方与参考

- 运行依赖 [Shizuku](https://github.com/RikkaApps/Shizuku)（Apache-2.0），APK 与 jar 来自其官方 release；本工程不包含其他第三方库或广告 SDK。
- 虚拟屏 `TRUSTED / OWN_DISPLAY_GROUP / OWN_FOCUS` flags、`InputManagerGlobal.injectInputEvent`、`IWindowManager.setDisplayImePolicy` 等是 Android 框架隐藏/特权 API，通过 shell 身份在 Shizuku 启动的进程中调用。这些接口随 Android 版本可能变化，非公开稳定 API。
- 实现思路参考了公开社区对 Shizuku 虚拟屏的讨论与开源项目（如 VirtualCast、MacDesk 的公开 README）；没有复制其未授权源码。本工程作为独立 MVP 提供，不附任何明示或默示担保；在实体机长期使用前请自行评估设备兼容性和数据风险。

---

## 9. 如果后续要继续完善

按对原需求的贴近程度，优先级建议：

1. **把原生下拉面板体验做成真正的系统集成**：需要 root/ROM 修改/LSPosed，或接受“下拉磁贴 + 独立控制面板”的路线；后者已经是当前 APK。
2. **软键盘 / 文本输入**：定位 Android 16 virtual display 上 InputMethodService 的显示条件，或做一个宿主输入法桥（把宿主输入的文本转 KEYCODE/输入命令注入 guest）。
3. **多指手势与实体键盘**：扩展 AIDL 支持多 pointer MotionEvent；补 host 键盘事件转发。
4. **真机适配与性能**：在目标 vivo/OriginOS 机型上验证后台存活、虚拟屏 flags、无线调试/Shizuku 启动步骤；按 ROM 调整省电/自启动引导；可选降低后台挂起应用的渲染频率。
5. **自定义布局编辑器**：拖拽卡片任意跨行/跨列、由用户调每卡比例，而不是当前三套全局布局预设。

---

**结论：** 这不是一个“已经完美塞进系统原生下拉栏”的应用；它是在无 Root 约束下、基于 Shizuku 真实虚拟屏的**可运行、可交互、可交付 MVP**。如果你能接受“下拉磁贴 → 独立控制中心”的入口方式，APK 可以直接安装体验；如果要的是 vivo 原生下拉面板内部嵌入，那个目标在当前技术约束下需要放弃“无 Root”。
