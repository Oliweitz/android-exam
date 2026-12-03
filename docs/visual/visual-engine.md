# 声绘 EchoCanvas · 视觉引擎与创作工坊（B 线交付说明）

> 负责人：杨文才（B · T4 实时图形与视觉体验）
>
> 目录：`core/visual/**`、`feature/workshop/**`、`docs/visual/**`
>
> 对外入口：`core.visual.VisualizerView`、`feature.workshop.WorkshopFragment`

本文档对应 `docs/team-plan.md` 第 7.2 节「实时图形与视觉体验负责人」的 P0 交付与 v2 高级化增项中的核心必做项。

---

## 1. 交付清单

| 能力 | 落点 | 状态 |
| --- | --- | --- |
| 分层渲染架构（策略 + 不可变帧快照 + 共享缓动/配色/粒子池/画质） | `core/visual/engine/**` | 已完成 |
| 四种画风：呼吸线 / 频谱山 / 星尘粒子 / 环形声纹 | `core/visual/engine/*Renderer.kt` | 已完成 |
| 五套配色（Kotlin 常量，不进 UI 主题） | `core/visual/VisualPalette.kt` | 已完成 |
| 画风 320ms 交叉淡入、配色 300ms 插值、参数缓动 morphing | `VisualizerView` + `EasedVisualParams` | 已完成 |
| API 33+ AGSL 光晕与 Canvas 回退 | `engine/ShaderAura.kt`、`engine/AuraShader.kt` | 已完成 |
| 自适应画质（p95 + 滞回，分辨率缩放/粒子上限/历史层数/光晕层数） | `QualityController.kt`、`QualityProfile.kt` | 已完成 |
| 截图与 2K 竖版海报离屏渲染 | `VisualizerView.capture / capturePoster`、`PosterSpec` | 已完成 |
| 创作工坊：实时预览、4 画风、5 配色、画质、6 参数、预设保存/另存为/重置、海报保存 | `feature/workshop/**` | 已完成 |
| 手势 API：滑动切画风/配色、长按冻结、双击重置 | `VisualizerView.GestureListener`（声场页已接入） | 已完成 |
| 减少动效与防频闪 | `setReducedMotion`、静态衰减 | 已完成 |
| 单测：缓动/画质/粒子/帧快照/配色/参数映射 | `app/src/test/.../core/visual/**` | 已完成 |
| 4×5×3 视觉回归截图矩阵 | 本文件第 9 节流程 | 基线截图待真机/模拟器导出（见 §10） |
| P1：第 5 画风「流体织网」、画风过渡编辑器 | — | 未做（P1 弹性项） |

---

## 2. 架构

```text
AudioFrameSource(A) ──StateFlow<AudioFrame>──> VisualizerView.submitFrame()
                                                    │
                                                    ▼
                                           FrameSnapshot（重采样 256/64 + attack/release + 静音衰减）
                                                    │
                              ┌─────────────────────┼─────────────────────┐
                              ▼                     ▼                     ▼
                       EasedVisualParams     ActivePalette          QualityController
                       （6 参数缓动）        （配色 morph）        （p95 → 档位 + 滞回）
                              │                     │                     │
                              └─────────────────────┼─────────────────────┘
                                                    ▼
                                              RenderContext
                                                    │
                                     BackgroundPainter / AuraShader
                                                    │
                          ┌───────────┬─────────────┼─────────────┬───────────┐
                          ▼           ▼             ▼             ▼
                     BreathingLine  SpectrumRidge  ParticleNebula  RadialHalo
                          └───────────┴─────────────┼─────────────┴───────────┘
                                                    ▼
                                                  Canvas
```

设计要点：

1. **策略而非巨型 onDraw**：四种画风实现同一个 `VisualRenderer`，共享 `RenderContext`，各自持有预分配的 `Paint/Path/数组`。
2. **单向数据流**：画布只消费帧与参数，不反向修改播放器/仓储；截图/海报只输出 `Bitmap`，落盘交给 C 的 `ArtworkRepository`。
3. **状态可降级**：无帧、音频停止、无 AGSL、离屏分配失败时都有回退路径，不黑屏、不崩溃。

