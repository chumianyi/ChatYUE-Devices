# ChatYUE 4.0 概念版

Android 客户端，Kotlin + Jetpack Compose + Miuix。内置 twoyi 引擎在本机运行一个 Android 容器，对话与设备操作在客户端完成；云端智能体通过服务端协议接入。

## 功能

- 智能体：云端预置智能体与本地自建智能体，自建数据只存本机。
- 对话：本地聊天记录落本机；配置对话模型 Key 后走模型接口回复。
- 主题：Material 3 与 Miuix 两套主题运行时切换，跟随系统 / 浅色 / 深色。
- 容器：twoyi 引擎驱动的本机 Android 容器，画面由 SurfaceView 承载，点击、滑动、按键经引擎桥接注入。

## 安装

- 架构：arm64-v8a。
- 系统：Android 15（API 35）及以上。
- 从 Releases 下载 release APK，允许安装未知来源后安装。

## 构建

唯一构建线在 GitHub Actions（`.github/workflows/build.yml`）：推送 `main` 后自动拉取 ROM、编译、签名并上传 APK。

本地复现需要 JDK 21、Android SDK Platform 37、Build Tools 37.0.0：

```bash
# 获取两仪 ROM（约 200MB，不入库）
python3 scripts/fetch_rootfs.py

# 编译 release
./gradlew :app:assembleRelease
```

签名 keystore 不进仓库：CI 从仓库 Secret 解码 keystore 与密码后签名，本地未配置 Secret 时产出未签名 release 包。

## 目录

```
app/src/main/java/io/chatyue/   # UI、数据层、引擎控制器、主题
app/src/main/java/io/twoyi/     # twoyi 引擎桥接类
app/src/main/jniLibs/arm64-v8a/ # 引擎预编译 so
app/src/main/assets/            # rootfs.7z（构建期获取）、rom.ini
server/                         # 配套服务端参考实现
```

## 两仪容器来源

`rootfs.7z` 与引擎 so 取自 twoyi 官方 0.5.4 release。本项目只复用其引擎与 ROM，未使用 twoyi 自带界面代码。twoyi 源码许可见 LICENSE。

## 云端协议

客户端与服务端之间的连接信封、消息类型与事件序列见 `server/README.md` 与 `server/` 目录下的参考实现。服务端地址不在客户端代码中明文存放，由构建期注入的种子在运行时拼装。

## 许可

- 应用代码：见 LICENSE。
- twoyi 引擎与 ROM：MPL-2.0，版权归原作者。
