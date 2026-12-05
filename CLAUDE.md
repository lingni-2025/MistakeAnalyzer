# CLAUDE.md — 接手本项目的代理必读

这份文件写给下一个接手代码的编码代理。按顺序读完这一页就能开工，不需要先通读 11000 行源码。

## 这是什么

Android 错题本应用（`com.mistake.analyzer`），Kotlin + Jetpack Compose，**离线优先**：
拍照录入错题 → 双引擎离线 OCR 识别文字 → 自动提取题目插图 → 归类错因 → 统计与练习。

- 版本：`versionName 4.1` / `versionCode 23`
- 许可证：MIT，版权人 **凌霓**（署名不得移除）
- GitHub：https://github.com/lingni-2025/MistakeAnalyzer

## 30 秒上手

```bash
./gradlew :app:testDebugUnitTest    # 160 个单元测试，改动后必须全绿
./gradlew :app:assembleDebug        # 产物 app/build/outputs/apk/debug/app-debug.apk（约 90MB）
```

Windows 用 `gradlew.bat`。环境要求：**JDK 17**、Android SDK 需有 **platform 37**、Gradle 用仓库自带 wrapper（9.6.0）。
首次构建需联网拉依赖；识别模型已提交在 `app/src/main/assets/ocr/`，无需额外下载。

> **Windows 上项目路径必须是纯 ASCII**。放在含中文的目录（如 `D:\项目\...`）时，AGP 会直接拒绝构建：
> `Your project path contains non-ASCII characters`。解压/克隆时请选 `D:\work\MistakeAnalyzer` 这类路径。

## 架构地图（按需读文件，不要全量读）

| 路径 | 职责 |
| --- | --- |
| `app/src/main/java/com/mistake/analyzer/ui/AppNavigation.kt` | 路由与底部标签栏，新增页面从这里接 |
| `ui/MistakeViewModel.kt` | 唯一 ViewModel，StateFlow 暴露状态 |
| `ui/screens/*.kt` | 各页面；`EditScreen.kt` 最大（约 1000 行），OCR 交互都在这里 |
| `ui/components/Common.kt` | `SectionCard`、`HairlineDivider`、`IosFilterChip` 等复用组件 |
| `ui/theme/Theme.kt` | iOS 视觉规范（配色、字号阶梯、圆角） |
| `util/OcrService.kt` | OCR 总调度：方向判断 → 双引擎识别 → 并集 → 图注过滤 → 插图提取 |
| `util/PaddleOcrEngine.kt` | PaddleOCR v4 的检测 + 识别（ONNX Runtime，纯离线） |
| `util/FigureExtractor.kt` | 纯函数插图检测：文字遮罩 → 连通域 → 过滤 → unclip |
| `util/ImageStore.kt` / `ImageCropper.kt` / `InkSeparator.kt` | 图片落盘、裁剪、按颜色分离彩色笔迹 |
| `domain/LineMerger.kt` | 双引擎结果合并（覆盖判重、前缀剥离、相似度判重） |
| `domain/OcrRiskDetector.kt` | 判断识别是否可信（公式符号 + 逐行置信度） |
| `domain/StatsCalculator.kt` / `AdviceEngine.kt` | 统计聚合与改进建议（纯逻辑，好测） |
| `data/*.kt` | SQLite schema/DAO/仓库、备份编解码、AI 设置 |
| `ai/*.kt` | OpenAI 兼容接口、提示词、JSON 解析、转写结果解析 |

**设计取向**：纯逻辑尽量放进 `domain/` 或 `util/` 的 Kotlin object，不碰 Android API，
这样能写 JVM 单测（现有 16 个测试文件、160 个用例就是这么做出来的）。

## 不可破坏的约定

改动前请确认这几条，破坏代价都很高：

