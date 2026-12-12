# 《Fate》英灵阿尔托莉雅·潘德拉贡的宝具

在“小小魔术”中复刻同一位英灵的两种形态。识别时先找持有者与形态，再确定宝具和要参考的演出。

| 角色形态与常用称呼 | 宝具名称与原文检索词 | 项目标识与记录 |
|---|---|---|
| 阿尔托莉雅·潘德拉贡，Saber。呆毛王、呆毛、棉被王 | [誓约胜利之剑](excalibur.md)（Excalibur，約束された勝利の剣，エクスカリバー） | `SwordForm.EXCALIBUR`，G 系列 |
| 阿尔托莉雅被圣杯腐化后的反转形态，Saber Alter，セイバーオルタ。黑呆 | [反转圣剑摩根](morgan.md)（Excalibur Morgan，エクスカリバー・モルガン） | `SwordForm.MORGAN`，M 系列 |

### 从一句话找到正确范例

- “棉被王的咖喱棒劈下去太软”落到誓约胜利之剑 G3。呆毛王和棉被王称呼持有者，咖喱棒是 Excalibur 的俗称。出现“黑呆的咖喱棒”时按反转形态查反转圣剑摩根。
- “黑呆终点金色那团”落到反转圣剑摩根 M3。金色描述受束缚的能量核。施术者远景的瞬闪另查 M2。
- 检索时优先匹配完整的 `Excalibur Morgan`，别在 `Excalibur` 处截断。单说“摩根”可能是角色名，单说“Saber”也不能锁定阿尔托莉雅。先看作品、持有人和镜头。仍有歧义且影响选源时再问。
- 中文标题采用本项目用语。可用 [FGO 角色与宝具资料](https://news.fate-go.jp/2015/omuxsb/)、[剧场版 Saber Alter 商品资料](https://www.goodsmile.com/en/product/5875)及[日文名称](https://www.goodsmile.com/ja/product/5875)核对原文。视觉时序仍以用户选定的动画片段为准。

## 案例版本

案例基线为 `feature/sword-light` 的 `ad7facccf1b71380b9b0ffba010fa29748f054f7`。用户给这一版 80 分并允许进入下一阶段。认可只适用这次复刻。下述参数是游戏设计，动画没有给出方块数和伤害值。

1. 先从 [三段源片](frame-study.md) 判断动作、剪辑、机位和用户改编的关系。
2. 读 [誓约胜利之剑](excalibur.md) 或 [反转圣剑摩根](morgan.md)。需要诊断时从 [反面教材](pitfalls.md) 找一个能区分原因的测试。
3. 对照下方实机样例。原作、意图、实现和观察都能各自定位。缺少某种证据时，保留对应的未知。

## 共用的玩法与时间

| 项目 | 誓约胜利之剑 | 反转圣剑摩根 |
|---|---:|---:|
| 投影 / 接握 / 基础蓄力，tick | 32 / 7 / 40 | 44 / 10 / 60 |
| 松手到挥砍接触，tick | 8 | 7 |
| 波头推进，格/tick | 6 | 4 |
| 基础最大射程 / 生物拦截半径，格 | 96 / 1.5 | 64 / 2.5 |
| 基础沟槽半宽 / 坑半径 / 坑深，格 | 3.5 / 12 / 6 | 5.5 / 18 / 10 |
| 基础直击伤害 / 命中后爆发延迟，tick 仅用于延迟 | 160 / 0 | 240 / 30 |

接握结束后才计 `held`。以正常 20 tick/s 计，达到基础蓄力后每秒线性加 1.5，`P = clamp(1 + 1.5 × (held - 基础蓄力) / 20, 1, 15)`。额外 187 tick 到上限。主束伤害半径、沟槽半宽上限、坑半径和直击伤害乘 P，最大射程和深度乘 √P。实际沟槽形状受地形等约束。**瞄准拦截半径保留基础值**。能量时长乘 2.5，挥砍与语音保留节奏。

将松手设为零。距离 D 的视觉到达时间约为 `接触 tick + D / 波速`，延迟爆发另加，实际以服务端事件为准。满档测试原记录中目标位于约 44.3 格，两把都到该处，直击分别为 2400、3600，起手岸边仍有支撑。它只证明特定布置。

## 游戏表现样例

强光和快速明暗变化请按需逐帧看。以下静帧取自模组实机演示，无动画片源。项目内与独立 Skill 包保留静帧和文字，插件包与完整套件另有 `assets/clips/`。所有片段静音、以原速裁切并压缩缩小，继承母版 60 fps 重采样。重复帧正常。仅供局部形态与过渡学习，无法证明原始帧率、全程表现、游戏手感或音效。下表右列 `#a–b` 为**该裁切片段内的显示帧号（含首尾）**，不是左列演示母版的全局帧号。

| 片段文件 | 演示母版及显示帧 [a,b) | 可学内容（片段内帧号，含首尾） |
|---|---|---|
| `excalibur-cut.mp4` | excalibur-player [813,967) | 誓约胜利之剑第一人称出手和到达 |
| `excalibur-ground.mp4` | excalibur-pit [79,313) | 另一回合从坑侧检查起柱与地面 |
| `excalibur-contact-ab.mp4` | sight-vs-79 [942,1128) | 河岸，旧在上、新在下，依松手对齐。看片段内 #68–85 |
| `excalibur-morgan.mp4` | morgan-player [917,1190) | 第一人称从下砍到终点柱。看片段内 #170–187 |

[誓约胜利之剑同机位对照 #76](../assets/contact-ab.png) · [反转圣剑摩根受控 #170](../assets/morgan-before.png) · [反转圣剑摩根喷发 #184](../assets/morgan-after.png)

## “小小魔术”项目接入与源码定位

仅在“小小魔术”仓库中开发时适用以下约束：先查 `docs/VERSIONING.md`、当前主线与已有能力；阿尔托莉雅两种形态的宝具均由空手投影生成，接握后才计蓄力；旧法杖冻结；共有网络、菜单、母谱、翻译、Mixin 等按项目约定协调。

在有对应 Git 对象的仓库中使用 `git show ad7facc:src/main/java/dev/cleavetime/sword/SwordForm.java`。别为了读历史切换共用目录。独立安装后没有源码也可按此表重建行为测试。

| 路径相对 `src/main/java/dev/cleavetime/` | 查什么 |
|---|---|
| `sword/SwordForm.java`、`SwordBeam.java` | 时间、倍率、伤害、预测与实际终点 |
| `sword/SwordTerrain.java`、`SwordExcavation.java` | 分段破坏、起手区、区块更新 |
| `client/SwordMotion.java`、`SwordStance.java`、`SwordArms.java` | 带动、接触线、握点与视角 |
| `client/SwordLight.java`、`SwordBed.java`、`SwordPressure.java`、`SwordChargeAudio.java` | 光、沟底、反馈与持续声 |
| `net/SwordGameTests.java`、`sword/SwordExcavationTests.java`、`client/SwordMotionTests.java` | 能力、地形和纯动作反证 |

着色器位于 `src/main/resources/assets/cleavetime/shaders/core/`。看 `sword_volume.fsh` 的核、束缚、喷流和 `sword_print.fsh` 的画面处理。该快照没有宣称解决所有过曝、卡顿、兼容或多人体验问题。
