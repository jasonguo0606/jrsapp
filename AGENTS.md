# JRS 篮球直播 Android App

## 项目概述

个人学习项目。解析 [m.jrskk.com](https://m.jrskk.com) 的静态 HTML，以原生 Android 方式展示 NBA/CBA 比赛列表，并优先通过原生 Media3 播放直播。

---

## 真机调试与正式版安装

- 调试期间，每次真机测试都在用户手机上安装或更新独立的「JRS 体验版」（`preview`，`com.jrsapp.preview`）。安装前核对 APK 包名，确保与正式版共存。
- 当前默认 `debug` 包与正式版共用包名 `com.jrsapp`，禁止将其安装到用户手机上。不得为调试卸载、覆盖正式版或清除其数据。
- 只有用户亲自测试并明确确认当前版本通过后，才在手机上安装或更新使用正式签名的「JRS直播」（`release`，`com.jrsapp`）。构建成功、自动化测试或模拟器验证通过均不能代替用户确认。

## 正式发布与双平台同步

每次开发完成，先交付独立体验版供用户测试。用户明确确认该版本通过并进入正式发布后，按以下流程同步 **GitHub 源码** 和 **Gitee 正式发行版**。两端均核验通过后才算发布完成。

1. 核对本次改动、远端主分支和已发布版本。使用递增的三段式 `versionName` 和递增的 `versionCode`，确认 `jrsGiteeRepo=jasonguo0606/jrsapp-release`。运行单元测试，检查构建结果。
2. 只提交本次相关源码、测试和文档。从确定的提交构建正式 APK，沿用原正式密钥签名。核对包名 `com.jrsapp`、版本、签名证书、对齐和包内源码提交号。禁止提交或上传密钥、密码、令牌和本机配置。
3. **GitHub** 将该提交推送到 [jasonguo0606/jrsapp](https://github.com/jasonguo0606/jrsapp) 的 `main`，为正式提交建立对应的版本标签（如 `1.5.0`）。核对远端提交和标签与构建来源一致。
4. **Gitee** 在 [jrsapp-release 发行版](https://gitee.com/jasonguo0606/jrsapp-release/releases) 为每个版本新建一个同名的稳定发行版。只上传已签名的 `jrskan-版本号.apk`，填写用户可读的更新说明，末尾留一空行并粘贴 `python3 scripts/prepare_gitee_release.py jrskan-版本号.apk` 生成的完整 `JRS-APK` 校验行。保留历史版本，不覆盖旧包，不上传源码或体验包。
5. 不带登录凭据、直连检查 Gitee 的 `releases/latest`。核对标签、附件名、下载地址及校验行，按 App 的下载地址回下载，比较文件大小和 SHA-256，确认与本地签名包完全一致。按 [在线更新说明](docs/online-updates.md) 验证可用的升级路径。
6. 用户要求安装时，用同一正式 APK 覆盖更新手机上的正式版，保留数据和独立体验版。需要用户亲自测试在线升级时，保留手机旧版供 App 内升级。分别报告 GitHub 提交、Gitee 发行版、回下载校验和真机状态。

如某一步失败，说明已完成项和阻塞点，恢复后从未完成的步骤继续。重试前核对已有标签、发行版和附件，避免重复发布或覆盖已发布版本。

---

## 技术栈

| 层级 | 技术 |
|------|------|
| 语言 | Kotlin |
| UI | Jetpack Compose + Material3（暗色主题） |
| 架构 | MVVM（ViewModel + StateFlow） |
| 网络 | OkHttp 4.12 |
| HTML 解析 | Jsoup 1.18 + 正则（双重策略） |
| 图片加载 | Coil 2.7 |
| 视频播放 | Media3 / ExoPlayer + HLS |
| 构建 | Gradle 8.7 + AGP 8.4 + Kotlin 2.0 |
| 镜像 | 阿里云 Maven + 腾讯云 Gradle |

---

## 项目结构

```
app/src/main/java/com/jrsapp/
├── MainActivity.kt               # 入口，启用 EdgeToEdge
├── navigation/
│   └── AppNavGraph.kt            # 路由：列表页 ↔ 播放页（状态驱动，无 NavController）
├── data/
│   ├── model/
│   │   ├── Match.kt              # 数据模型：Match + StreamLink
│   │   └── PlaybackModels.kt     # 播放页模型：PlaybackPage + VideoSource
│   ├── parser/
│   │   ├── MatchParser.kt        # 比赛列表 HTML 解析器
│   │   └── PlaybackPageParser.kt # 播放页解析器：子线路、嵌套页、直链提取、paps 解密
│   └── repository/
│       ├── MatchRepository.kt    # 比赛列表网络层，OkHttp + SSL 信任全部证书
│       └── PlaybackRepository.kt # 播放解析网络层，递归解析嵌套播放页
└── ui/
    ├── screen/
│   ├── MatchListScreen.kt    # 比赛列表页（Compose）
│   ├── MatchListViewModel.kt # 状态管理 + NBA/CBA 过滤逻辑
│   ├── PlayerScreen.kt       # 原生播放器页 + 主线路/子线路切换
│   └── PlayerViewModel.kt    # 播放页状态管理 + 线路解析流程
    └── theme/
        └── Theme.kt              # 暗色主题配色（深蓝 + 橙色）
```

---

## 核心解析逻辑

### 真实 HTML 结构（m.jrskk.com 静态 HTML）

```html
<!-- 每场比赛的容器，带 data-lid 属性（JS 动态添加，不可靠） -->
<元素 data-lid="4481077,1,4481077" data-stype="zqlq">
  <li class="lab_events">
    <span class="name">CBA</span>          <!-- 联赛名 -->
  </li>
  <li class="lab_time">05-09 19:35</li>   <!-- 比赛时间 -->
  <li class="lab_team_home">
    <strong class="name">山东</strong>     <!-- 主队名 -->
    <span class="avatar"><img src="...">  <!-- 主队队徽 -->
  </li>
  <li class="lab_vs">...</li>             <!-- 比分 -->
  <li class="lab_team_away">
    <strong class="name">上海</strong>    <!-- 客队名 -->
    <span class="avatar"><img src="..."> <!-- 客队队徽 -->
  </li>
  <li class="lab_channel">
    <!-- 每场有 3 条线路，过滤掉 javascript:void(0) -->
    <a href="http://m.sportsteam586.com/play/steam814469.html">直播①</a>
    <a href="http://m.jw1104.com/play/steam814469.html">直播②</a>
    <a href="http://m.sportsteam53.com/play/steam814469.html">直播③</a>
  </li>
</元素>
```

### 解析器选择器

```kotlin
// 容器定位
doc.select("[data-lid]:has(.lab_channel)")

// 字段提取
league   = ".lab_events span.name"
time     = ".lab_time"
homeTeam = ".lab_team_home strong.name"
awayTeam = ".lab_team_away strong.name"
homeLogo = ".lab_team_home .avatar img"
awayLogo = ".lab_team_away .avatar img"
streams  = ".lab_channel a[href*=steam]" // 过滤 href.startsWith("http")
```

## 播放链路

当前播放器流程已经改为“主线路页 -> 子线路页 -> 最终流地址 -> Media3 播放”：

1. 列表页点击 `steam*.html` 主线路
2. `PlaybackRepository.loadPlaybackPage()` 拉取主线路页
3. `PlaybackPageParser.extractPlaybackPage()` 解析子线路（主播解说 / 中文高清 / 蓝光等）
4. 选择子线路后，`PlaybackRepository.resolveVideoSources()` 递归解析嵌套页
5. 命中最终 `m3u8/mp4/flv` 后返回 `VideoSource`
6. `PlayerScreen` 使用 Media3 / ExoPlayer 原生播放

### 当前已跑通的播放分支

- `sm.html?id=xxx` -> 合成 `/play/{id}.html` -> `msss.html?id=/live/...m3u8`
- `kbs.html?id=vl&id2=` -> 合成 `kbmm.php?id=vl` -> 提取 `encodedStr` -> `paps.html?id=...` -> XXTEA 解密 JSON -> `m3u8`
- `y.php?id=...` -> 直接提取页内 `encodedStr` -> `paps.html?id=...` -> XXTEA 解密 JSON -> `m3u8`
- `mgxl.php?id=...` -> 直接提取页内 `encodedStr` -> `paps.html?id=...` -> XXTEA 解密 JSON -> `m3u8`
- `i11.html?id=...` -> 提取页内 iframe `./p/zhj_j.php?...` -> 继续递归解析后续播放页

### paps 解密说明

- `paps.html` 的 `id` 参数不是普通 query 值，提取时不能让 `+` 号被 URL 解码为空格
- 解密 key：`ABCDEFGHIJKLMNOPQRSTUVWX`
- 算法：XXTEA + Base64
- 解密结果是 JSON，结构类似：

```json
{"ts":1778574560,"url":"https://hls.yjjcfw.com/live/vl.m3u8?..."}
```

### 播放请求头

部分直播源即使解析出 `m3u8`，没有请求头也会黑屏。当前 Media3 默认补充：

- `Referer`
- `Origin`
- `User-Agent`
- `Accept`
- `Accept-Language`

### 踩坑记录

| 问题 | 原因 | 解决方案 |
|------|------|---------|
| HTML 乱码 | 手动设置 `Accept-Encoding: gzip` 导致 OkHttp 不自动解压 | 移除该 header，OkHttp 自动处理 |
| `li.match-item` 选择 0 个 | `class="match-item"` 由 JS 动态添加，静态 HTML 无此 class | 改用 `[data-lid]` |
| `data-steam` 正则匹配 0 个 | `data-steam` 属性同样由 JS 动态添加 | 改用 Jsoup 选择器 |
| WebFetch 结构与实际不符 | WebFetch 执行了 JS，看到的是渲染后 DOM | 以 OkHttp 实际收到的 HTML 为准 |
| Jsoup 嵌套 `<a>` DOM 重构 | `<a class="match-link">` 内嵌 `<a>` 导致 Jsoup 重排 DOM | 旧版问题，新版 HTML 结构已无此嵌套 |
| SSL 握手失败 | 网站证书不规范 | `X509TrustManager` 信任全部（仅限学习用） |
| Gradle 依赖下载失败 | `dl.google.com` 国内访问受限 | 阿里云 Maven 镜像 + 腾讯云 Gradle 镜像 |
| `paps.html` 解密失败 | `id` 参数里的 `+` 被当作空格，且 XXTEA 长度恢复实现有偏差 | 改为提取原始 query，再修正 XXTEA `toByteArray(includeLength=true)` 长度校验 |
| 已解析出 `m3u8` 但 ExoPlayer 黑屏 | 播放请求缺少 `Referer/Origin` 等上下文头 | 在 `DefaultHttpDataSource.Factory` 里补齐默认请求头 |

---

## 联赛筛选

`MatchListViewModel` 在内存中过滤，切换 Tab 不重新请求网络：

```
全部篮球  →  isNba || isCba || contains("篮球")
NBA      →  contains("NBA", ignoreCase)
CBA      →  contains("CBA", ignoreCase)
```

---

## 待开发功能（后续方向）

- [ ] **横屏播放**：PlayerScreen 进入播放后自动横屏，退出恢复竖屏
- [ ] **比赛详情页**：比分实时刷新（定时轮询）、赛事信息
- [ ] **收藏/订阅**：本地持久化关注的球队，比赛开始前推送通知
- [ ] **其他联赛**：NBA / 足球 / 其他运动分类支持
- [ ] **下拉刷新**：列表页加 PullRefresh
- [ ] **错误重试优化**：网络异常时的 loading/error/empty 三态更细化
- [ ] **混淆配置**：release 包加 ProGuard 规则
- [ ] **播放日志收口**：将当前排障期的详细 Log.d 按 debug 开关或统一 logger 收敛

---

## 开发环境

- Android Studio Ladybug+
- compileSdk 35 / minSdk 26
- Gradle 8.7 / AGP 8.4.0 / Kotlin 2.0.0
- 国内网络需使用镜像（已配置，见 `settings.gradle.kts`）

## 仓库

- [GitHub 源码](https://github.com/jasonguo0606/jrsapp)
- [Gitee 正式版下载及更新](https://gitee.com/jasonguo0606/jrsapp-release/releases)
