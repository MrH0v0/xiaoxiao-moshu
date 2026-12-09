# 小小魔术的版本管理

## 识别试玩包

**空手施法是唯一开发主线 `main`。** `legacy/staff` 固定在 `c0f6468`，仅用于旧法杖版回退。两版的模组 ID 相同，客户端与服务端应安装同一快照。模组版本只在 [NeoForge 描述文件](../src/main/resources/META-INF/neoforge.mods.toml) 中维护。Minecraft、NeoForge、网络协议和符文母谱各自保留独立版本。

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
- 本机的 `hand-casting/` 和提交 `09eae2e` 保留了空手专项最初的交付。后续从小小魔术主仓库的最新 `main` 开新分支。

### 功能分区

下表列出各专项常用的分支名和负责范围。按任务补上简短后缀。同名法术的资源与测试随功能提交。

| 专项 | 新分支示例 | 负责范围 |
| --- | --- | --- |
| 空手引导 | `feature/casting-gesture` | 掌阵、投影、接握，维护引导与蓄力的分界 |
| 圣剑 | `feature/sword-beam` | `sword/`、剑光、持剑动作、两把剑的音效 |
| 爆裂魔法 | `feature/explosion-impact` | `explosion/`、阵盘、取景、冲击和音效 |
| 防护与结界 | `feature/ward-hit` | `ward/`、花盾、拦截和护盾显示 |
| 空间与位移 | `feature/fold-motion` | `fold/`、折界、移动和弹道 |
| 时间与因果 | `feature/hours-dial` | 前十一刻、二级钟盘、局部时间行为 |
| 回溯 | `feature/rewind-release` | 第十二刻、回溯记录、法阵和声音 |
| 离线测试工具 | `feature/test-preview` | 无界面测试、离屏预览、工具脚本 |
| 主线集成 | `fix/cleave-aim` | 相位切割、共享入口、版本、验收与回退 |

涉及 `SpellNet`、`StaffControls`、`CleaveTime`、轮盘、语言文件、Mixin 注册表或符文母谱时，提前标明需要修改的接口或条目，由主会话协调合入。插件版本、主线标签和 GitHub 试玩包统一由主会话处理。专项交接时注明基线、分支、提交号、共享文件改动、测试和仍需真人确认的内容。

新增法术如果会移除或覆盖地形，统一通过 `TerrainDestruction.allowed(ServerLevel)` 查询世界规则。持续或分批执行的效果在每次写入前重新检查，伤害、击退和演出单独结算。普通批量移除可复用已有保护的 `TerrainCut.apply`。直接写区块的路径也要遵守同一规则。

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