---

## 3. 四种画风

| 画风 | 算法 | 关键参数 |
| --- | --- | --- |
| **呼吸线** `BREATHING_LINE` | 256 点波形 → 每 4 点采样 + 二次贝塞尔平滑；幅度带呼吸正弦、节拍脉冲、光晕多层描边；波形下方低透明度填充 | sensitivity / smoothing / glow / lineWidth / motion |
| **频谱山** `SPECTRUM_RIDGE` | 64 对数频段写入 64 帧环形历史；新旧层按透视错位叠放（新的亮且靠前、旧的暗且靠后）；节拍抬高山脊 | sensitivity / smoothing / density / glow / lineWidth |
| **星尘粒子** `PARTICLE_NEBULA` | 固定粒子池（最大 256）+ 旋涡力场 + 生命周期回收；节拍从中心爆发；数量随 density 与画质上限缩放；叠加一条低透明度波形线 | density / glow / motion / sensitivity |
| **环形声纹** `RADIAL_HALO` | 频段映射到极坐标圆周，三圈不同相位/方向；第二圈用波形；节拍扩散环；中心能量核 | sensitivity / lineWidth / glow / motion |

所有画风：空帧时优雅衰减到静止态；减少动效模式下冻结相位/粒子运动与扩散环，只保留音频驱动的静态形态。

---

## 4. 五套配色

画布色板是 `VisualPalettes` 中的 Kotlin 常量；UI 主题色不参与画布渲染。

| ID | 名称 | 背景（上→下） | 主线 | 强调 | 光晕 |
| --- | --- | --- | --- | --- | --- |
| `AURORA` | 极光 | `#050A12 → #0A2230` | `#9BF6E7` | `#38E1C8` | `#7A6BFF` |
| `EMBER` | 余烬 | `#0E0705 → #2A0F08` | `#FFC27A` | `#FF7A45` | `#FF4D2E` |
| `OCEAN` | 深海 | `#03090F → #062B3A` | `#9FD9FF` | `#3FA9F5` | `#38E1C8` |
| `MONO` | 墨白 | `#08090A → #1B1E21` | `#F2F4F6` | `#B9C2CA` | `#FFFFFF` |
| `NEON` | 霓虹 | `#0B0710 → #24103F` | `#FF9CCB` | `#FF4FA3` | `#7A6BFF` |

单测 `VisualPalettesTest` 校验：

- 每个 `PaletteId` 都能取到配色；
- 背景保持深色（相对亮度 < 0.08）；
- 主线/强调色在背景上的 WCAG 对比度分别 ≥ 4 / ≥ 3。

---

## 5. 参数映射与 morphing

| 参数 | 映射 | 极端值处理 |
| --- | --- | --- |
| 灵敏度 sensitivity | 帧快照电平增益 + 各画风幅度 | 夹取 0..1 |
| 平滑度 smoothing | 电平 attack/release 时间常数；频谱山频段平滑 | 夹取 0..1 |
| 密度 density | 粒子活跃数量、频谱山填充透明度 | 夹取 0..1 |
| 光晕 glow | 光晕层数/宽度/透明度、AGSL 强度 | 夹取 0..1 |
| 线宽 lineWidth | 主线条宽度（1.2–6dp 级别） | 夹取 0..1 |
| 动效 motion | 呼吸速度、粒子力场、环形旋转 | 夹取 0..1；减少动效时强制为 0 |

- 外部 `VisualParams` 在 `setParams` 入口统一 `clamped()`。
- 参数通过 `EasedVisualParams` 以约 120ms 指数趋近目标，避免滑杆跳变与预设硬切；每帧只更新 float 字段，不构造对象。
- 画风切换：旧 Renderer 用 `saveLayerAlpha` 淡出、新 Renderer 全量绘制，320ms 交叉淡入；切换不重置粒子池。
- 配色切换：`ActivePalette` 在 300ms 内逐通道插值，背景 shader 在过渡期重建、稳态不重建。

---

## 6. 画质与性能

