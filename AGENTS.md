# AGENTS.md — 接手本项目的代理先读这里

> 给 opencode / Codex / Cursor 等读取 `AGENTS.md` 的工具用。
> 完整版说明（架构地图、不可破坏的约定、踩过的坑）在 **[CLAUDE.md](CLAUDE.md)**，开工前请一并读过。

## 项目

Android 错题本应用（`com.mistake.analyzer`），Kotlin + Jetpack Compose，离线优先：
拍照录入 → 双引擎离线 OCR → 插图自动提取 → 错因分析与统计。

- 版本 `4.1`（`versionCode 23`），许可证 MIT，版权人 **凌霓**（署名不可移除）
- 仓库：https://github.com/lingni-2025/MistakeAnalyzer

## 立即验证基线

```bash
./gradlew :app:testDebugUnitTest    # 应 160 passed，0 failed
./gradlew :app:assembleDebug        # 产物约 90MB
```

环境：JDK 17、Android SDK 含 **platform 37**、用仓库自带 Gradle wrapper。
**Windows 上项目路径必须纯 ASCII**（中文目录会被 AGP 拒绝）。

## 三条最容易踩的硬约束

1. **不要用 shell 改写源码文件**（曾把 Kotlin 写成 GBK 导致编译失败，靠整文件重写救回）。
2. **`app/src/main/assets/ocr/*.onnx` 三个模型文件必须保留**，删掉即识别功能不可用。
3. **识别结果只能追加、不能静默覆盖**用户文字；只有用户主动点「云端转写」才替换。

## 待办（按价值）

`∠`/`√` 等数学符号丢失 → 180° 颠倒无法自动判定 → 图区噪声行 → 识别速度 → Release 签名 → UI 抛光。

详细背景、判据与实测数据见 [CLAUDE.md](CLAUDE.md)。
