# 小小魔术 · 双圣剑案例包

案例基线为 `feature/sword-light` 的 `ad7facccf1b71380b9b0ffba010fa29748f054f7`。用户给这一版 80 分并允许进入下一阶段。认可只适用这次复刻。下述参数是游戏设计，动画没有给出方块数和伤害值。

1. 先从 [三段源片](frame-study.md) 判断动作、剪辑、机位和用户改编的关系。
2. 读 [Excalibur](excalibur.md) 或 [Excalibur Morgan](morgan.md)。需要诊断时从 [反面教材](pitfalls.md) 找一个能区分原因的测试。
3. 对照下方实机样例。原作、意图、实现和观察都能各自定位。缺少某种证据时，保留对应的未知。

## 共用的玩法与时间

| 项目 | Excalibur | Morgan |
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

强光和快速明暗变化请按需逐帧看。以下静帧取自模组实机演示，无动画片源。项目内保留静帧和文字。含视频的本地分发版另有 `assets/clips/`。所有片段静音、以原速裁切并压缩缩小，继承母版 60 fps 重采样。重复帧正常。仅供局部形态与过渡学习，无法证明原始帧率、全程表现、游戏手感或音效。

| 片段文件 | 演示母版及显示帧 [a,b) | 可学内容 |
|---|---|---|
| `gold-cut.mp4` | excalibur-player [813,967) | 金剑第一人称出手和到达 |
| `gold-ground.mp4` | excalibur-pit [79,313) | 另一回合从坑侧检查起柱与地面 |
| `contact-ab.mp4` | sight-vs-79 [942,1128) | 河岸，旧在上、新在下，依松手对齐。看 #68–85 |
| `morgan.mp4` | morgan-player [917,1190) | 第一人称从下砍到终点柱。看 #170–187 |

[金剑同机位对照 #76](../assets/contact-ab.png) · [黑剑受控 #170](../assets/morgan-before.png) · [黑剑喷发 #184](../assets/morgan-after.png)

## 从案例定位代码

在有对应 Git 对象的仓库中使用 `git show ad7facc:src/main/java/dev/cleavetime/sword/SwordForm.java`。别为了读历史切换共用目录。独立安装后没有源码也可按此表重建行为测试。

| 路径相对 `src/main/java/dev/cleavetime/` | 查什么 |
|---|---|
| `sword/SwordForm.java`、`SwordBeam.java` | 时间、倍率、伤害、预测与实际终点 |
| `sword/SwordTerrain.java`、`SwordExcavation.java` | 分段破坏、起手区、区块更新 |
| `client/SwordMotion.java`、`SwordStance.java`、`SwordArms.java` | 带动、接触线、握点与视角 |
| `client/SwordLight.java`、`SwordBed.java`、`SwordPressure.java`、`SwordChargeAudio.java` | 光、沟底、反馈与持续声 |
| `net/SwordGameTests.java`、`sword/SwordExcavationTests.java`、`client/SwordMotionTests.java` | 能力、地形和纯动作反证 |

着色器位于 `src/main/resources/assets/cleavetime/shaders/core/`。看 `sword_volume.fsh` 的核、束缚、喷流和 `sword_print.fsh` 的画面处理。该快照没有宣称解决所有过曝、卡顿、兼容或多人体验问题。
