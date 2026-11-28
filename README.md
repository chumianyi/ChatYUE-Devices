# ChatYUE 4.1 概念版

Android 客户端：Kotlin + Jetpack Compose + Miuix。内置两仪（twoyi）引擎，在本机私有目录解压官方 ROM 并启动一个 Android 容器；智能体通过视觉模型看容器画面，再把点击、滑动注入容器。

- 最低系统：**Android 15（API 35）**，arm64-v8a
- 编译目标：API 37 / build-tools 37.0.0
- 安装包：约 **267 MB**（含 202 MB 两仪官方 ROM，未压缩存放；含 ML Kit 中文识别模型）

## 功能

- **主对话**：启动即进入对话页，流式输出、思考过程折叠、Markdown、推荐问题、切换智能体、新会话。
- **云端智能体**：服务端目录 4 个（墨舟 / 青梧 / 白鹭 / 砚台），头像由 GLM 图片模型生成并缓存在本地；未登录时使用随包内置头像与服务端同款目录。
- **自建智能体**：名称、定位、System 提示词、主题色、模型档位；头像必须由图片模型生成（客户端裁掉水印），数据只写本机文件，不进入云端目录。
- **本机对话**：自建智能体通过 `local.chat` 通道调用模型，服务端不落库、不建会话；云端智能体会话按账号同步。
- **设备页**：两仪容器本机启动，SurfaceView 承载渲染；`PixelCopy` 取帧 → 本机 ML Kit 文字识别出可点元素清单 → 视觉模型挑元素编号 → `Renderer.handleTouch/sendKeycode` 注入。点击、长按、滑动、返回 / 主屏 / 多任务都是真实触摸事件。
  坐标不靠模型估：模型只说点「哪个元素」，落点由本机用文字框中心算出来，误差小于一个字高。
- **虚拟化引擎**：本机容器基于 twoyi 0.5.4 构建；启动页复刻 twoyi 原版的初始化界面（四色加载环、分阶段提示、真实内核启动日志滚动），品牌文案在本产品中显示为「虚拟化」。
- **两套主题**：Material 3（纸感 + 衬线标题）与 Miuix（大圆角、澎湃蓝）运行时切换，明暗跟随系统或手动。
- **侧边栏**：手机为抽屉，宽度 ≥840dp 自动切成常驻侧栏；页面状态不丢失。
- **新手引导**：三页，登录可跳过；未登录时云端对话会引导登录。
- **本机优先**：对话、智能体、头像存应用私有目录；不展示任何服务端地址。

## 开源致谢与协议

本机虚拟化容器基于 **twoyi**（作者 weishu，<https://github.com/twoyi/twoyi>）构建，
引擎桥接、启动初始化页面沿用其设计。twoyi 采用 **MPL-2.0**，
本项目保留其源文件版权头，协议全文随包附带于 `assets/license/MPL-2.0.txt`，
应用内「设置 → 关于 → 查看 MPL-2.0 协议全文」可直接阅读。

产品界面将「两仪」品牌文案展示为「虚拟化」，代码来源与协议声明不变。

## 目录

```
app/src/main/java/io/chatyue/
  core/Store.kt          本机状态（登录 Cookie、主题、引导、会话 ID）
  net/CloudClient.kt     WebSocket 信封、流式对话、头像、生图、手机动作
  data/Repo.kt           智能体仓库、聊天存档、头像缓存
  vm/Vm.kt               容器状态机、Surface 渲染、PixelCopy 取帧、输入注入
  vm/PhoneActor.kt       取帧 → 读屏 → 决策 → 执行 的操作循环
  vm/ScreenText.kt       ML Kit 中文文字识别，产出带坐标的元素清单
  ui/BootScreen.kt       twoyi 原版初始化页的 Compose 复刻（MPL-2.0）
  ui/                    对话 / 智能体 / 编辑 / 设备 / 设置 / 引导 / 组件
  theme/                 Material 3 + Miuix 双主题
app/src/main/java/io/twoyi/
                         两仪引擎桥接（Renderer / LocalSocket / ROM 管理）
app/src/main/jniLibs/arm64-v8a/
                         libtwoyi.so / libloader.so / libadb.so / libOpenglRender.so
app/src/main/assets/
                         rootfs.7z（构建期从官方 0.5.4 APK 取）、rom.ini、4 张头像
server/                  云端服务端参考实现（不打包进 APK）
```

## 构建

唯一构建线在 GitHub Actions：`.github/workflows/build.yml`。推送 `main` 后自动安装 API 37 平台、拉取两仪官方 ROM、编译、签名、校验包体与签名，并发布 Release。

本地复现需要 JDK 21、Android SDK Platform 37（当前在 canary 通道）、Build Tools 37.0.0：

```bash
python3 scripts/fetch_rootfs.py     # 取官方 ROM（约 202MB，不入库）
./gradlew :app:assembleRelease
```

签名材料不进仓库：CI 从 Secrets 解码 keystore。未配置时产出未签名包。

## 服务端协议

`server/PROTOCOL.md` 记录了 v1/v2 与 v3 增量。客户端使用的类型：

| 类型 | 用途 |
|---|---|
| `register` / `login` / `resume` | 账号与 30 天 Cookie |
| `agents.list` / `avatar.get` | 4 个云端智能体与头像（JPEG base64） |
| `agent.chat` | 云端智能体流式对话，服务端落库 |
| `local.chat` | 自建智能体对话，不落库、不建会话 |
| `image.generate` | 文生图（`cogview-3-flash`），只回 base64 |
| `phone.act` | 屏幕截图 + 任务 → 一个结构化动作 |

服务端地址与密钥由构建期注入，界面不显示。

## 两仪来源与许可

`rootfs.7z`、`libtwoyi.so`、`libloader.so`、`libadb.so`、`libOpenglRender.so` 取自 twoyi 官方 0.5.4 release；本项目只复用引擎与 ROM，未使用其界面代码。twoyi 以 MPL-2.0 发布，版权归原作者。应用自身代码许可见 `LICENSE`。

## 已知边界

- 容器内是两仪官方 ROM（Android 9），不是宿主系统；宿主只负责渲染与输入。
- 首次启动需要解压 202 MB 镜像，低端机可能耗时数分钟。
- 视觉决策每步一次请求，网络差时动作会变慢；界面会显示当前步与耗时状态。
- 离开设备页只释放渲染窗口，容器进程留在后台；再次进入点「接回画面」即可，不会重新开机。
- Android 12 起系统会限制应用的幽灵进程数量；若反复开机失败，需要执行一次：
  `adb shell settings put global settings_enable_monitor_phantom_procs false`。设备页的失败面板可直接复制这条命令。
