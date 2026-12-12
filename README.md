# 小小魔术

Minecraft Java **1.21.1** · NeoForge **21.1.268** · 生存与创造

**[下载 0.6.0 试玩版 JAR](https://github.com/MrH0v0/xiaoxiao-moshu/releases/download/v0.6.0-dev.g3c0fea3aa564/cleavetime-0.6.0-dev.g3c0fea3aa564.jar)**　·　[法术图鉴](docs/showcase/README.md)　·　[版本记录](https://github.com/MrH0v0/xiaoxiao-moshu/releases)

[![小小魔术 · 七重圆环与双圣剑 · 下载实机宣传片](docs/showcase/cover.jpg)](https://github.com/MrH0v0/xiaoxiao-moshu/releases/download/v0.6.0-dev.g3c0fea3aa564/ward-twin-swords-1080p60.mp4)

## 安装

把 JAR 放进 `mods`，移走旧版。联机时客户端和服务端装同一版。默认允许法术永久改变地形，试玩前先备份存档。

## 地形破坏开关

想在建筑附近施法，可以先关闭地形破坏。单人世界开启作弊后可用，联机由管理员执行。设置对当前存档的所有玩家和维度立即生效，重启后保留。

| 用途 | 指令 |
|---|---|
| 关闭破坏，保护地形 | `/gamerule cleavetimeTerrainDestruction false` |
| 开启破坏（默认） | `/gamerule cleavetimeTerrainDestruction true` |
| 查询当前设置 | `/gamerule cleavetimeTerrainDestruction` |

关闭后，相位切割、解和断天的刀路可命中生物，双圣剑和爆裂魔法仍有伤害和演出。乖离剑仍可撕开天空并命中沿途生物，经过的地层会保留原状。刀路、剑沟和爆坑停止继续开挖。已经挖掉的方块不会自动恢复。

刻刻帝第六刻此时无法搬起方块，第九刻只向空气中续建。第十二刻仍可填补空位。如果回溯会移除现有方块或将其替换成另一种方块，整次回溯会取消。玩家日常采掘和原版爆炸仍按原版规则运行。

## 选法术

**主手空着 → 长按 `Tab` → 指向图标 → 松开 `Tab`。** 用右键施法。圣剑、乖离剑和爆裂法杖成形后会留在手里，可直接复用。换术先切到空格。

| 法术 | 操作 |
|---|---|
| 相位切割 | 按住右键画刀路，松手劈开地形和生物。选术时按住 `Shift` 可切换到「解」，最远 100 格。 |
| 断天 | 指向相位切割，按住 `Ctrl` + `Shift` 松开 `Tab`，再朝日月划一刀。 |
| 双圣剑 | 双手握稳后，金剑蓄力 2 秒，摩根 3 秒。松手释放剑光。 |
| 王之宝库（0.9.5 开发版） | Tab 指向左下金色三门。默认右键点射，长按连射，松手最多 72 门齐射。下滚选天之锁，上滚选完全解放，蓄满 2.4 秒最多千件齐射。普通与完全解放均可潜行右键驻留，再按右键或走出 32 格发射。[操作与分镜](concepts/vault/motion.md) |
| 乖离剑 Ea（0.8.17 开发版） | 轮盘左下选择，按住右键开库取剑，已有 Ea 时直接竖握蓄力。蓄力中可走动、转头或按跳跃键升高最多 16 格。空手起手 12.7 秒、持剑起手 3.2 秒后可解放，此时射程为 112 格。再蓄 9.35 秒达到满蓄，射程与伤害均与满蓄摩根相同。松手后剑锋指向目标，持续出光 5.4 秒，近处视野随风压震动。满蓄地裂可沿相连的天然地层推进至 164 格。[演出与分镜](concepts/ea/motion.md) |
| 炽天覆七重圆环 | 面朝来弹，按住右键展开七层盾，松手收盾。 |
| 天渊折界 | 选单体锁定或全向自动，松手折叠距离。 |
| 爆裂魔法 | 起手瞄准 100 格内的方块，吟唱完松手引爆。 |
| 刻刻帝 | 移入金色钟盘选刻度。第十二刻瞄准方块蓄力 8 秒，松手将 160 × 160 × 160 格内的世界回溯 20 秒。 |

回溯需要目标区域连续加载约 20 秒。提前松手会取消。

[开发与版本管理](docs/VERSIONING.md) · [原作 Small Magic 与 MIT 许可](https://patch.gg/api/v1/projects/blendi/small-magic/repo/raw?ref=v2.2.1&path=LICENSE)
