# 劈斩与回溯的版本管理

## 识别试玩包

`main` 是集成主线。模组版本只在 [NeoForge 描述文件](../src/main/resources/META-INF/neoforge.mods.toml) 中维护。Minecraft、NeoForge、网络协议和符文母谱各自保留独立版本。

| 类型 | 游戏里显示的版本 | 存放位置 |
| --- | --- | --- |
| 工作区临时构建 | 普通 Gradle 包以 `-local` 结尾 | `build/libs/` |
| 已验证的开发快照 | `0.6.0-dev.g<提交号前12位>` | `releases/v<版本>/` |
| 已验收的正式版 | `X.Y.Z` | `releases/vX.Y.Z/` |

新功能升次版本，修复升补丁版本。破坏存档或联机兼容的变更须单独记录迁移办法，并在发布前评估是否升主版本。开发期间保留 `-dev`。每次提交会得到不同的快照版本。正式标签需经真人试玩认可，同一标签只创建一次。

旧包在 `releases/legacy/`，可用 [历史包清单](legacy-builds.json) 比对 SHA-256。多份旧包在游戏里显示相同版本，无法仅凭文件名认定其源码。早期版本没有补造发布标签。

## 并行开发

- 法术专项从同一个主线提交创建自己的分支和独立工作目录。分支用 `feature/<法术>` 或 `fix/<问题>`，避免在共用目录里切换分支。已在共用目录改动的专项，先按文件或补丁保存自己的改动。
- 先查看 `git status --short`，只暂存本次负责的文件。共享的网络消息、菜单、翻译和着色器按差异分段暂存。提交前核对 `git diff --cached`。一次提交只改变一个可独立回退的行为。
- 交接时给出提交号、已跑的测试和未验收项。逐项集成到主线，再从集成提交生成试玩包。就地打包的临时产物不能作为已验证版本。
- `hand-casting/` 是独立仓库，与主线有共同祖先 `55e4d6f`。集成时读取其功能分支的提交，保留原仓库和正在工作中的文件。

## 建立快照

需要 JDK 21、Python 3.11+、Node.js 和 Git。新机器由项目自带 Gradle Wrapper 下载构建依赖。

```powershell
python tools/checkpoint.py
```

这台开发机已有离线依赖，可在主目录执行以下命令。其他工作目录可将 `.tools` 换为主目录下该文件夹的绝对路径。

```powershell
$env:JAVA_HOME = "$env:APPDATA/.minecraft/runtime/java-runtime-delta"
python tools/checkpoint.py --offline-cache .tools
```

脚本用 `git archive` 导出当前 HEAD。未提交和未跟踪的文件不会进入包。脚本校验符文母谱、编译模组，把 JAR 装进临时世界运行 NeoForge GameTest，并核对服务端加载版本及 JAR 哈希。成功后才生成本地注解标签，保存 JAR、`gametest.log` 和 `record.json`。标签内也保存完整提交号、JAR 和日志的 SHA-256 以及通过的测试数。离线模式复用本机的 Minecraft 依赖和资产，模组始终重新编译。

真人验收后，在主线单独提交去掉 `-dev` 的版本变更，再运行 `python tools/checkpoint.py --stable`。正式版要求工作区干净，可附加相同的离线参数。两种方式都不会推送到远程或开启客户端。

## 验证和回退

用 `git tag --list "v*"` 查标签。以下 `$tag` 填入要恢复的标签。

```powershell
git show --no-patch $tag
python tools/checkpoint.py --verify $tag
git archive --format=zip -o "releases/$tag-source.zip" $tag
```

回退游戏时先退出并备份存档，`mods` 中只保留同一模组的一份 JAR。联机各端使用同一个包。回退代码时可在独立目录查看导出的源文件，在主线用 `git revert <提交号>` 撤销一项变更并保留后续历史。

## 备份范围

Git 收录游戏源码、资源、Gradle Wrapper、校验脚本、符文母谱、设计来源和审查记录。原始录屏、参考音视频、大部分效果图、世界存档、缓存、包体及其他仓库留在本机。部分文档媒体链接依赖这些本地文件。

可用 `git bundle create <新文件名>.bundle --all` 导出主仓库的提交、分支和标签，用 `git bundle verify <文件名>.bundle` 核验。未提交的工作、独立仓库和 `releases/` 需要另存。存放在同一磁盘的副本无法防止磁盘故障。
