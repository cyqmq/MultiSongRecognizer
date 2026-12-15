# 🎵 多平台听歌识曲 (MultiSongRecognizer)

> 一次录音，识别歌曲，**全网多平台一键跳转** —— 告别「识别不到 → 换一个 App 再识别」。

将多家音乐平台的听歌识曲集中到同一个 App：识别出歌曲后，即可一键跳转到
**Spotify / Apple Music / Deezer / YouTube / YouTube Music / 网易云音乐 / QQ音乐 / 酷狗音乐 / 哔哩哔哩** 等多个平台。

## ✨ 功能特性

- 🎯 **一次识别，全网跳转**：AudioTag 音频指纹识别，识别后自动生成各平台搜索/直达链接，未直连的平台自动跳转搜索页
- 🫧 **悬浮识曲**：在其他 App 上方显示可拖动的悬浮小球，随时识曲（录音脉冲动画、提前停止识别、长按退出）
- 🧲 **自动吸附屏幕边缘**：拖动结束自动吸附左右边缘，并**记住小球最后位置**
- ⚡ **快捷设置磁贴**：下拉快捷设置面板点一下，即可唤起/关闭悬浮小球（开关式）
- 📜 **识别历史**：自动保存最近 50 条记录，可回看、删除、清空
- 🎨 **Material You 深色模式**：Material Design 3 + 柔和色调卡片 + 仪表盘式布局，支持动态取色
- 📤 **一键分享**：分享识别结果

## 🛠 技术栈

| 项 | 值 |
|---|---|
| 语言 | Kotlin |
| UI | Jetpack Compose (Material 3, Material You) |
| 识别引擎 | AudioTag API（免费约 1000 首/月，无需信用卡） |
| 悬浮窗 | 前台服务 + `TYPE_APPLICATION_OVERLAY` |
| 磁贴 | `TileService` + `StatusBarManager.requestAddTileService` |
| 构建 | Gradle 8.10.2 + AGP 8.7.3 + JDK 17 |
| 兼容 | Android 12+ (API 31)，targetSdk 35 |

## 📥 下载

前往 [Releases](../../releases) 下载最新的 `MultiSongRecognizer-release.apk`（约 2MB，已压缩混淆）。
或使用 Release 资源直接安装到手机（需允许「未知来源」）。

## 🚀 使用

### 1. 配置 AudioTag API Key（免费）
1. 打开 <https://audiotag.info/apisection> 注册账号（免费，每月约 1000 首识别，无需信用卡）
2. 登录后在用户中心「API keys」标签页生成 Key
3. 打开 App 右上角 **设置 ⚙️** → 粘贴保存

### 2. 主界面识别
点击中间大按钮 → 录音 8 秒 → 自动识别 → 展示结果卡 + 各平台胶囊按钮，点一下跳转。

### 3. 悬浮识曲
1. App 内打开「悬浮识曲」开关 → 授予**悬浮窗**权限 → 🎵 小球出现
2. 任意 App 上方：**点小球**录音识别；**拖动**到任意位置（自动吸附边缘）；**长按**退出
3. 小球智能点击：录音中→提前停止并识别 / 面板展开→收起 / 空闲→开始录音

### 4. 快捷设置磁贴
1. App 内点「添加到快捷设置面板」（Android 13+ 系统一键添加；12 可手动编辑添加）
2. 下拉快捷设置 → 点「🎤 听歌识曲」磁贴 → 唤起/关闭悬浮小球

## 🔨 从源码构建

需要：JDK 17、Android SDK (platform 35 / build-tools 35)、Gradle 8.10.2。

```powershell
# 配置 SDK 路径后
gradle assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

> 仓库已包含 `build.bat`（自动检测 JDK/Gradle/SDK 并构建）。

## 📁 项目结构

```
app/src/main/java/com/multirecognize/app/
├── MainActivity.kt              # 入口 Activity
├── data/
│   ├── Models.kt                # 数据模型
│   └── RecognitionHistory.kt    # 识别历史存储
├── audio/
│   └── AudioRecorder.kt         # 麦克风录音封装
├── recognition/
│   └── AudioTagClient.kt        # AudioTag 识别 API 客户端
├── service/
│   ├── FloatingRecognizeService.kt  # 悬浮识曲服务（气泡/面板/吸附/定位）
│   └── RecognizeTileService.kt      # 快捷设置磁贴（开关式）
└── ui/
    ├── Theme.kt                 # Material You 深色主题
    └── RecognizerApp.kt         # 主界面（仪表盘/结果/历史/悬浮开关）
```

## 📄 License

仅用于学习交流。