### 6.1 档位

| 档位 | 渲染缩放 | 粒子上限 | 频谱历史 | 光晕层数 | AGSL |
| --- | --- | --- | --- | --- | --- |
| 高清 HIGH | 1.0 | 220 | 56 | 3 | 开 |
| 均衡 BALANCED | 1.0 | 140 | 40 | 2 | 开 |
| 性能 PERFORMANCE | 0.72 | 72 | 24 | 1 | 关 |

- `AUTO` 从均衡起步；连续 2 个 60 帧窗口 p95 > 19.5ms 降一档；连续 4 个窗口 p95 < 12.5ms 升一档；中间区间重置计数，避免画质抖动。
- 性能档把场景先渲染到 72% 离屏位图再拉伸，降低像素填充成本；分配失败时直接全分辨率渲染。
- 页面不可见（`isShown` / window visibility）时停止自发帧循环；`onDetachedFromWindow` 释放离屏位图；`release()` 释放 shader 与历史缓冲。

### 6.2 稳态零分配

- 音频帧在固定 `FloatArray(256/64)` 内重采样，不新建数组；
- RenderContext / ActivePalette / 四个 Renderer 的 Paint、Path、历史缓冲、粒子数组全部预分配；
- `EasedVisualParams.approachTo` 逐字段更新，不 `copy()`；
- 频谱历史读取是环形数组下标运算；粒子池按容量预分配、生命周期内复写数值；
- 唯一在稳态外（切换/截图时）出现的分配：配色快照、离屏位图、保存对话框。

### 6.3 遥测

`VisualizerView.telemetry(): RenderTelemetry` 提供：

- `fps`：500ms 窗口平均；
- `p95FrameMs`：60 帧窗口 p95；
- `droppedFrames`：>20ms 帧计数；
- `qualityLevel`：当前实际档位标签。

Debug 诊断面板（D 负责的入口）可直接读取该 API 输出帧率/画质报告。

---

## 7. AGSL 光晕与回退

- API 33+ 构造 `RuntimeShader`，AGSL 片元着色器实现径向衰减 + 双色混合 + 呼吸；
- uniform 逐帧更新（`uCenter/uRadius/uColorA/uColorB/uIntensity/uTime`），复用 shader 对象；
- 构造失败、绘制异常、低于 API 33、或当前画质档关闭 AGSL 时，`AuraShader.draw` 返回 false，`BackgroundPainter` 回退 Canvas 径向渐变；
- 回退路径不依赖 shader 类型，低版本代码不会引用 `RuntimeShader`。

---

## 8. 截图、海报与手势

### 8.1 截图

```kotlin
val bitmap = visualizerView.capture(width = viewWidth, height = viewHeight)
```

- 按目标分辨率重新执行一次完整渲染（而非缩放屏幕截图），与屏幕视觉一致且清晰；
- 截图时 `dt = 0`，不会推进粒子/弹簧状态；
- `StageFragment` 的截图按钮走 `capture()`，再交给 `ArtworkRepository` 落盘。

### 8.2 2K 海报

```kotlin
val poster = visualizerView.capturePoster(
    width = 1080,
    height = 1920,
    spec = PosterSpec(
        title = "雨夜霓虹",
        subtitle = "呼吸线 · 霓虹",
        meta = "2026.12.03 21:40",
        footer = "把每一首歌，画成一条会呼吸的线"
    )
)
```

- 画布 + 底部渐暗遮罩 + 标题/副标题/时间/页脚 + `ECHOCANVAS` 品牌字；
- 文字使用 `TextUtils.ellipsize` 防溢出，颜色取当前配色强调色；
- 工坊海报按钮走同一 API，保存到作品库。

### 8.3 手势 API

```kotlin
visualizerView.setGestureListener(object : VisualizerView.GestureListener {
    override fun onStyleStep(direction: Int) = viewModel.stepStyle(direction)
    override fun onPaletteStep(direction: Int) = viewModel.stepPalette(direction)
    override fun onResetRequested() = viewModel.resetParams()
})
```

