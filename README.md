# ChatYUE（完全重构版 4.0）

> 本次为**完全重构**：UI 与业务逻辑全部使用 Kotlin + Jetpack Compose + 开源 Miuix 从零编写，不基于旧版页面。底层仅复用 twoyi 的**真引擎**（自编译 `libtwoyi.so`）与**官方 ROM**（`rootfs.7z`），不是概念模拟。

最低 Android 12（API 31）。

## 功能

- **智能体**：4 个云端预置 + 自建智能体，每个都有一张头像图片（GLM `cogview-3-flash` 免费图片模型生成，未配置 Key 时本地 Canvas 绘制兜底）。
- **本地聊天**：消息仅存本机，不上传云端；配置 GLM Key 后可获得云端智能体回复（`glm-4-flash`）。
- **主题切换**：Material 3 / 开源 Miuix（`top.yukonga.miuix.kmp:miuix-ui`）运行时切换，支持跟随系统/浅色/深色。
- **侧边栏**：ModalDrawer 导航（首页 / 智能体 / 本地聊天 / 两仪虚拟机 / 设置）。
- **两仪虚拟机**：真 twoyi 容器，本地运行官方 Android ROM；AI 通过 `Renderer.handleTouch` / `sendKeycode` 真实注入点击、滑动、按键操作手机。UI 不暴露任何 IP/端口。

## 目录结构

```
app/src/main/java/io/chatyue/     # 全新 UI 与业务逻辑（Compose）
  data/                           # 数据层（智能体、聊天、GLM 图片/对话）
  engine/                         # 虚拟机控制器与 SurfaceView
  theme/                          # M3 / Miuix 主题切换
  ui/                             # 全部页面
app/src/main/java/io/twoyi/       # 精简的 twoyi 引擎桥接类（剥离原 UI/埋点依赖）
app/src/main/jniLibs/arm64-v8a/   # 自编译 libtwoyi.so + 引擎所需 so
app/src/main/assets/              # rootfs.7z（构建前由脚本获取）、rom.ini
server/                           # 配套 TCP 服务端
```

## 构建

工具链：JDK 17、Gradle 9.5、AGP 9.3.1、Kotlin 2.4.20（AGP 内置）、compileSdk 37、NDK 不作要求（so 已预编译）。

```bash
# 1. 获取官方 ROM（约 200MB，因超过 GitHub 单文件限制未入库）
python3 scripts/fetch_rootfs.py

# 2. 编译
./gradlew assembleRelease
```

签名密钥不入库；`app/build.gradle.kts` 中的 signingConfig 使用本地路径，按需修改。

## 关于 ROM

`rootfs.7z` 来自 twoyi 官方 release（`https://github.com/twoyi/twoyi/releases`）。本项目只使用其引擎与 ROM，未使用 twoyi 自带的任何界面代码。twoyi 源码遵循 MPL-2.0，见 LICENSE。
