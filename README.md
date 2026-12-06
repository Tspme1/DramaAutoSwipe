# DramaAutoSwipe

一款基于 Android 无障碍服务与本地离线 OCR 的短剧自动翻页助手，提供拟人化滑屏轨迹模拟与多平台识别方案配置。

## 核心特性

- **多策略智能触发**
  - 支持基于无障碍节点文本/描述的快速关键词检测，并可要求仅在检测到“广告”等锚点字样时触发，降低误滑率。
  - 内置完全离线的 `PP-OCRv6` 模型（基于 ONNX Runtime，`det.onnx` / `rec.onnx` / `dict.txt`），不依赖网络或 GMS 服务；当画面采用自定义渲染导致无障碍节点不可见时，自动通过无障碍截屏（API 30+）配合区域 OCR 兜底识别。
- **自定义识别方案**
  - 支持多套识别方案切换、编辑与删除（默认方案受保护不可删除）。
  - 支持导入截图并在全屏视图中直观框选横屏 / 竖屏识别区域，即时验证 OCR 识别效果。
- **拟人化手势引擎**
  - 内置慢速 / 中速 / 快速 / 拟真四档滑动节奏，支持自定义拟真区间。
  - 支持短 / 中 / 长三档滑屏距离调节，以及支持横屏自适应方向调整。
  - 采用贝塞尔曲线偏移与缓动采样生成自然手指轨迹，支持单次滑动延迟、随机抖动及首页轨迹实时预览与一键演示。
- **无障碍权限自动恢复（可选）**
  - 若通过 ADB 授予一次 `WRITE_SECURE_SETTINGS` 权限，应用可在启动时自动恢复无障碍服务绑定，减少部分系统后台清理后手动重新授权的繁琐操作；应用正常划掉退出时无须驻留多余后台。
- **Modern UI**
  - 采用 Jetpack Compose + Material 3 打造，具备通透玻璃质感卡片与自适应浅色 / 深色主题。

## 技术栈与环境要求

- **开发语言**：Kotlin 2.3.20
- **UI 框架**：Jetpack Compose (BOM `2026.03.01`) + Material 3
- **构建配置**：AGP `9.0.1`、`compileSdk = 37`、`targetSdk = 37`、`minSdk = 26`、Java / Kotlin Toolchain `17`
- **架构指令集**：`arm64-v8a`
- **本地推理**：`com.microsoft.onnxruntime:onnxruntime-android:1.21.1`

## 权限说明

- `BIND_ACCESSIBILITY_SERVICE`：读取界面控件节点、执行无障碍截屏（Android 11+）以及派发拟人化滑动手势（核心功能必需）。
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` & `POST_NOTIFICATIONS`：在开启自动翻页会话期间提供前台保活与状态通知。
- `WRITE_SECURE_SETTINGS`（可选，需通过 ADB 授权）：用于在系统清理无障碍绑定后，打开应用时自动重新启用无障碍服务。

## 构建与安装

1. 克隆仓库并在项目根目录确认本地 Android SDK 路径（Android Studio 会自动生成 `local.properties`）。
2. 执行单元测试与 Debug APK 构建：

```bash
./gradlew testDebugUnitTest assembleDebug
```

3. 使用 ADB 安装到已连接的 `arm64-v8a` 设备：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

4. （可选）通过 ADB 授予安全设置写入权限，实现打开应用自动恢复无障碍服务：

```bash
adb shell pm grant com.example.dramaautoswipe android.permission.WRITE_SECURE_SETTINGS
```

## 免责声明

本项目仅供学习交流与无障碍辅助交互技术研究使用，请在遵守相关平台服务协议与法律法规的前提下使用。