- 左右滑：切换画风；上下滑：切换配色（阈值 48dp，避免误触）；
- 长按：冻结当前画面；松手恢复；
- 双击：重置为默认视觉；
- 声场页已接入；工坊预览不启用手势以免与滚动冲突。

---

## 9. 视觉回归基线（4 × 5 × 3）

计划矩阵：4 种画风 × 5 套配色 × 3 个画质档 = 60 张截图。

操作流程（真机/模拟器）：

1. 打开 App → 声场页，启动演示曲、本地歌曲或麦克风；
2. 固定一个演示帧（或打开调试入口注入静态 `AudioFrame`）；
3. 依次切到 4 画风、5 配色；
4. 每个组合同时导出 `telemetry()` 数据；
5. 在设置中切换「高清/均衡/性能」重复；
6. 以「画风-配色-画质」命名（如 `breathing-aurora-high.png`）入库存档；
7. 修改渲染相关 PR 时用同一脚本复截，逐张对比。

### 9.1 已采集验收截图（模拟器 API 36 · 2026-12-03）

当前先提交 7 张端到端验收截图（720×1280 模拟器），完整的 4×5×3 基线矩阵仍需按上述流程补采。

| 场景 | 截图 |
| --- | --- |
| 声场 · 呼吸线 + 极光（初始） | ![stage-breathing-aurora](screenshots/stage-breathing-aurora.png) |
| 工坊 · 呼吸线 + 极光（默认预设） | ![workshop-breathing-aurora](screenshots/workshop-breathing-aurora.png) |
| 工坊 · 频谱山 + 余烬（切换后） | ![workshop-ridge-ember](screenshots/workshop-ridge-ember.png) |
| 工坊 · 6 参数滑杆 | ![workshop-params](screenshots/workshop-params.png) |
| 工坊 · 保存预设（内置只读提示） | ![workshop-save-dialog](screenshots/workshop-save-dialog.png) |
| 声场 · 手势切到频谱山 + 余烬 | ![stage-ridge-ember-gesture](screenshots/stage-ridge-ember-gesture.png) |
| 作品库 · 工坊 2K 海报落盘 | ![gallery-poster](screenshots/gallery-poster.png) |

> 视觉引擎使用确定性随机种子（`RenderMath.hash01`）与固定相位，同一画风/配色/参数组合可复现同一构图；音频驱动的粒子仍需固定 `AudioFrame` 才能逐像素一致。

---

## 10. 验证方式

