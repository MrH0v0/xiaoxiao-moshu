# 王之军势 · 与旧部并肩

《小小魔术》1.0 前初设，以 `main 1282ac5`（[0.9.8-dev，NeoForge 1.21 系列](../../README.md)）为基线。尚未实现。**先让整支旧部回到共同的战场，再把决定突破口的权力交给持旗的玩家。**

## 原设决定了什么

- **来的是谁。** [星海社文库《Fate/Zero》Rider 资料](https://sai-zen-sen.jp/sa/fate-zero/about/characters/6/Rider.html)明确写到，「王の軍勢（アイオニオン・ヘタイロイ）」展开固有结界，让向征服王宣誓效忠的近卫军团现界。[《FGO》伊斯坎达尔牵绊资料 4、5 的中日文转录](https://fgo.wiki/w/%E4%BB%8E%E8%80%85108#资料)进一步说明，生前的旧部作为独立从者接连应召，汇成数万大军，宝具体现了君臣间跨越时空的羁绊。
- **为何是沙漠。** [角川《Fate/Zero 动画视觉指南 I》](https://www.kadokawa.co.jp/product/201111000526/)的[「王の軍勢」日文条目转录](https://www.tmdict.com/ja/a.ionioi-hetairoi)将它列为 EX 级对军宝具。王与众将士共有同一幅心象，因而能把敌人一同带进无遮蔽的沙漠。每位战士都有从者的力量和单独行动能力。开阔沙场、旧部响应、各自作战，三者都应当能从玩法里看出来。
- **谁在领军。** [《Fate/EXTELLA LINK》官方介绍](https://info.fate-extella.jp/articles/002363.html)写到王亲率军势与爱马驰骋。[角川指南 II](https://www.kadokawa.co.jp/product/321206000112/)的[传令骑士条目转录](https://www.tmdict.com/ja/mi.mithrenes)还记载了军中一人替王往返传令。领军者要上前线，部下也能接手任务。

核查于 2026-12-26。星海社和游戏官方页面可直接核对。角川页面核书目，条目正文与手游资料经 TMdict、Mooncell 转录核对，未直接查阅纸书或登录游戏。**共有心象有出处，按固定伤亡比例解界的精确条件尚未核实。** 下文的村民造型、旗号操作、队伍规模和退场限制均为 MC 转译，数值仅供试玩。

## 持旗冲进第一排

村外的平地上，僵尸堵在正面，掠夺者从左右包抄。你切空槽，长按 `Tab` 指向麦穗旗后松开。按住右键举旗，号手吹响第一声，脚前浮出一道沙线。看到「松手入界」，松开右键往前迈。头顶变成烈日，沙尘一直卷到天际。左手边，那个用铜片补过草帽的村民又来了。他放下抱着的胳膊，敲了两下盾。近卫先应声，坡后竖起成排长枪，远处一面接一面旗把地平线铺满。

**你先跑，全军才动。** 你领着中军迎上僵尸，身旁的长矛越过肩头，拦住一只绕向你侧背的敌人。按住右键用旗尖点左路，左骑压枪。发现右路弩手先抬弩，松手前把旗扫过去。左骑收枪，右侧传令手翻旗，蹄印转到右路。松手后你回头照看中军，右骑仍沿刚才的路线撞进弩手阵中。另一翼随你前进，随时等你指向新的缺口。

- **应召。** 每次回来的是同一批老兵，盾上缺角、盔上补丁和各队旗纹都能认出来。各队回应时沙场逐层清晰。用原创村民表现旧部，村里还在交易、耕田和睡觉的居民照常生活。无需先抓人、招募或刷好感。
- **领军。** 跨线后再向前主动迈步，中军和两翼一同起跑。步卒沿你带出的战线前压，遇敌独立接战。你停下，后列收拢，前排完成眼前的交锋。站着听号、被推或传送都不会发起总攻。保留自由视角，不强制骑乘。
- **分兵。** 进军后，以队伍正面分左右，旗指哪翼，哪翼回旗。正中沿用上次选择，初次取左。从该翼当前位置向可见落点画一条蹄印，试长 4–18 格、宽 3 格。无路、该翼已出击或已溃退，显示断纹和原因，绝不暗换另一翼。松手复核后短号示警八刻，再沿锁定路线冲锋。横移能躲开，途中砌墙能截停。存活骑兵冲过后自行归队，回程不再撞伤敌人，回旗时才可再调，归路被封就原地待援。命令交给现有部队，不凭空补兵。
- **散场。** 一队折损到无人接令，该侧军旗倒下，远阵同步稀疏，沙尘透出原景。三队全失、到时或潜行右键即收界。用队伍存续表现共同支撑战场，首版不推算全军死伤百分比。

[无限剑制初稿](blade-works.md)让人跑向下一把剑，靠换剑命中唤回上一把。军势让人带着中军找突破口，同时把侧路交给旧部。王之财宝能原地开门齐射，军势要让队伍实际走到敌人面前。可先用[天之锁](../../src/main/java/dev/cleavetime/vault/HeavenChain.java)留下弩手再入界，原锁的时限、距离与遮挡照常，入界不续锁。军械不计作剑丘见证。

## 谁在打，谁看得见

**先试三队九名前锋。** 中军三名步卒，左右各三骑，均有独立位置、受击和退场状态。建议用限量的临时战斗实体，每骑合算一名，不生成可驯服的马或可交易的村民。前锋能吸引参战敌怪，也能被击倒，不能繁殖、转职、拾物、掉装备、刷经验或留档。后排承接各队动作与损失，不另建实体、寻路、挡箭或追加伤害。

步卒只在兵器实际够到时出手，骑兵只扫过上刻至本刻仍有骑手的路段。**缺一骑就留一道真缺口。** 服务端先查地面、净空、侧墙与加载边界，再查接触。每翼同一次冲锋对同一目标至多命中一次，步卒遵守攻击间隔，全军不绕过受伤间隔。按旗手归属结算，尊重护甲、盾和禁伤规则，命中才短推。默认只打界内获准参战的敌怪。唯一的玩家例外是下文主动应战的 EA 持剑者。友军、村民、宠物、旁观和受保护目标始终排除。

| 距离 | 表现与成本 |
| --- | --- |
| 近处至 16 格 | 第一人称旗杆贴手侧，准星旁显示「右翼应令／交战／归队」和蹄印。旁观能看见压旗、传令、真实前锋和缺口。静音、低粒子或冲出近景后仍保留这些信号 |
| 中距至 48 格 | 方鼻连眉、草帽铁边、围裙护胸，按排合批抬盾转身。自制号角、村民应声、蹄声按阵列发声，避开真实村钟与袭击事件 |
| 远坡到天际 | 盾顶、枪林、旗海分层回应，低档先减远排与沙尘，不遮真实危险，不为背景加载区块。数万人的规模由景深表现 |

## 乖离剑 EA · 劈开军势

**让持剑者可以越过千军，直接劈开他们脚下的世界。** [《Fate/Zero》第 23 话官网](https://www.fate-zero.jp/story/index.html#STORY23)确认两王决战。[分集梗概](https://en.wikipedia.org/wiki/List_of_Fate/Zero_episodes)记述了 EA 破界、双方回到现实的先后，[项目已有的演出记录](../ea/motion.md)也标出了沙场裂开的表现。[《动画视觉指南 II》条目转录](https://www.tmdict.com/ja/te.enuma-elish)把「天地乖离开辟之星」解释为 EA 最大出力下切断空间的对界宝具。下列触发条件是本模组的取舍。

你在两列骑兵之间看见一截沙丘。持 EA 按住右键，瞄准旗手身后的天际线，看到「潜行应战」时点一下潜行。旗手收到回音，立刻派右骑来打断你。你侧移让开蹄印，等 `ENUMA ELISH` 和「可破界」同时亮起。旗手也看见那一段沙幕在逆风扬沙。你松手。风头抵达的那一刻，裂缝里先露出开战前那座村子的屋顶。沙幕沿剑路向两侧退去，远处万旗同时失色，近处的回号只吹了半声。**旗手还在往前跑，身旁的蹄声却没了。** 他能立刻换剑接战，双方都保留视角和移动。

- **谁能应战。** 首版建议双人。界内蓄 EA 时对准沙幕点按潜行，服务端确认后，旗手看见「某某应战」，本场军阵可攻击此人，骑兵先命中就能打断蓄力。仅进圈、拔剑或路过不算。应战、交锋、解放和破界均复核同场、非友军、双方可互相伤害及服务器 PvP 许可，离场或失去资格即解除。非应战玩家也不能靠打光临时前锋绕过限制。旗手自行换术仍收界。只对军势开放，不扩展到剑丘或双结界对撞。
- **让这一击赶得上。** 以现有「松手解放」为门槛，`×15` 保留原有增幅。按每秒 20 刻、首次可解放时松手、风头前进 24 格估算，从按下到破界，已持剑约 4.1 秒，空手约 13.6 秒。按[蓄力公式](../../src/main/java/dev/cleavetime/sword/SwordForm.java)算，若等满蓄，空手仅蓄力就要 22.05 秒，已超过本稿 16 秒的军势。提前松手、蓄力被打断均不触发。
- **只认第一次抵达。** [`EaCast.finish`](../../src/main/java/dev/cleavetime/ea/EaCast.java) 确认解放时，按剑轴记录当前场次和首个可见的沙地投影或天幕交点。天幕按阵心与场半径取上半球。真实墙面不算沙地。[`EaRift.advance`](../../src/main/java/dev/cleavetime/ea/EaRift.java) 中仅在推进段 `from → to` 首次到达时复核，受释放时的 `reach` 和当刻真实遮挡共同限制。撞墙、区块未加载或该场已结束都作废。持续光束、地裂支路、客户端特效不补判，无需击中旗手或凑够阵亡人数。
- **破界与伤害分开。** 命中当刻先停止出令、冲锋和军团伤害，清理临时实体。按场次只广播一次裂点、方向和时间，客户端短暂保留消散的兵影。EA 原有命中与地形规则照常，破界不追加伤害、强杀、传送或挖坑。关闭地形破坏照样裂开沙场。两剑同刻命中、撞上主动收界或断线都只退一次，迟到包不能拆下一场。

## 和剑丘共用到哪里

| 阶段 | 两术的最低需求 | 军势另需 |
| --- | --- | --- |
| 进入 | 服务端确认资格、维度、范围、参与者、期限和退路。预览可撤，跨槛再验。重叠先拒绝，失败不留效果 | 优先呈现开阔沙场。首版原地选空旷地，确认中军和两翼有路，墙后的怪不纳入，狭巷提示「换片开阔地」。试半径 24 格、持续 16 秒，入界起冷却 30 秒，早退不重置 |
| 战斗 | 按场次同步临时观感与规则，保留移动自由、真实障碍与外来危险。后来者补当前进度，界外只见边界和必要动作 | 沙场只对参与者显示，按真实地形和参战名单结算。同步前锋、各队状态及已确认路线，背景由种子和开场刻重建。松手补发朝向，服务端重算，按场次与令序去重，翼别不符退回瞄准 |
| 退出 | 手动、超时、施术者越界、死亡、断线、跨维、转旁观、换槽换术、空槽被占或卸载时可重复清理。先作废判定，再撤临时输入、视听和规则 | 清除前锋、相关仇恨、军旗、蹄印、号声及在途命令，保留当前位置、实际战损与他人改建。重连不复活旧场 |

原地开界是首版对原设的折中，墙、深沟和熔岩必须照常可见，不能隔墙冲锋。军阵不改方块，两术都不永久替换主世界。若共用方案需要转场，须能处理返回点被堵和中途掉线。技术选型交总控，双结界对撞留作远期讨论。

**源码对照。** [MindDial.Seal](../../src/main/java/dev/cleavetime/net/MindDial.java) 与 [SpellWheelScreen.commit](../../src/main/java/dev/cleavetime/client/SpellWheelScreen.java) 需独立旗印，保留钥匙滚轮。[StaffControls](../../src/main/java/dev/cleavetime/client/StaffControls.java) 的 `sendCurrentRotation`、[SpellNet](../../src/main/java/dev/cleavetime/net/SpellNet.java) 的 `canCast / interrupted / leave / unload` 可对照输入和中断。受击打断起手，入界后受击仍能领军。[VaultSignal.syncStation](../../src/main/java/dev/cleavetime/vault/VaultSignal.java) 可参考补发，[FoldSpell.tick](../../src/main/java/dev/cleavetime/fold/FoldSpell.java) 可参考退场。[VaultCast.target](../../src/main/java/dev/cleavetime/vault/VaultCast.java) 还允许部分玩家目标，本术要收窄。[LoadedBlockView](../../src/main/java/dev/cleavetime/world/LoadedBlockView.java) 查不到区块时方块读数是空气，须先查 `chunk`。

## 烦村和守卫素材能用到哪一步

2026-12-26 核对公开项目页、源码声明与许可。**首版随包只交付权属清楚的自制旗、兵、马、动作和声音。** 原版效果如需借用只在运行时引用，遵循 [Minecraft EULA](https://www.minecraft.net/en-us/eula)。下列项目里，尚无经核准可整套拆出随包发布的军团素材。素材核查只读公开文字，未获取素材、联系作者或实装。

| 来源与版本证据 | 许可及判断 |
| --- | --- |
| [MrFudgeMonkeyz 工作室](https://sites.google.com/view/mrfudgemonkeyz/home)的 [Annoying Villagers 原作署名](https://www.youtube.com/watch?v=6Cr3i12QCZo) | 动画，无加载器。未见授予本项目角色、皮肤、镜头或声轨再用权。说明栏单列的曲目许可不能外推到整片 |
| [中文 Java 烦村整合包 5.0 发布说明](https://www.bilibili.com/video/BV1Fr4y1d7LT/)中 Pugilist_Steve 署名接手主体模组，另列白澪今天三岁、最初的尘土，动画包署名香草冰淇绝绝子 | 发布账号现显注销，说明提到部分材质源自服务器包。未核到该包对应的 MC 小版本、加载器、源码与素材再许可，不能沿用别版结论 |
| [IAFEnvoy](https://www.curseforge.com/members/iafenvoy/projects) 编程、ShuiXingShow 设计的 [Annoying Villagers (Legacy)](https://www.curseforge.com/minecraft/mc-mods/annoying-villagers-legacy)，1.20.1 Forge / Fabric | [仓库署名](https://github.com/IAFEnvoy/AnnoyingVillagers#credits)及[自定义许可](https://github.com/IAFEnvoy/AnnoyingVillagers/blob/7ce0b2a4b37115c2b985529aa541c78b3a8099ef/LICENSE)列出署名、收益、竞争和改作限制，另有服务器纹理例外。未见其名称授权可转授给我们。1.21.1 开发预告不算发布 |
| [pla_is_me](https://www.curseforge.com/members/pla_is_me/projects) 的 [Annoying Villagers](https://www.curseforge.com/minecraft/mc-mods/annoying-villagers) 有村民斥候、骑士。[2.0.9](https://www.curseforge.com/minecraft/mc-mods/annoying-villagers/files/10240656) 为 1.21.1 NeoForge，另列 1.21.11 NeoForge 和 1.20.1 Forge | 源码链接已转到 AnnoyingLib，核的是[本体分支](https://github.com/PlaIsMe/AnnoyingLib/blob/63893d862605dea45be1b92d77f0de56482c5628/gradle.properties)。[GPLv3](https://github.com/PlaIsMe/AnnoyingLib/blob/63893d862605dea45be1b92d77f0de56482c5628/LICENSE.md) 与 [NOTICE](https://github.com/PlaIsMe/AnnoyingLib/blob/63893d862605dea45be1b92d77f0de56482c5628/NOTICE.md) 要一起读。模型贴图由 MrLech 等多人贡献，另有单独授权的音效和模型。骑士各文件的权属及再许可待逐件核实 |
| 同作者的 [EpicFight: Annoying Villagers](https://www.curseforge.com/minecraft/mc-mods/epicfight-annoying-villagers) 是战斗兼容模组，含 1.20.1 Forge 和 [1.21.1 NeoForge 分支](https://github.com/PlaIsMe/EpicFight_AnnoyingVillagers/blob/97005c88352f511e98e1f8d19818497d09096459/gradle.properties) | [GPLv3](https://github.com/PlaIsMe/EpicFight_AnnoyingVillagers/blob/97005c88352f511e98e1f8d19818497d09096459/LICENSE.md) 下另有[第三方动作声明](https://github.com/PlaIsMe/EpicFight_AnnoyingVillagers/blob/97005c88352f511e98e1f8d19818497d09096459/NOTICE.md)，含各自许可及单独获准使用项。首版不接其依赖链 |
| [DanielhackerXD](https://www.curseforge.com/members/danielhackerxd/projects) 的 [The Annoying Villagers Remastered](https://www.curseforge.com/minecraft/modpacks/the-annoying-villagers-modpack-remastered) 为 1.20.1 Forge 整合包，另有 [1.20.1 材质音效包](https://www.curseforge.com/minecraft/texture-packs/annoying-villagers-custom-textures-and-sounds/files/all) | 两发布页均标 All Rights Reserved，未见单独开放的素材仓库或再授权。不能从整合包推定各组件也已授权 |
| [Guard Villagers](https://www.curseforge.com/minecraft/mc-mods/guard-villagers) 的发布者是 [almightytallestred](https://www.curseforge.com/members/almightytallestred/projects)，[2.4.14](https://modrinth.com/mod/guard-villagers/version/2.4.14) 为 1.21.1 NeoForge。[仓库署名](https://github.com/seymourimadeit/guardvillagers/blob/4a871f3aff755641c323ad69d33df310e43c8da9/gradle.properties#L32-L44)列 TallestEgg，纹理署 HadeZ/SadNya69 | [分目录许可](https://github.com/seymourimadeit/guardvillagers/blob/4a871f3aff755641c323ad69d33df310e43c8da9/LICENSE)中 `src/main/resources` 保留权利。整合包须署名并保持资源在原模组内，另有回馈原项目、移植例外。其余文件适用 MIT，复用相应代码须保留版权和许可声明。这里不拆皮肤 |
| [Villager Recruits](https://www.curseforge.com/minecraft/mc-mods/recruits) 由 [talhanation](https://www.curseforge.com/members/talhanation/projects) 发布，[1.15.2](https://www.curseforge.com/minecraft/mc-mods/recruits/files/9436841) 对应 1.21.1 NeoForge | [仓库作者栏](https://github.com/talhanation/recruits/blob/d9df864d927ea1795fa8cb02dcf04aef4188ceb5/gradle.properties#L17-L22)另列 messire、kaiserroman。[许可原文](https://github.com/talhanation/recruits/blob/d9df864d927ea1795fa8cb02dcf04aef4188ceb5/README.md)默认保留权利，未见骑兵模型和皮肤例外 |

**可选兼容先试 Guard Villagers 的村庄卫兵。** 玩家与服务器自行装好同版模组及其依赖后，只识别场内已经存在、可见且确认友好的单位。号响时让自制队列为它留位，原模组照常渲染，保留其 AI、装备和归属。可从 [`guardvillagers:guard`](https://github.com/seymourimadeit/guardvillagers/blob/4a871f3aff755641c323ad69d33df310e43c8da9/src/main/java/tallestegg/guardvillagers/GuardEntityType.java#L12-L13)、[`recruits:horseman`](https://github.com/talhanation/recruits/blob/d9df864d927ea1795fa8cb02dcf04aef4188ceb5/src/main/java/com/talhanation/recruits/init/ModEntityTypes.java#L61) 和 [`annoyingvillagers:villager_scout`](https://github.com/PlaIsMe/AnnoyingLib/blob/63893d862605dea45be1b92d77f0de56482c5628/src/main/java/com/pla/annoyingvillagers/init/AnnoyingVillagersModEntities.java#L24-L32) 核对类型。注册名不证明友好或可指挥。缺包、版本不符、阵营不明都走原创阵。仅静态核对 1.21.1，依赖共存、跨小版本和渲染接口均未验证。借其模型另画新兵或抽出资源分发需分别核权，许可不足先获授权。

## 首轮验收用例（待跑）

1. **旧部应召。** 在村外空地和狭巷各试一次。空地分层显出沙场与同一批有标记的老兵，村民人数、位置和职业不因开界改变。巷内拒绝，墙后怪不参战，地形破坏开关两档均不改方块。
2. **自己领军。** 正中放僵尸，两侧远处各一名弩手。未迈步时军团不出击，带队前进后不开骑兵令，中军也能接战。先指左、松手前扫右、松手后立即看左，右骑冲右路，左骑仍跟旗，重放请求不多出兵。
3. **兵能战，也会倒下。** 让敌怪击倒右队中骑，站在缺口里的窄目标不受冲击，贴着相邻两骑的宽目标只受击一次。横移或临时筑墙可避开冲锋，未加载边缘停马。归队不补员，全队覆没后该翼不能再发令。
4. **两端观战。** 高低画质各一人，第二人中途进圈。阵线、存活前锋、蹄印与命中一致，后来者不重听开场。每场新增战斗实体不超过九名，远排翻倍不增加实体、服务端判定或同步量。
5. **撤场。** 分别在出击前和交锋中断线，另测死亡、换槽、跨维、卸载、手动撤退和三队尽失。重连重放旧令，无残兵、残影、滞留仇恨、掉落或追加伤害。与已开的剑丘重叠时原场不受扰。
6. **缺包也完整。** 纯本体跑通领军与分兵。另开测试世界逐款验证，只在确认友好的实兵旁让位，第三方实体不被征用，伤害不变。
7. **劈空也能破界。** 双方在界内，应战确认后让 EA 避开所有实体打向 24 格外天幕。首次可解放就松手，按现有常量，点火 12 刻加飞行 6 刻后才破界。旗手血量不变，未达的冲锋不再伤人。关地形破坏后重复，沙场消散，方块逐格不变。
8. **应战才有攻防。** 未应战的持剑者不能拆场，也不吃军团伤害。应战后让右骑在蓄力中命中，受伤断蓄，军势保留。分别测试预览后砌墙、队友释放、关闭 PvP、界外发射和风头抵达前收界，均无破界事件。两束合法 EA 同刻到达只播一次。新场开启后重放旧事件、让旧光束继续照射，都不能再拆场。
