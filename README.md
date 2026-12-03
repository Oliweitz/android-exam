# 声绘 EchoCanvas

把正在播放的音乐或麦克风里的声音，实时转译成可触摸的视觉。Android 单 Activity + 四 Tab 架构，Material 3 设计系统。

## 功能

- **声场**：四种画风（呼吸线 / 频谱山 / 星尘 / 环形）× 五套配色；左右滑动切换画风、上下滑动切换配色、双击复位；播放控制、进度拖动、麦克风声场、一键截图入库。
- **乐库**：MediaStore 本地音乐扫描、系统文件选择器导入、搜索、收藏、歌单（新建 / 长按加歌 / 播放 / 删除）、全部播放；无曲库时可播放内置演示曲。
- **作品库**：网格与空态、作品详情、分享（FileProvider）、收藏、删除；支持深链直达。
- **创作工坊**：参数微调、实时预览、保存预设并回传声场。
- **设置**：主题（跟随系统 / 浅色 / 深色）、减少动效、画质、权限状态、缓存统计与清理、关于与 Debug 诊断。

## 环境

- JDK 17（`gradle/gradle-daemon-jvm.properties` 已固定）
- Android SDK Platform 37、Build Tools 36
- minSdk 24 / targetSdk 37

## 构建与检查

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。

## 演示路径

1. 首次启动进入引导页，点「开始体验」。
2. 声场页点「试试演示曲」，无需音乐权限即可看到画布随内置 20 秒氛围曲呼吸。
3. 在画布上左右/上下滑动切换画风与配色，双击复位。
4. 点「截图」→ 作品库出现新作品 → 打开详情可分享、收藏或删除。
5. 点「工坊」调参并保存预设，返回声场会自动应用。
6. 深链验证：

```powershell
adb shell am start -a android.intent.action.VIEW -d "echocanvas://artwork/9001"
```

## 目录

```
app/src/main/java/.../
├── app/            # Application、手动 DI、主题入口
├── core/model/     # Track / Artwork / VisualParams / Routes 等契约
├── core/audio/     # 播放控制器、帧源、DSP、音源仲裁
├── core/data/      # 曲库 / 作品 / 预设 / 设置 / 分享码仓储
├── core/visual/    # 渲染引擎、粒子池、画质控制
├── feature/        # stage / library / gallery / workshop / settings / onboarding
├── service/        # MediaSessionService 后台播放
└── MainActivity.kt # 四 Tab 壳、迷你播放器、系统栏适配
```

## 分支与交付

- 功能分支：`feat/<模块>-<主题>`，PR 合入 `main`。
- CI：`.github/workflows/android.yml` 执行 `assembleDebug + testDebugUnitTest + lintDebug` 并上传 APK。

## 已知限制

- 作品与预设仓储仍为临时假实现（内存 + 文件），进程重启后截图、收藏与自建预设会丢失；待 C 的 Room 实现替换 `AppContainer` 中对应 fake。
- 每日一绘、分享码尚未接入 UI。
- Release 构建尚未配置签名与混淆。
- 尚未覆盖 UI 自动化测试（四 Tab、深链、权限流程）。
- 内置演示曲 `app/src/main/assets/demo_night_sail.wav` 为离线合成的无版权音频。
