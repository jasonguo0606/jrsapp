# JRS 1.5.0 在线更新

正式版在首页自动检查更新。没有新版时，后台检查保持静默，24 小时内不会自动重复检查。手动检查时，点首页右上角「···」里的「检查更新」。没有新版时，底部短暂显示「已是最新版本」，无需手动关闭。刷新赛程可以直接下拉列表，也可以从同一菜单选择「刷新赛程」。

发现新版后，「···」旁会出现金色圆点。用户可打开菜单查看新版并选择是否下载，文件通过校验后再由 Android 确认安装。旧版 1.4.0 没有更新入口，首次升级到 1.5.0 需要手动安装。

## 更新地址

[Gitee 发行版](https://gitee.com/jasonguo0606/jrsapp-release/releases) 用于发布正式 APK 和更新说明。仓库公开可读，请勿上传签名文件、密码或调试包。

项目的 `gradle.properties` 已设置 `jrsGiteeRepo=jasonguo0606/jrsapp-release`。默认构建通过 Gitee 自动检查、手动检查、下载和重试，全程无需登录，也不依赖 GitHub。更新源在构建时写入安装包，请保持发布地址不变。若手动将这个属性设为空值，构建会使用原项目的 GitHub Releases。

首次发布前，[最新发行版接口](https://gitee.com/api/v5/repos/jasonguo0606/jrsapp-release/releases/latest) 返回 404。App 会再查询[发行版列表](https://gitee.com/api/v5/repos/jasonguo0606/jrsapp-release/releases)。列表可读且为空时，按没有新版处理。仓库不可访问时会提示检查失败。

## 发布后续版本

1. 增加 `versionCode` 和三段式 `versionName`。按项目原有方式使用相同的正式密钥签名，将文件命名为 `jrskan-版本号.apk`。
2. 从项目根目录运行校验工具。以下以 1.5.1 为例。

   ```sh
   python3 scripts/prepare_gitee_release.py jrskan-1.5.1.apk
   ```

3. 在 [Gitee 新建发行版](https://gitee.com/jasonguo0606/jrsapp-release/releases/new)，使用标签 `1.5.1` 或 `v1.5.1`，填写本次更新说明，留一空行，原样粘贴工具生成的整行 `JRS-APK: 文件字节数 SHA256`。上传对应 APK 附件，发布为稳定版。校验行不会显示在 App 的更新说明里。
4. 在旧版正式 App 中检查更新，确认版本、文件大小、下载和系统安装提示。体验版只允许手动查看发布信息，无法安装正式包。

发布后请核对 APK 附件可以匿名下载。受限仓库、需要登录的下载地址、预发布版或缺少校验行的 Gitee 发行版均不能用于此流程。若下载服务不支持断点续传，重试会从头下载。安装包须同时通过文件长度、SHA-256、包名、签名、版本名称和递增版本代码校验。