1. **版本号一致**：改 `versionName` 时同步 `versionCode`，且与打包出的 APK 文件名一致（历史上因此让用户装错包）。
2. **数据库迁移**：`data/DbSchema.kt` 的 `DB_VERSION` 与 `upgradeStatements` 必须成对推进，`DbSchemaTest` 会跑真实 SQLite 验证建表与升级。
3. **备份向后兼容**：`BackupCodec.kt` 新增字段只允许"读时可选"，旧备份必须仍能导入（有专门测试）。
4. **绝不静默丢用户文字**：识别结果默认**追加**，只有用户主动点「云端转写」才替换（`EditScreen` 里 `questionBeforeOcr` 快照就是为此存在）。
5. **插图过滤的三条判据**（`FigureExtractor.isFigureLabel`）：几乎整行在图内 → 图注；短标注中心在图内 → 图注；极短且贴图 → 图注。放宽任何一条都会把题干吃掉。
6. **识别流水线顺序**：方向判断 → 检测 → 识别 → 并集 → 图注过滤 → 插图提取。并集必须保留"同一行以 Paddle 为准"的语义。
7. **注释用中文，解释"为什么"而非"做了什么"**；已知限制要诚实写在注释和 README 里，不要粉饰。

## 已知问题（按价值排序，可直接开工）

1. **`∠`、`√` 等数学符号丢失**：PaddleOCR 中文字典（6623 字）不含这些字符，`∠C` 只会输出 `C`。
   方向：识别后做符号后处理（结合行内容猜测），或换含符号的字典/模型。
2. **180° 颠倒无法自动判定**：`∠` 之外的另一处硬伤。行框宽高比只能判断"横躺"，90° 与 270° 都让行框变横。
   已给用户手动旋转按钮（缩略图右下角）。若要做自动，需要方向分类模型（会加依赖与体积）。
3. **噪声行**：图区边缘碎片会被识成 `E`、`X`、`H` 这类单字母行。想过滤又怕误伤 `A/B/C/D` 选项，需要更细判据。
4. **速度**：一页现在跑 Paddle 检测 + 逐行识别 + ML Kit 整页识别，约是纯 ML Kit 的两倍。
   可考虑：置信度够高时跳过 ML Kit 补召回。
5. **APK 90MB**（模型内置）。已按 ABI 裁剪到 arm64 + x86_64；若要上架应做 ABI 分包或 Asset Delivery。
6. **Release 是 Debug 签名**。正式分发需要配置 `signingConfigs`，keystore 与密码**绝不能**进仓库。
7. **UI 细节**：Material 按钮仍是胶囊形（iOS 应为圆角矩形）、大标题不可折叠、无转场动画。

## 代码风格

- 中文注释，写清权衡与实测数据（例如"阈值 0.42 会让识别大面积返回空"这种结论要留在代码旁）。
- 不引入注解处理器（没有 Room/KSP），持久化用平台 `SQLiteOpenHelper`。
- 网络用 `HttpURLConnection` + `org.json`，图表用 Compose `Canvas` 手绘，图标用手写矢量 drawable。
- 新增纯逻辑请配 JUnit 测试，测试放 `app/src/test/java/com/mistake/analyzer/` 对应目录。

## 踩过的坑（别重复）

| 坑 | 后果 |
| --- | --- |
| 用 PowerShell `Set-Content` 改写源码 | 文件被写成 GBK/乱码，编译失败（已发生过两次，靠整文件重写才救回） |
| 管道里用 `Select-Object -First N` 截断长进程 | 上游进程被强杀，退出码 1，看起来像"命令失败"其实是截断 |
| 以为 ML Kit 的行顺序是阅读顺序 | 实际按**图像位置**排序，据此判断颠倒恒为假 |
| 提高检测框概率阈值 | 实测 0.35 → 0.42 后 30 个框只有 8 个能出字，反而回退到 ML Kit 错字 |
| 只换识别模型不换检测 | 用 ML Kit 的紧贴行框喂 Paddle 识别，效果比原方案更差 |
| 删除 `assets/ocr/*.onnx` | 识别直接不可用；这三个文件必须保持提交 |

## 提交前自检

```bash
./gradlew :app:testDebugUnitTest          # 必须 0 失败
git status                                 # 不应出现 build/、local.properties
grep -r "sk-" app/src                      # 不应有硬编码 API Key
```

CI（`.github/workflows/android.yml`）会在 push 后自动跑测试与构建，保持绿灯。
