# 小小魔术的版本管理

新增魔法或宝具时，请参阅[法术伤害系统与跨加载器接入示例](DAMAGE_CAPS.md)。

## 识别试玩包

**空手施法是唯一开发主线 `main`。** `legacy/staff` 固定在 `c0f6468`，仅用于旧法杖版回退。两版的模组 ID 相同，客户端与服务端应安装同一快照。模组版本只在 [NeoForge 描述文件](../src/main/resources/META-INF/neoforge.mods.toml) 中维护。Minecraft、NeoForge、网络协议和符文母谱各自保留独立版本。

| 类型 | 游戏里显示的版本 | 存放位置 |
| --- | --- | --- |
| 工作区临时构建 | 普通 Gradle 包以 `-local` 结尾 | `build/libs/` |
| 已验证的开发快照 | `0.6.0-dev.g<提交号前12位>` | `releases/v<版本>/` |
| 已验收的正式版 | `X.Y.Z` | `releases/vX.Y.Z/` |

新功能升次版本，修复升补丁版本。破坏存档或联机兼容的变更须单独记录迁移办法，并在发布前评估是否升主版本。开发期间保留 `-dev`。每次提交会得到不同的快照版本。正式标签需经真人试玩认可，同一标签只创建一次。

旧包在 `releases/legacy/`，可用 [历史包清单](legacy-builds.json) 比对 SHA-256。多份旧包在游戏里显示相同版本，无法仅凭文件名认定其源码。早期版本没有补造发布标签。

## 游戏版本兼容

同一份源码按 Minecraft 版本分包。下表列出[构建配置](../gradle/minecraft-targets.json)选用的 NeoForge 版本。联机双方的游戏版本和模组 JAR 都须一致。默认构建仍对应 1.21.1。

| Minecraft Java | NeoForge | 适配说明 |
| --- | --- | --- |
| 1.21 | 21.0.167 | 可构建，单独修正圣剑连续命中的伤害结算 |
| 1.21.1 | 21.1.268 | 可构建，默认版本 |
| 1.21.2 | 21.2.1-beta | 适配实体伤害、爆炸和圣剑连续命中 |
| 1.21.3 | 21.3.100 | 适配玩家模型与法术着色器 |
| 1.21.4 | 21.4.161 | 增加新版物品定义，适配日月绘制 |
| 1.21.5 | 21.5.101 | 改用注册式 GameTest 和新版图形接口 |
| 1.21.6 | 21.6.20-beta | 按具体渲染阶段注册监听，适配声音暂停 |
| 1.21.7 | 21.7.25-beta | 适配客户端发包和图形设备检查 |
| 1.21.8 | 21.8.57 | 沿用分阶段绘制与客户端发包接口 |
| 1.21.9 | 21.9.16-beta | 适配实体延迟绘制、区块访问和输入事件 |
| 1.21.10 | 21.10.64 | 沿用新版实体绘制和区块访问接口 |
| 1.21.11 | 21.11.48 | 迁移地形规则，适配资源标识符、物品图集和渲染管线 |

使用 JDK 21。1.21.2 起还需 Python 3.11+，只使用标准库。PowerShell 中给带点号的参数加引号。macOS 和 Linux 将 `.\gradlew.bat` 换成 `./gradlew`。如果 Python 不在 PATH 上，给 Gradle 传入 `-Ppython=<解释器路径>`。

```powershell
.\gradlew.bat '-PminecraftVersion=1.21' jar
.\gradlew.bat '-PminecraftVersion=1.21.4' jar
.\gradlew.bat '-PminecraftVersion=1.21.11' jar
```

指定目标后，产物位于 `build/mc<游戏版本>/libs/`，文件名带 `-mc<游戏版本>`。不指定目标时仍输出到 `build/libs/`。每个包的描述文件只允许对应的游戏版本。名称带 `-beta` 的 NeoForge 构建是测试版。

共用代码与资源在 `src/main/`。从 1.21.2 起，`prepareVersionSources` 调用 `tools/port.py`，按 `tools/ports/` 中的接口变化生成目标源码。每个步骤依次加载 `src/ports/<步骤>/<起始小版本>/` 的文件，较新的同名文件覆盖旧版。单一版本的附加文件放在 `src/mc<游戏版本>/`。修改共用代码后请重新生成和验证，避免直接编辑 `build/` 中的生成文件。

