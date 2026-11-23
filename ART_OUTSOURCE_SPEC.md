# 美术与音效外包交付说明（Chokehold Execution / `chokehold_execution`）

本源码包已内置完整的纯代码兜底渲染与原版音效占位，美术与音效资源按下方**固定路径、尺寸与 UV 坐标**制作并放入对应目录后，**无需修改任何 Java 代码即可自动替换生效**。

> **免编译测试技巧**：外包同学在调试贴图与音效时，无需配置 Java/Gradle 环境——只需将 `assets/chokehold_execution/...` 打包为一个标准 Minecraft 1.20.1 资源包（含 `pack.mcmeta`），在游戏中按 `F3 + T` 即可实时热重载预览效果。

---

## 1. 贴图资产规范（PNG, RGBA 32-bit）

放置根目录：`src/main/resources/assets/chokehold_execution/`

### 1.1 角力 HUD 精灵图：`textures/gui/grapple_hud.png`
- **画布尺寸**：`256 × 256` 像素（透明底）
- **代码实际采样 UV 坐标**（务必严格对齐像素坐标，出自 `ExecutionHudOverlay.java`）：

| 元素 | 画布位置 `(u, v)` | 宽高 `(w × h)` | 视觉与设计要求 |
| :--- | :--- | :--- | :--- |
| **平衡条底槽** | `(0, 0)` | `160 × 10` | 深色半透明底槽 + 边框；左右两端各 `20%`（即 `0~32px` 与 `128~160px`）建议带暗红警示区；正中 `x=80` 处有白色中心刻度线 |
| **绞杀进度条底槽** | `(0, 16)` | `160 × 6` | 暗色细长底槽，与上方平衡条对齐 |
| **绞杀进度条填充** | `(0, 24)` | `160 × 6` | 暗金向绯红过渡的渐变充能条（代码会按进度 `0%~100%` 从左向右裁剪 `fillW` 绘制） |
| **平衡游标（菱形）** | `(168, 0)` | `8 × 8` | 高亮白色菱形/准星游标（代码会以中心对齐并在危险区施加抖动） |

*(注：`[A]` / `[D]` 提示键帽与下方 `虚弱 ×N  [ALT] 松手` 文本目前仍由代码自适应绘制，无需画入 `grapple_hud.png`)*

### 1.2 屏幕压迫暗角：`textures/misc/grapple_vignette.png`
- **画布尺寸**：`512 × 512` 像素
- **绘制方式**：全屏拉伸叠加，代码会动态修改 `ShaderColor`（正常状态偏深黑 `RGB(0.05, 0.05, 0.08)`，危险状态偏鲜红 `RGB(0.95, 0.15, 0.15)` 并随进度/心跳脉冲调整透明度）。
- **制作要求**：请使用**纯白色（`#FFFFFF`）+ Alpha 通道径向渐变**（中心完全透明，四周边缘渐变为不透明），以便代码通过顶点着色无缝切换黑/红压迫感。

### 1.3 终结冲击速度线：`textures/misc/impact_flash.png`
- **画布尺寸**：`512 × 512` 像素
- **绘制方式**：处决第 18 tick 打击瞬间全屏闪现 `3 ticks`（约 150ms）并快速衰减。
- **制作要求**：放射状漫画速度线 / 中心留空的冲击波纹理（白色/浅灰为主，透明背景）。

---

## 2. 音效资产规范（OGG Vorbis, 44.1kHz, Mono/Stereo）

放置目录：`src/main/resources/assets/chokehold_execution/sounds/`
配置文件：`src/main/resources/assets/chokehold_execution/sounds.json`

目前 `sounds.json` 已映射到原版占位音效。制作完成 `.ogg` 后，只需将文件放入 `sounds/` 并把 `sounds.json` 中对应的 `"sounds"` 数组替换为 `"chokehold_execution:xxx"` 即可：

| SoundEvent ID | 触发时机 | 建议时长 | 听感描述 |
| :--- | :--- | :--- | :--- |
| `dash_whoosh` | 扑抓冲刺（`DASHING`） | `0.3 ~ 0.5s` | 干脆的破风扑击声 |
| `grapple_strain` | 角力挣扎/换向（`GRAPPLING`） | `0.4 ~ 0.8s` | 布料/护甲摩擦与肢体角力紧绷声 |
| `grapple_break` | 平衡跌破或 `ALT` 松手挣脱 | `0.3 ~ 0.5s` | 锁扣挣脱、沉闷弹开声 |
| `neck_snap` | 空手折断脖子终结（`EXECUTING` 第 18 tick） | `0.4 ~ 0.6s` | 沉重干脆的骨裂/扭断声 |
| `weapon_execute` | 武器处决终结（`EXECUTING` 第 18 tick） | `0.4 ~ 0.7s` | 利刃破空斩击 + 沉重命中闷响 |

---

## 3. 源码包目录速览

- `src/main/java/com/chokehold/client/ExecutionHudOverlay.java` — HUD 贴图加载、UV 采样与代码兜底实现
- `src/main/java/com/chokehold/client/ExecutionCameraController.java` — 侧视镜头、Roll 倾角、Trauma 震动与 3-tick 顿帧
- `src/main/java/com/chokehold/client/ExecutionAnimationHandler.java` — 冲刺/角力/武器处决/折颈程序化骨骼姿态
- `src/main/resources/assets/chokehold_execution/` — 贴图、音效与多语言文件目录
