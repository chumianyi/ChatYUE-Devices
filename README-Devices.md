# ChatYUE Android 多端

同一份 Java 源码，通过 `com.chatyue.device` meta-data 切换四套设备形态：

| 变体 | applicationId | minSdk | 说明 |
| --- | --- | --- | --- |
| phone | `com.chatyue.app` | 3 | 原 Android 3.1 手机版 |
| tablet | `com.chatyue.app.tablet` | 14 | 左栏常驻、右侧替换详情，无返回按钮 |
| tv | `com.chatyue.app.tv` | 21 | Leanback / D-pad 焦点，原生控件大屏 |
| wear | `com.chatyue.app.wear` | 20 | 小屏紧凑布局，手表原生控件 |

构建不依赖 Gradle/AGP，直接使用 Android SDK 的 aapt2、javac、d8、zipalign、apksigner；由 `.github/workflows/android-multi.yml` 在 GitHub Actions 中一次产出四套 APK。

本地预览：

```sh
ANDROID_SDK=/path/to/android-sdk sh scripts/build_apk.sh
```

产物写入 `build/ChatYUE-3.1-{phone,tablet,tv,wear}.apk`。`build/` 与签名文件不入库。