1.21.11 使用 `cleavetime:terrain_destruction` 作为地形破坏规则名。加载旧世界时读取原有布尔值，新键优先。升级前请备份世界，升级后可用[对应版本的指令](../README.md#地形破坏开关)查询。版本分包不提供跨版本联机或世界降级支持。

### Fabric 构建与安装

每个 Minecraft 版本单独生成一个 Fabric JAR。需要 JDK 21 和 Python 3.11+。安装 [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 后，将下面对应的 Fabric API 和一个 `-fabric-mc<游戏版本>.jar` 放进实例的 `mods`。客户端和服务端使用相同的包。请勿混装 NeoForge 包。运行游戏无需安装测试框架或 Python。

| Minecraft Java | 本次验证使用的 Fabric API |
| --- | --- |
| 1.21 | [0.102.0+1.21](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.102.0+1.21/fabric-api-0.102.0+1.21.jar) |
| 1.21.1 | [0.116.19+1.21.1](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.116.19+1.21.1/fabric-api-0.116.19+1.21.1.jar) |
| 1.21.2 | [0.106.1+1.21.2](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.106.1+1.21.2/fabric-api-0.106.1+1.21.2.jar) |
| 1.21.3 | [0.114.1+1.21.3](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.114.1+1.21.3/fabric-api-0.114.1+1.21.3.jar) |
| 1.21.4 | [0.119.4+1.21.4](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.119.4+1.21.4/fabric-api-0.119.4+1.21.4.jar) |
| 1.21.5 | [0.128.2+1.21.5](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.128.2+1.21.5/fabric-api-0.128.2+1.21.5.jar) |
| 1.21.6 | [0.128.2+1.21.6](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.128.2+1.21.6/fabric-api-0.128.2+1.21.6.jar) |
| 1.21.7 | [0.129.0+1.21.7](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.129.0+1.21.7/fabric-api-0.129.0+1.21.7.jar) |
| 1.21.8 | [0.136.1+1.21.8](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.136.1+1.21.8/fabric-api-0.136.1+1.21.8.jar) |
| 1.21.9 | [0.134.1+1.21.9](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.134.1+1.21.9/fabric-api-0.134.1+1.21.9.jar) |
| 1.21.10 | [0.138.4+1.21.10](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.138.4+1.21.10/fabric-api-0.138.4+1.21.10.jar) |
| 1.21.11 | [0.141.7+1.21.11](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.141.7+1.21.11/fabric-api-0.141.7+1.21.11.jar) |

在项目根目录运行第一条命令可构建并测试全部 12 版。第二条只跑指定版本。第三条只做打包和包内容检查。

```powershell
python tools/fabric_build.py
python tools/fabric_build.py 1.21.1 1.21.11
python tools/fabric_build.py --package-only 1.21.4
```

通过 GameTest 的包位于 `build/compatibility/fabric/jars/`，同级目录保留每版的日志、XML 用例明细和带 SHA-256 的 JSON。仅打包的结果另存到 `build/compatibility/fabric/packages/`。优先复用本机 Gradle 缓存，缺少的依赖按[锁定清单](../gradle/fabric-targets.json)下载并校验。缓存齐全时可加 `--offline`。

直接从工作区构建的 Fabric 包带 `-local` 后缀。复现已发布的开发快照时，先用 `git archive --format=zip -o source.zip <标签>` 导出对应提交，再解压到空目录，在该目录执行 `python tools/fabric_build.py`。Git 在导出时写入提交号，开发快照的版本号会以 `.g<提交号前12位>` 结尾。发布记录和校验值随各版 JAR 一并提供。

Fabric 版的相位切割距离由服务端 `config/cleavetime-server.properties` 中的 `cleaveRangeBlocks` 控制，默认 100 格，可设为 8 至 256 格。修改后重启，客户端入服时同步。单人游戏使用当前实例的配置。地形破坏仍使用世界规则。

### 更新内容与双加载器回归

新法术的玩法、数值、网络消息、音效、模型和 GameTest 优先写在 `src/main/`。游戏版本差异由 `tools/ports/` 与 `src/ports/` 处理。Fabric 再用 `tools/fabric/` 和 `src/fabric/` 接入注册、事件、网络和渲染。新增监听器需要检查两边的触发点。Fabric 生成器会检查未绑定的处理方法和残留的 NeoForge 引用。

```powershell
python tools/compatibility.py --loader both 1.21.1 1.21.11
python tools/compatibility.py --loader both
```

先用涉及接口变化的版本快速验证，再跑第二条命令覆盖两种加载器的 24 个目标。完整成功后生成 `build/compatibility/matrix.json`，指定部分版本时写入 `matrix-partial.json`。清单包含输入文件摘要、每包的 SHA-256 和 GameTest 数。构建中途如有源码变化，整套检查会失败。Fabric 还会逐项比对公共用例名称，排除原版的 `minecraft:always_pass`。

客户端需要单独验收。改了模型或渲染时，逐版复查创造栏、背包往返、第一和第三人称、实际施法和资源重载。改了网络或存档时，加测独立客户端联机、断线重连和旧存档迁移。新的 Minecraft 接口或加载器事件可能需要补适配，保留原功能和测试断言。

要比较宝具图标，请在同一游戏版本、分辨率、界面尺寸和资源包下打开「王之财宝」，将鼠标移出物品栏，分别保存两张完整截图。以下可选检查需要 Pillow。脚本逐格比较 24 个图标的 RGB 值，报告差异最大的格子。示例将每格允许的平均绝对通道差设为 3，有意改色时请重新核对基准图。

```powershell
python tools/compare_vault.py neoforge.png fabric.png --scale 3 --max-delta 3
```

### 验证 NeoForge 工作区

使用 Python 3.11+。以下命令读取工作区源码，按版本写入 `build/compatibility/` 下的日志和 JSON 结果，不创建 Git 标签或发布包。

```powershell
python tools/compatibility.py
python tools/compatibility.py 1.21.2 1.21.3 1.21.4
python tools/compatibility.py --probe 1.21.11
```

第一条命令依次构建 12 个 JAR，安装到各自的 GameTest 目录，核对包哈希、依赖范围、Mixin、运行时版本和实际通过的用例数。通过的包集中复制到 `build/compatibility/jars/`，每个实例只安装对应版本的一份。第二条只检查指定的三个版本。任一目标失败时最终退出码为非零。客户端另行验收。

第三条通过 `--probe` 只检查编译，将日志单独写入 `build/compatibility/compile/`。本机已缓存对应依赖和资产时可加 `--offline`。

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

多版本快照共用一个标签和一份 `record.json`，其中的 `targets` 按游戏版本记录 NeoForge 版本、JAR 和测试日志的 SHA-256 及通过的用例数。只下载某一版时，可对照同一发布页的 `SHA256SUMS.txt` 校验该 JAR。下方 `--verify` 用于包含原始测试日志的本地完整归档，也支持以前的单版本标签。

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
