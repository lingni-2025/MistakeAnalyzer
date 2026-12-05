# 交接说明（HANDOFF）

> 更新时间：2026-12-05　当前提交：`e9de2a1`　版本：`4.1`（`versionCode 23`）
> 接手前请先读 [CLAUDE.md](CLAUDE.md)，那份是给编码代理的开工说明；本文件是项目现状与交接清单。

## 一句话现状

功能完整、可构建、可安装、CI 全绿，已发布到 GitHub。**没有半成品代码**，
所有已知问题都是"能力边界"而不是"写了一半"。可以直接在此基础上继续迭代。

## 交付物

| 项目 | 位置 | 说明 |
| --- | --- | --- |
| 源码仓库 | https://github.com/lingni-2025/MistakeAnalyzer | 公开，MIT，`main` 分支 |
| Release | https://github.com/lingni-2025/MistakeAnalyzer/releases/tag/v4.1 | 附可安装 APK |
| APK 直链 | `releases/download/v4.1/MistakeAnalyzer-4.1-debug.apk` | 90.24 MB，Debug 签名 |
| 交接压缩包 | `错题分析-交接包-v4.1.zip`（约 31 MB） | 完整源码 + `.git` 历史，**不含 APK** |

> 压缩包内已排除 `build/`、`.gradle/`、`.kotlin/`、`local.properties`（构建缓存与本机 SDK 路径），
> 解压后可直接构建。APK 体积 90 MB，未放进压缩包，需要时从上面的 Release 链接下载。

## 已验证的事实（不是"应该可以"）

- `./gradlew :app:testDebugUnitTest` → **160 个用例，0 失败**
- `./gradlew :app:assembleDebug` → 产出 APK 90.24 MB
- **在全新目录 `git clone` 后重新构建**，测试与打包均通过（证明仓库自包含，模型已提交）
- GitHub Actions 在 Ubuntu runner 上**构建 + 测试全部通过**
- Release 资产实测 `HTTP 200`，大小 90.24 MB
- 真机/模拟器验证：录入、识别、插图提取、备份、回收站、关于页均有截图与日志佐证

## 功能清单

错题录入（拍照/相册）· 双引擎离线 OCR · 插图自动提取 · 去彩色手写笔迹 · 裁剪 ·
学科与知识点标签 · 9 类错因分析 · 改进建议 · 统计图表（学科/错因/趋势/高频知识点）·
搜索筛选 · AI 识别与分析 · AI 相似题 · AI 批改与掌握度 · 备份导出导入 · 回收站 · 关于页

## 未完成 / 可继续做的（按价值排序）

1. **数学符号丢失**（`∠ √` 等）——识别字典不含这些字符，`∠C` 输出 `C`。
   建议：识别后做符号还原（按上下文），或换含符号的字典重导模型。
2. **180° 颠倒无法自动判定**——目前靠用户点缩略图上的手动旋转按钮。
   建议：引入轻量方向分类模型（会增加依赖与 APK 体积）。
3. **噪声行**（`E`/`X`/`H`）——图区碎片被识成单字母行，需更细的过滤判据。
4. **识别速度**——Paddle + ML Kit 双跑，约为纯 ML Kit 的两倍。可按置信度决定是否补召回。
5. **Release 签名**——当前为 Debug 签名，正式分发需配置 keystore（切勿提交仓库）。
6. **UI 抛光**——按钮形状、大标题折叠、转场动画。
7. **上架准备**——ABI 分包 / Play Asset Delivery 以压缩 90MB 体积。

## 环境（在本机验证时用的配置）

| 项 | 值 |
| --- | --- |
| JDK | 17（本机路径 `D:\Android content\jbr`） |
| Android SDK | `D:\android test`（需 platform 37、build-tools 36） |
| Gradle | 仓库 wrapper 9.6.0（无需额外安装） |
| 模拟器 | AVD `mistake_test`（google_apis，x86_64，可 `adb root`） |

换机器时只需 JDK 17 + 含 platform 37 的 SDK，其余交给 wrapper。

## 接手三步

```bash
git clone https://github.com/lingni-2025/MistakeAnalyzer.git   # 或解压 错题分析-交接包-v4.1.zip
cd MistakeAnalyzer
./gradlew :app:testDebugUnitTest        # 先确认基线是绿的（应 160 passed）
```

> **路径要求**：Windows 上必须放在**纯 ASCII 路径**（如 `D:\work\MistakeAnalyzer`）。
> 放在中文目录会导致 AGP 直接报 `Your project path contains non-ASCII characters` 并拒绝构建。
> 用交接包验证过：解压到 ASCII 路径后测试 160 全过，构建出的 APK 与已发布包 **hash 完全一致**。

然后从 `CLAUDE.md` 的「已知问题」里挑一条开工。改动完成后的自检清单也写在那份文件末尾。

## 交接注意事项

- 仓库里**没有任何密钥**：AI 的 API Key 只存在用户设备的 `SharedPreferences`，不随仓库走。
- 识别模型（`app/src/main/assets/ocr/*.onnx`）**必须保持提交**，删掉即功能不可用。
- 提交作者用的是 `凌霓 <lingni-2025@users.noreply.github.com>`；如要换成其他身份，记得同步 git 配置。
- 本机 git 仓库级配置里有一条 `http.sslCAInfo` 指向导出的根证书（仅解决本机 TLS 吊销检查问题），
  换机器无需复制。