```bash
# Windows
gradlew.bat :app:testDebugUnitTest :app:assembleDebug

# Git Bash / macOS / Linux
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

已覆盖的单测：

- `RenderMathTest`：缓动单调性、颜色插值端点、确定性随机、对比度；
- `VisualPalettesTest`：5 套配色完整性、深色底、对比度；
- `QualityControllerTest`：固定档位、AUTO 两窗口降档、四窗口升档、中间区间不抖动；
- `ParticlePoolTest`：容量夹取、确定性、有限坐标、减少动效冻结、节拍爆发；
- `FrameSnapshotTest`：任意长度重采样、节拍冷却、电平上升/静音衰减；
- `EasedVisualParamsTest`：缓动收敛、极端目标夹取；
- `WorkshopParamTest`：6 参数双向映射、夹取、单字段更新。

模拟器验收（API 36 x86_64，2026-12-03）已确认：

- 冷启动进入声场，呼吸线画布可见、空态文案正常；
- 工坊正常打开，加载内置预设「极光呼吸」；画风/配色 chips 可选中，实时预览同步变化；
- 6 个参数滑杆与画质 chips 正常渲染，数值以百分比显示；
- 「保存预设」弹出命名对话框，内置预设提示只读；确认后 Snackbar 显示「已保存」；
- 返回声场后自动应用刚保存的预设（选中频谱山 + 余烬）；
- 工坊「保存海报」生成 2K 海报并成功进入作品库（缩略图包含标题排版）；
- 声场画布手势：左右滑切画风、上下滑切配色、双击重置均生效；
- Logcat 无崩溃、无 shader 编译异常。

真机验收仍建议补：

- 中端机 p95 ≤ 16.7ms、5 分钟掉帧 < 5%；
- 低端机性能档 ≥ 30fps；
- API 33+ AGSL 生效、API < 33 回退无花屏；
- 后台/锁屏/切页后帧循环停止，回前台恢复；
- 海报 2K 输出清晰、无 UI 残影。

---

## 11. 对外接口与依赖

### 11.1 `VisualizerView` 对外方法

| 方法 | 用途 |
| --- | --- |
| `submitFrame(AudioFrame?)` | 消费音频帧；null 表示音源停止 |
| `setParams(VisualParams)` | 更新画风/配色/6 参数（带缓动） |
| `setPreset(VisualPreset)` | 应用预设 |
| `setQuality(RenderQuality)` | 切换 AUTO/HIGH/BALANCED/PERFORMANCE |
| `setReducedMotion(Boolean)` | 减少动效（静态/低动效） |
| `capture(width, height): Bitmap?` | 当前画布离屏截图 |
| `capturePoster(width, height, PosterSpec): Bitmap?` | 2K 海报合成 |
| `telemetry(): RenderTelemetry` | 帧率/p95/掉帧/实际档位 |
| `setGestureListener(listener)` | 手势回调 |
| `release()` | 页面销毁时释放资源 |

### 11.2 依赖关系

- 上游：`AudioFrameSource`（A/侍家豪）提供帧；`SettingsRepository` 提供画质与减少动效；`PresetRepository` 提供预设。
- 下游：`ArtworkRepository`（C/罗政）负责截图/海报落盘与分享。
- 页面装配：D/李怀钦的声场页只替换画布；工坊由本线负责，保存结果通过 `settings.lastPresetId` 与 `WorkshopResult` 回传声场页。

### 11.3 工坊行为约定

- 内置预设只读：在工坊中「保存」会生成自定义副本，另存为永远生成新 id；
- 保存后写入 `lastPresetId`；声场页 `onResume` 检查并应用新预设；
- 预览使用本地合成音频帧，不依赖音乐权限，保证空设备可演示；
- 海报保存使用当前预设标题，落盘后进入作品库。

---

## 12. 已知取舍与后续

1. **60 张基线未全量采集**：已提交 7 张模拟器验收截图；完整 4×5×3 矩阵需按 §9 流程在真机补采。
2. **工坊滑杆同步**：使用 Material Slider + 状态回流，程序化更新用 `syncing` 防回环。
3. **P1 未做**：第 5 画风「流体织网」（AGSL/弹簧网格）、画风过渡编辑器、可选水印。
4. **播放服务与音频编译修正**：本线只替换画布与工坊；音频/服务链路由 A 线负责。为让工程可编译并跑通验收，合并时对 A/D 线的既有阻塞做了最小修正：Media3 API 不匹配（`seekToNextMediaItem`、`RingBuffer` 索引、`Visualizer` 构造、通知服务）、`MediaStoreScanner` 的非法列、`MicFrameSource` 权限 lint、导航参数 `-1L`。行为语义未改变，最终仍由对应负责人复核。
5. **2026-12-03 合并 origin/main（PR #3 真实播放/曲库）**：音频与曲库采用 A 线真实实现，视觉/工坊/声场手势保留。集成时新增两项关键修复：
   - ExoPlayer 只能在创建线程访问：播放控制器轮询改为主线程 scope，session 读取用 `withContext(Dispatchers.Main.immediate)`；
   - 主线程轮询与睡眠定时由 `Thread.sleep` 改为挂起 `delay`，避免 ANR/启动卡在 Splash。
   合并后在模拟器验证：MediaStore 导入并播放测试音频、降级帧源（拒绝录音权限时）可正常驱动画布。
6. **声场空态 CTA 与底部面板重叠**（既有布局问题，非视觉引擎）：`stage_empty` 的两个按钮被 `stage_panel` 覆盖，无法点击；当前验收通过乐库播放进入主链路。建议 D 在声场页布局统一调整（隐藏空态期间的播放面板或重排 CTA）。
