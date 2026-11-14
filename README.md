# 错题分析 · MistakeAnalyzer

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android CI](https://github.com/lingni-2025/MistakeAnalyzer/actions/workflows/android.yml/badge.svg)](https://github.com/lingni-2025/MistakeAnalyzer/actions/workflows/android.yml)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF.svg)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](https://developer.android.com/jetpack/compose)
[![Tests](https://img.shields.io/badge/unit%20tests-160%20passing-brightgreen.svg)](#测试)

一个**离线优先**的 Android 错题本：拍张照片就能把题目连同插图录进错题本，自动归类错因、
统计薄弱环节，并在需要时用你自备的 API Key 调用大模型做识别、讲解和出相似题。

> 所有错题数据、图片与统计都保存在手机本地。文字识别完全在设备上完成，识别过程不联网。

## 截图

| 概览 | 错题本 | 统计 | 错题详情 |
| :--: | :----: | :--: | :------: |
| ![概览](docs/screenshots/01-home.png) | ![错题本](docs/screenshots/02-list.png) | ![统计](docs/screenshots/03-stats.png) | ![详情](docs/screenshots/04-detail.png) |

| 详情 · 自动提取的插图 | 录入错题（含 AI 识别） | 关于 |
| :------------------: | :--------------------: | :--: |
| ![插图](docs/screenshots/05-detail-figures.png) | ![录入](docs/screenshots/06-edit.png) | ![关于](docs/screenshots/07-about.png) |

## 下载

预编译 APK 见 **[Releases](https://github.com/lingni-2025/MistakeAnalyzer/releases/latest)**：
`MistakeAnalyzer-4.1-debug.apk`（约 90MB，Debug 签名，arm64-v8a + x86_64）。

安装前需在系统设置里允许「安装未知来源应用」。也可以克隆后自行构建，见下方「构建」。

## 功能

| 模块 | 说明 |
| --- | --- |
| 错题录入 | 题目内容、我的答案、正确答案、错因说明，可附标题与来源 |
| 拍照 / 相册导入 | 图片复制到应用私有目录，不申请存储权限；支持手动裁剪掉无关内容 |
| **离线文字识别** | 双引擎流水线（PaddleOCR v4 + ML Kit），照片横躺会自动转正 |
| **插图自动提取** | 用文字框遮掉文字，剩下的墨迹团块裁成独立插图保存 |
| 去手写笔迹 | 按颜色分离彩色笔迹（蓝笔、红笔），黑笔无法分离会明确告知 |
| 分类与标签 | 10 个学科 + 自定义知识点 + 自由标签 |
| 错因分析 | 9 类错因（概念不清、计算失误、审题不清……），每类带定义与针对性建议 |
| 改进建议 | 根据错因分布、学科集中度、高频知识点与近期趋势，自动生成带优先级的建议 |
| 统计图表 | 学科分布、错因分布、时间趋势、高频知识点排行，全部用 Compose Canvas 手绘 |
| 搜索与筛选 | 关键词全文搜索，按学科与错因组合筛选 |
| AI 识别与分析 | 把错题照片交给多模态大模型识别题干、判断错因并回填表单 |
| AI 生成相似题 | 围绕知识点命题，情境与数据均有变化，附参考答案与解题要点 |
| AI 批改与掌握度 | 在 App 内作答后由 AI 批改讲解，连续答对 2 次自动判定「已掌握」 |
| 备份 | 错题、图片、插图打包成 zip 导出/导入，导入为追加，不覆盖现有数据 |
| 回收站 | 删除的记录先进入回收站，可恢复或彻底删除 |

## 文字识别：双引擎离线流水线

识别是这个项目里最花功夫的部分。只用 Google ML Kit 时，中文会被读成
`碱基对 → 破基对`、`造血干细胞 → 造血子细胞`、`∠C → 2C` 这类错字，
而错字比漏字更难发现，所以最终做了两套引擎：

| 环节 | 实现 |
| --- | --- |
| 页面方向 | 用行框宽高比判断页面是否横躺，横躺时在 0°/90°/270° 之间按「行框是否横排」择优 |
| 文字检测 | PaddleOCR v4 DB 模型：概率图 → 阈值化 → 连通域 → unclip 外扩 → 阅读顺序排序 |
| 文字识别 | PaddleOCR v4 识别模型：高度 48、CTC 贪心解码，字典 6623 个中文字符 |
| 召回补齐 | ML Kit 再整页识别一次，取**并集**：同一行以 Paddle 的结果为准，只被 ML Kit 检出的行补进来 |
| 插图提取 | 用检测到的文字框遮掉文字，剩余墨迹做连通域分析，按面积/长宽比/墨迹分布过滤碎片 |
| 置信度提示 | 多数行置信度偏低或含公式符号时，提示改用云端转写 |

并集合并（`domain/LineMerger.kt`）专门处理了三种切分不一致的情况：覆盖判重、
**重复前缀剥离**（ML Kit 把两行并成一框时）、**文字相似度判重**
（同一行的错字版本，如 `造血王细胞` / `造血干细胞`）。

两套模型都内置在 APK 里，**纯离线推理，不联网、不上传照片**。

## 技术栈

| 分类 | 选型 |
| --- | --- |
| 语言 / UI | Kotlin、Jetpack Compose、Material 3（按 iOS 视觉规范重绘） |
| 架构 | 单 Activity + Navigation Compose + ViewModel + StateFlow |
| 数据持久化 | 平台自带 SQLite（`SQLiteOpenHelper`），无 Room / KSP |
| 文字识别 | PaddleOCR v4（ONNX Runtime Android）+ Google ML Kit 中文 |
| 网络 | `HttpURLConnection` + `org.json`，无 Retrofit |
| 图表 | Compose `Canvas` 手绘，不引第三方图表库 |
| 图标 | 手写矢量 drawable |
| 测试 | JUnit，160 个纯 JVM 单元测试 |

整个项目**没有依赖注解处理器**，构建链很短。

## 项目结构

```text
app/src/main/java/com/mistake/analyzer/
├── ai/            大模型接入（OpenAI 兼容 /chat/completions）、提示词、JSON 解析
├── data/          数据库 schema、DAO、仓库、备份编解码、AI 设置
├── domain/        纯逻辑：统计、建议、错因风险、页面方向、行合并
├── ui/            导航、ViewModel、组件、各页面
└── util/          识别服务、Paddle/ML Kit 引擎、插图提取、图片处理、墨迹分离
app/src/main/assets/ocr/   内置识别模型（det / rec / 字典）
app/src/test/              160 个单元测试
docs/screenshots/          README 用的截图
```

## 构建

### 环境要求

- JDK 17
- Android SDK，需安装 **platform 37** 与对应 build-tools（`compileSdk = 37`）
- Gradle 用仓库自带的 wrapper，无需单独安装

### 命令

```bash
# 编译 Debug APK
./gradlew :app:assembleDebug

# 跑单元测试
./gradlew :app:testDebugUnitTest

# 产物位置
app/build/outputs/apk/debug/app-debug.apk
```

Windows 下用 `gradlew.bat`。首次构建需要联网下载依赖。

### 关于模型文件与体积

识别模型（检测 4.5MB + 识别 10.4MB + 字典）直接提交在 `app/src/main/assets/ocr/`，
克隆即可构建，无需额外下载。因此 Debug APK 约 **90MB**（已按 ABI 裁剪为 `arm64-v8a` + `x86_64`）。

如果要发布到应用商店，建议改用 ABI 分包或 Play Asset Delivery，只保留 `arm64-v8a` 大约能再减 15MB。

## 数据与隐私

- 错题、图片、插图、统计全部保存在本机数据库与应用私有目录。
- 应用**不含广告与统计 SDK**，除 `INTERNET` 外不申请其他权限。
- 只有你主动使用 AI 功能时，相关内容才会发送给**你在设置里自己填写并付费**的服务商。
- API Key 只保存在本机 `SharedPreferences`，本仓库不含任何密钥。

## 已知局限

这是诚实的边界说明，不是待办清单：

- **手写体**识别能力有限；黑笔/铅笔笔迹无法按颜色分离。
- **`∠`、`√` 等数学符号会丢**：PaddleOCR 中文字典不含这些字符，`∠C` 会被读成 `C`。
- 模糊、逆光、严重倾斜的照片仍可能读错或漏行。
- 应用商店之外分发的 APK 体积偏大（模型内置的代价）。

## 测试

```bash
./gradlew :app:testDebugUnitTest
```

160 个测试覆盖：插图提取的全部几何判据、页面方向判断、双引擎行合并、错因风险监测、
数据库建表与迁移、备份编解码、AI 响应解析、图片裁剪、统计计算等纯逻辑部分。

## 版本记录

见 [CHANGELOG.md](CHANGELOG.md)。

## 贡献

欢迎提 Issue 与 Pull Request。提交前请确保 `./gradlew :app:testDebugUnitTest` 全绿。

## 许可证

[MIT](LICENSE)

## 开发者

**凌霓**

如果这个应用对你有帮助，欢迎点个 Star ⭐
