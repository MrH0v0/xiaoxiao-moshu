# 小小魔术的法术伤害系统

## 新魔法和宝具怎样接入

服务端确认命中后，调用 [SpellDamage](../src/main/java/dev/cleavetime/combat/SpellDamage.java)。普通法术只需一行，施法者同时作为直接来源和归属者。

```java
boolean landed = SpellDamage.magic(level, target, caster, amount);
```

需要保留爆炸、投射物、武器等伤害类型时，传入对应的 `DamageSource`。例如投射物是直接来源，施法者获得命中归属。

```java
DamageSource source = level.damageSources().indirectMagic(projectile, caster);
boolean landed = SpellDamage.hit(level, target, source, amount);
```

- `level` 是目标所在的 `ServerLevel`，`target` 是 `LivingEntity`，`amount` 是有限的正数。系统返回游戏对这次命中的处理结果。不要因为返回 `false` 就额外扣一次血，外部钩子有可能自行结算。
- 法术负责选取目标、阵营筛选、遮挡、范围、伤害曲线和命中时机。每个目标、每段预期伤害调用一次。普通法术和范围伤害可参考 [EmberStrike](../src/main/java/dev/cleavetime/avenger/EmberStrike.java) 与 [LanceGround](../src/main/java/dev/cleavetime/rhongo/LanceGround.java)。
- 持续光束需要在一轮释放中只结算一次主击时，每次释放新建一个 [BeamHits](../src/main/java/dev/cleavetime/combat/BeamHits.java) 并随技能实例保存。只有在当刻重新确认目标与光束相交后，才调用 `hits.strike(level, target, source, amount, age)`。它会在阶段拒伤后延迟重试。命中、扣血、扣除吸收值或主动格挡后不会再次追击。例子见 [EaRift](../src/main/java/dev/cleavetime/ea/EaRift.java)。
- 小小魔术命名空间的主手武器通过 [SpellMeleeMixin](../src/main/java/dev/cleavetime/mixin/SpellMeleeMixin.java) 自动接入原版近战。已经由原版攻击结算的主击无需手动调用。自定义投射物、额外斩击、持续伤害仍走上面的服务端入口。
- 需要随命中携带额外行为时，可以像死棘之枪一样继承 `SpellDamage`，再把实例传给 `hit`。穿透权限只作用于当前调用和目标，离开调用后恢复之前的状态。普通技能无需调用 `deliver`、处理加载器事件、登记技能 ID 或提供上限标签。

[DamageCapTests](../src/main/java/dev/cleavetime/combat/DamageCapTests.java) 包含最小接入示例、无效输入、阶段保护、归属、嵌套攻击和重复命中测试。相位切割的直接处决与时间回溯的状态还原有专门的语义，均保留原流程。

## 识别范围

工作区版本覆盖 Minecraft 1.21 至 1.21.11 的 NeoForge 和 Fabric。使用对应版本的小小魔术 JAR 即可。两端共用战斗入口和累计限伤识别，保留玩家受伤规则、主动格挡、护甲、距离衰减、正常比例减伤和实体的阶段拒伤。已识别的封顶写法无需填写怪物名单或上限数值。

| 位置 | 处理方式 |
| --- | --- |
| 两端的直接上限 | [SpellHitMixin](../src/main/java/dev/cleavetime/mixin/SpellHitMixin.java) 在进入原版受伤逻辑时检查当前攻击。识别直接传给父类的 `Math.min`、简单的超限赋值以及部分具名字段或无参方法。按类缓存结果，不复调用取值方法。 |
| 两端的累计限伤 | [WindowCaps](../src/caps/shared/java/dev/cleavetime/caps/WindowCaps.java) 检查 `hurt`、`hurtServer` 或 `getDamageAfterMagicAbsorb` 中的单次上限和累计额度。要求能追踪到同一字段的扣除与累计。法术不占普通攻击的额度，额度耗尽后法术仍可命中。单击上限为零时保留拒伤。 |
| NeoForge 事件 | [EventCaps](../src/caps/neo/java/dev/cleavetime/caps/EventCaps.java) 检查 `LivingIncomingDamageEvent` 和 `LivingDamageEvent.Pre`。支持直接取较小值、超限后写回同一阈值，以及部分配置、数据表和最大生命值比例。只处理封顶那一步，80 点先减半再封顶到 15 点时，法术结算 40。 |
| Fabric 数值修改 | [AmountCaps](../src/fabric/gameplay/java/dev/cleavetime/caps/AmountCaps.java) 检查合并到原版受伤流程的直接参数修改。所有返回路径都必须是原值或原值与正浮点常量取小。混合比例减伤、生命下限和不明确的写法保留原逻辑。 |

NeoForge 使用加载器的类与订阅索引。1.21 至 1.21.8 内置 `ICoreMod` 服务，1.21.9 起使用 `ClassProcessorProvider`。灾变专用 Mixin 不打入产物。

Fabric 使用 [CapPlugin](../src/fabric/gameplay/java/dev/cleavetime/caps/CapPlugin.java) 解析运行时映射，加载时读取已装模组的类文件。发现匹配的累计限伤时，才在临时目录生成一个只列目标类名的空 Mixin，并在 JVM 退出时请求清理。此处用到 Fabric Loader 的内部加载接口。若临时目录不可写或接口不可用，会记录警告并保留直接上限与数值修改识别。两个加载器都不改写第三方模组文件。

## 可选的固定上限声明

对于未被自动识别的固定上限，可以在服务端数据包里添加实体类型标签。护甲后的事件标签仅适用于 NeoForge。规则按实体类型、阶段和数值精确匹配。同一个文件可以列出任意多个模组的实体。没有相应上限时，不需要安装附加数据包。

| 数据包内的路径 | 对应阶段 |
| --- | --- |
| `data/cleavetime/tags/entity_type/damage_cap/21.json` | 生物传给原版的伤害，或 NeoForge 的受伤前事件 |
| `data/cleavetime/tags/entity_type/damage_cap_after_armor/13.5.json` | NeoForge 护甲结算后的伤害事件 |

文件名使用上限数值，整数写成 `21`，小数写成 `13.5`。示例中的实体 ID 需要替换为实际注册名。

```json
{
  "replace": false,
  "values": [
    { "id": "example:guardian", "required": false },
    { "id": "another_mod:boss", "required": false }
  ]
}
```

将与游戏版本匹配的数据包放进世界的 `datapacks` 目录，进入世界或执行 `/reload`。建议先用两种不同威力的攻击核对封顶数值，并对照普通武器、低伤攻击和转阶段时的结果。

例如 80 点先减半再封顶到 9 点，给护甲后的事件声明 9 后，恢复到该阶段开始时的 40 点。规则无法区分同一阶段恰好落到同一个数值的其他减伤，混合机制需谨慎配置。不要把角色必须保留的阶段血量当成固定上限填写。

## 识别边界

通过其他辅助函数间接计算、程序化注册的监听器、自定义生命池或不同记账方式实现的上限可能识别不到。此前的被动免伤穿透规则仍然有效。如果其他模组仅用事件取消表达阶段保护，仍可能与被动免伤冲突。验证新模组时应单独检查出场与转阶段状态，并用普通攻击复查累计额度。
