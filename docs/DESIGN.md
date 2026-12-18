# LiuPets 完整设计规格

本文件是后续实现的验收基线。实现与本文不一致时，先改规格再改代码，避免继续按单点反馈打补丁。

## 1. 产品定位

LiuPets 是完整的伙伴系统，闭环为：

**获得 → 召唤 → 互动 → 配装与选技能 → 战斗 / 探索 / 骑乘 → 成长进阶 → 收藏展示**

原则：

- 一位玩家同时只有一只出战伙伴，不堆多宠同屏。
- 宠物不主动攻击未参战玩家；主人永远不能伤害自己的宠物。
- 宠物不会永久死亡，也不因战斗失败丢失装备、等级、亲密度或收藏。
- 不同的伙伴必须有不同战斗角色，而不是只有模型和数值区别。
- 不设置饥饿、清洁、心情等持续衰减的强制日常。
- 外部插件不可用时必须能解释原因、降级或阻止召唤，不能生成半残状态或幽灵模型。

## 2. 状态与击倒休养

### 2.1 伙伴状态

- `ACTIVE`：已召唤，处于 `FOLLOWING`、`STAYING`、`FIGHTING`、`RIDING` 之一。
- `RESTING`：被击倒后按当前成长阶段的 `Cooldowns.Respawn` 秒数休养，可重新召唤后恢复满生命。
- `UNAVAILABLE`：权限、等级、模型或定义不可用；不能召唤，保留成长与装备数据。

### 2.2 击倒

- 伙伴受到致命伤害时取消这次死亡结算，进入 `DOWNED → RESTING`，不触发原版掉落或永久死亡。
- 在 PvP 开启的世界，其他玩家可以把伙伴打到击倒阈值；伙伴会按 PvP 策略协战或反击。
- 击倒时：停止战斗和跟随；若在骑乘先让主人安全下坐骑；发送中文提示与音效/粒子；保存当前装备耐久；写入休养截止时间；移除实体。
- 装备不掉落、不复制、不丢失附魔/改名/CustomModelData/耐久。再次召唤时自动穿回。
- 弹射物、火焰、摔落等致命伤害走同一击倒流程；`Invulnerable: true` 仍完全免疫常规伤害。
- 休养时间取当前等级的 `Cooldowns.Respawn`；配置为 0 时允许立即重召。

### 2.3 PvP 策略

- 世界 `PVP=false` 时：其他玩家对伙伴的玩家来源伤害被取消；宠物不把任何玩家设为战斗目标。
- 世界 `PVP=true` 时默认 `ASSIST`：其他玩家攻击主人或伙伴，或主人攻击其他玩家时，该玩家成为协战/反击目标。
- `Combat.Pvp: OFF | DEFEND | ASSIST`
  - `OFF`：不把玩家当目标；为防单方面挨打，其他玩家来源的伤害也取消。
  - `DEFEND`：只在主人或伙伴受到该玩家攻击时反击。
  - `ASSIST`：在 `DEFEND` 基础上，主人主动攻击玩家时也协战。
- 主人、创造/旁观模式玩家、其他伙伴、盔甲架不能成为目标；每 tick 重新校验目标、世界、PvP 标志、游戏模式和距离。
- 其他插件先取消的伤害不能被重新开启；第三人称范围技能不得假定不会友伤，技能作者需按目标写目标器。

## 3. 玩家输入行为表

| 操作 | 行为 | 备注 |
| --- | --- | --- |
| 普通右键自己的伙伴 | 打开伙伴交互面板 | 不触发 `Interact` |
| 左键自己的伙伴 | 触发 `Interact` | 不造成伤害、不打开面板 |
| 潜行 + 右键自己的伙伴 | 触发 `Interact` | 与左键共用 5 tick 输入冷却 |
| 潜行 + 手持匹配食物右键 | 快速喂食 | 优先于 `Interact` |
| 手持可穿戴盔甲右键受支持伙伴 | 快速穿戴对应部位 | 优先于 `Interact`；生存模式消耗一件并退回旧件 |
| 其他玩家右键自己的伙伴 | 取消交互 | 不打开宠物面板 |

输入冲突按固定优先级解决：**食物/盔甲快捷操作 → 潜行右键/左键 `Interact` → 普通右键面板**。不能在一次输入中同时触发两个动作。

## 4. 面板结构

### 4.1 伙伴交互面板（总览）

- 顶部：伙伴头像（视觉模型/图标）、名字、等级、生命、亲密度、当前状态、休养倒计时。
- 一级动作：跟随/待命、喂食、召回、骑乘/离开、施放 `Interact`（有技能时）、收回。
- 子页入口：成长、技能、装备、详情。
- 所有按钮的 Lore 写明“点击后发生什么”，不可用时给出可行动原因（权限、等级、距离、冷却、模型不可用）。

### 4.2 成长子页

- 当前经验条、等级、当前与下一阶段阈值。
- 当前阶段提供的属性/技能/外观；下一阶段解锁预览。
- 亲密度与已解锁的信任收益。

### 4.3 技能子页

- 每个技能独立显示：触发方式、目标、伤害/治疗、冷却。
- 冷却中显示剩余秒数；使用失败时用 action bar 显示原因。
- 不再只显示“技能冷却中或暂不可用”。

### 4.4 装备子页

- 四件栏位：头盔、胸甲、护腿、靴子；已装备时显示真实物品图标与全部原有 Lore（附魔/改名/CustomModelData）。
- 点击空槽：从背包/快捷栏/副手取第一件对应护甲；点击已装备：放回背包；全部卸下。
- 明确显示“当前实体不支持原版盔甲”，不能展示不可用的装备入口。
- 使用 ModelEngine 自定义模型时，必须说明/实现盔甲可见方式；不能只在面板显示而客户端不渲染。

### 4.5 图鉴与详情

- 全部伙伴可预览；未拥有显示获取途径（权限/发放/活动提示）与能力。
- 详情包含：简介、等级阶段、技能、装备需求、模型/预览、收藏、召唤/收回。
- 已收藏、当前出战等状态使用一致的中文标签。

## 5. 战斗角色

- `GUARD` 守护：靠近主人，高生存，优先接下攻击主人/伙伴的敌人。
- `HUNTER` 猎手：近战追击，较高伤害，目标丢失后回到主人身边。
- `RANGER` 射手：保持 `PreferredDistance`，用投射物/MythicMobs 技能输出；被贴近会拉开距离，不再贴脸近战。
- `SUPPORT` 辅助：低伤害，以治疗、增益、控制为主。
- `MOUNT` 坐骑：以骑乘/移动为主，不要求输出。

当前 `CompanionCombat` 的单体近战控制器要扩展为按 `Role` 驱动。战斗只由实际伤害事件供给目标，禁止每 tick 扫描周围玩家/怪物。任何角色都要有目标失效、超时、脱战、切世界、召回、待命、骑乘、死亡/击倒、主人下线的清理路径。

## 6. 配置字段（第一批锁定）

现有字段保持兼容。新增字段放在可选段中；没有写时回退到兼容默认值。

```yaml
Id: fox
Name: 小狐狸
Entity: FOX
Role: HUNTER                  # GUARD | HUNTER | RANGER | SUPPORT | MOUNT
Combat:
  Enabled: true
  Defend: true
  Pvp: ASSIST                 # OFF | DEFEND | ASSIST
  PreferredDistance: 3        # RANGER 保持距离；其他角色可忽略
```

### 6.1 技能项

`Skills` 保持现有触发键：`Spawn`、`Interact`、`Attack`、`Damaged`、`Despawn`、`LevelUp`、`Signals.<名称>`、`Timer.<tick周期>`。

现有“字符串或字符串列表”写法继续有效。需要独立冷却/动画时使用对象：

```yaml
Skills:
  Interact:
    Actions: [heal:4]
    Cooldown: 60               # tick；0/缺省为兼容默认
    Animation: interact        # 可选，ModelEngine 状态名
  Signals:
    治疗:
      Actions: [mm:Pet_Hana_Skill_Heal]
      Cooldown: 500
      Animation: heal
  Timer:
    '40':
      Actions: [mm:Pet_Hana_Skill_Sword]
      Cooldown: 40
```

- 冷却按“伙伴 + 触发键”独立计算；UI、命令、输入触发共享同一冷却。
- 冷却未完成不执行任何 action；action 不再只有全局统一的 20 tick 冷却。
- `mm:<名字>` 优先交给 MythicMobs；MythicMobs 缺失或技能失败时给出一次带上下文的警告，不能刷屏。
- 每个技能必须有名称（`Signals` 的键或内置中文名）用于反馈。

### 6.2 外部联动

```yaml
# MythicMobs 提供实际技能、粒子和音效；LiuPets 持有宠物实体、目标与冷却。
Model: hana                  # 现有写法保持有效；ModelEngine 模型 ID
```

MythicMobs 和 ModelEngine 的详细契约见第 7、8 节。

## 7. MythicMobs 联动

**职责分离**：LiuPets 管实体、归属、寻路、目标、冷却、伤害入账、成长、存储；MythicMobs 管技能动作、特效、投射物和复杂脚本。不得让两边同时控制 AI。

第一批 Hana 目标：

- 召唤 `Hana`：使用 `Type: HUSK` 的基础实体与 `Model: hana`，不再把整个 MM Boss 当普通宠物生成。
- 复用以下 MM 技能（以生产 `packs/鹿灵哈娜` 定义为准）：
  - 战斗：`Pet_Hana_Skill_Sword`、`Pet_Hana_Skill_Magicsmash`、`Pet_Hana_Skill_Explode`、`Pet_Hana_Skill_Leap`
  - 治疗：`Pet_Hana_Skill_Heal`
  - 互动：`Pet_Interact_Hana`
- Hana 的 Tier/Phase 用 LiuPets 等级阶段驱动技能解锁与倍率；MM 技能按 `<pet.damagemodifier>` 适当缩放。
- 触发时机由 LiuPets 控制：`Interact`、`Attack`、`Damaged`、进入/退出战斗、Timer、Signal；每个技能独立冷却。

MythicMobs 适配器要求：

- 通过当前生产版本 MythicMobs 5.14.x API 核对真实方法；反射适配必须集中在一个类中，失败只降级该联动。
- 调用时传施法者（宠物）、主人与当前目标上下文；无法 native 传目标的版本使用适配层，不假定 MM 自己找到目标。
- 验证宠物用 MM 技能击杀时的击杀归属与主人经验。
- `/pets validate` 和 `/pets doctor` 检查技能 ID 是否存在，缺插件/缺技能时给出明确原因。
- MM 技能作者必须限定目标器，避免范围技能打到主人、其他伙伴或无参战玩家；文档给出安全写法。

## 8. ModelEngine 联动

- `PetModel` 抽象扩展：绑定/关闭、模型 ID、状态动画、坐骑、清理。
- 状态至少覆盖：`idle`、`walk`、`run`、`attack`、`cast`、`hurt`、`interact`、`downed`、`mount`。
- Hana 模型使用生产 `Hana.bbmodel`，先验证模型加载、可见性、碰撞箱、右键命中、坐骑座位和动画状态。
- 状态动画与技能/战斗事件绑定，不能只套模型后永远待机。
- ModelEngine 不可用/模型缺失：不能留下不可见或空壳宠物。可选 `Fallback` 原版模型或阻止召唤并给出明确错误。
- 收回、死亡/击倒、换皮、重载、卸载必须移除 ModelEngine 实体并停掉动画；不能留下幽灵模型。
- 对僵尸/骷髅等可穿盔甲者：若自定义模型不渲染原版盔甲，实现骨挂点/模型部件显示，或明确该模型不支持盔甲（不能只显示装备栏）。

## 9. 成长、亲密度与收藏

- 每只宠物独立 XP、等级阶段、亲密度、收藏。
- 等级阶段驱动生命/回复/复活时间，并逐步驱动伤害、技能解锁、模型阶段。
- 亲密度提供信任收益（召回冷却、互动动作、紧急保护、额外技能），不是重复经验条。
- 喂食、互动、共同战斗带来成长；不设强制衰减日常。
- 收藏/星标、详情、未拥有预览、获取提示完整。
- 收藏展示可加入已解锁皮肤/模型变体，只影响外观/动画，不影响数值。

## 10. 数据与跨服同步

### 10.1 规则

- **99 / zy / fb 三服共享同一玩家宠物数据**。
- 主存储：MySQL `liupets`（表名可由配置前缀覆盖）；本地 PDC 保留为单服/离线回退。
- 玩家进入服务器时加载该 UUID 的最新记录；每次持久化修改写穿到 MySQL；退出/卸载时刷新未落盘数据。
- 同 UUID 跨服切换以数据库为准。多服同时在线属于服务器登录策略问题，仍用版本/updated_at 防回退：旧连接不能覆盖更新版本。
- 旧版 PDC 数据在首次加载且共享库无该玩家记录时迁移；不删除原 PDC，留作回滚。

### 10.2 共享记录

每个 `(player_uuid, pet_id)` 至少包含：

- `xp`、`bond`、`favorite`、`granted`
- `respawn_at`
- 自定义显示名
- 四个盔甲槽的原始 ItemStack 序列化字节
- `updated_at` / 修订号

连接与表结构：

```yaml
# plugins/LiuPets/storage.yml
storage:
  type: mysql        # pdc | mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: liupets
    username: liupets
    password: '******'  # 仅服务器本地文件
    table-prefix: liupets_
```

- 建表只使用 `CREATE TABLE IF NOT EXISTS`；不删除、不覆盖已有玩家数据。
- `/pets reload` 重连存储，失败时保留现有存储状态并输出原因。
- 旧 MCPets/LiuPets 的 YAML/MySQL 数据迁移单独用显式命令，不在启动时偷偷导入。

## 11. 验收清单

### 第一阶段

- [ ] 输入表逐项可在实服复现；任何单项操作不同时触发另一个动作。
- [ ] 面板总览/成长/技能/装备/详情入口与返回路径完整，无空按钮。
- [ ] 技能冷却有秒数反馈，失败原因明确；同一技能多入口共享冷却。
- [ ] PvP 开启时击倒→休养→重召；无掉落、无永久死亡、装备/成长保留。
- [ ] 三服同步的 MySQL 读写、并发版本、PDC 回退与 PDC→MySQL 迁移通过测试。

### 第二阶段

- [ ] 狐狸：近战 HUNTER/GUARD、成长、互动、装备、被击倒/重召全链路实服通过。
- [ ] 骷髅：远程 RANGER、MM 技能、ModelEngine 动画、盔甲显示、击倒/重召全链路通过。
- [ ] Hana：真实 `Pet_Hana_*` 技能触发、独立冷却、模型动画、击杀经验、没有幽灵模型。

### 第三阶段

- [ ] 等级阶段/技能/外观解锁、亲密度收益、进化、收藏详情完整。

### 第四阶段

- [ ] `/pets doctor`、配置版本迁移、管理员调试命令、真实 MM/ModelEngine 回归。

## 12. 明确不做

- 宠物见人就打或主动攻击未参战玩家。
- 饥饿/清洁/心情等持续衰减日常。
- 无限多宠同屏。
- 无目标控制的 MythicMobs 乱放。
- ModelEngine 失败后留下幽灵模型。
- 死亡爆装备或装备复制。

## 13. 实施进展

- 已落地（2026-12-19）：设计规格与行为/配置基线；PDC / MySQL 双存储、共享表自动建表、三服同库写穿、玩家加入加载、重启后读回、PDC 首次迁移、`/pets reload` 重连；致命伤害取消死亡结算并进入击倒休养，保留装备/成长，休养期内不可重召。
- 已落地（第二轮）：`Combat.Pvp: OFF | DEFEND | ASSIST` 解析与实服策略验证（`OFF` 额外兼容 YAML 未加引号时被解析成 false）；`Role` 枚举进入配置模型（控制器行为仍在第二批）；PvP 显式模式回归 11/11。
- 已落地（第三轮）：`Skills` 支持对象写法 `Actions/Cooldown/Animation`，逐“伙伴 + 技能”独立冷却；旧 Signals 默认 20 tick、可显式 0 取消；同一技能在左键/潜行右键/菜单/命令共享冷却；冷却中 action bar 给出剩余秒数，菜单 Lore 实时刷新；`/pets skill` 不再增加笼统失败提示。实服探针 16/16；兼容回归 73/73。Timers 内部 Cooldown 与 Animation 的模型执行仍待后续接入。
- 实服验证：PDC 模式原回归 45/45、新功能 73/73；MySQL 模式新功能 73/73，另用一次新库首登验证 PDC→MySQL 迁移；独立 MySQL 探针模拟两次服务器进程重启读回 XP/亲密度/收藏/授权/改名/装备元数据全部通过；加入 PvP 策略后新功能回归仍 73/73；第三轮技能冷却回归 16/16。
- 已落地（第四轮）：伙伴交互面板改为“总览 + 成长/技能/装备/详情”结构；总览只保留状态、主要操作与子页入口；手动技能移入独立技能子页，成长子页显示经验、当前/下一阶段属性、亲密度与休养时间；装备和详情沿用独立子页；所有子页统一返回路径。实服装回归 49/49、新功能 73/73、冷却/子页探针 24/24。
- 已落地（第五轮）：`Combat.PreferredDistance` 与 `Role` 控制器开始生效。`GUARD` 限制在主人 6 格内接敌；`HUNTER` 保留 12 格（可配）近战追击；`RANGER` 接近/后撤保持 `PreferredDistance`，距离合适后触发独立 `RangedAttack` 技能或基础远程伤害，不再贴脸近战。实服角色探针 14/14，完整回归 73/73 与原交互 49/49。`SUPPORT`/`MOUNT` 尚未分化。
- 已落地（第六轮）：通过 MythicMobs `CustomComponentRegistry` 注册旧的 Hana 兼容组件：`<pet.damagemodifier>` 返回当前伙伴 `Combat.Damage`，`@PetOwner` 返回在线主人；`LiuPetsAPI.combatDamage(UUID)` 作为只读查询。隔离服加载真实 MythicMobs 5.14 + ModelEngine R4.1 + Hana.bbmodel 后：`Model: hana` 成功绑定，测试技能通过 `<pet.damagemodifier>` 与 `@PetOwner` 将主人从 10 治疗到 17（Combat.Damage=7），Hana 探针 8/8。无 MythicMobs 时功能回归 73/73。
- 已落地（第七轮）：伙伴在 MythicMobs 启用时以轻量 ActiveMob 包装并同步/清理当前战斗目标；`SkillPlan` 的每个动作带上目标，MM 施法走带 `SkillMetadata` 回调的 `castSkill`。实测 `@target` 额外伤害生效，原 `incombat`/`offgcd` 条件通过，真实 `Pet_Hana_Skill_Heal` 把主人从 10 治疗到 20；`@EIR{ignore=owner}` 的范围伤害不伤主人且仍伤敌人；Hana 探针 16/16。有/无 MythicMobs 两种模式常规功能回归均 73/73。
- 已落地（第八轮）：`SkillPlan` 支持 `random:分支1,分支2,...` 随机动作（分支可继续编译为普通动作，已用 `random:heal:2,heal:3` 定时实服验证）；真实 Hana `Pet_Hana_Skill_Sword` 连击与 state 动画链跑通（100 → 78.34）；对伙伴造成的出站玩家伤害增加当前目标校验，Hana `@EIR{ignore=owner}` 范围技能实测不伤主人与旁观玩家、仍伤敌人，探针 22/22。
- 已落地（第九轮）：MythicMobs 施法把主人作为 trigger 传入，`owner{}` 条件与 Interaction 的 `incombat false` 通过；清理 ActiveMob 待应用目标（`voidTargetChange`）。真实 Hana 技能全部逐一通过：Magicsmash、Explode 图腾、Leap 范围、Dodge 治疗、`Pet_Interact_Hana`（AI 暂停/恢复），Hana 探针 33/33；新增 `examples/hana.yml` 新版样例（定时随机战斗技能）。
- 已落地（第十轮）：自动半血治疗包装 `LiuPets_Hana_HealCheck`（`healthpercent{p=<50%}` → `skill{Pet_Hana_Skill_Heal}`）已实服验证：宠物 100% 生命时不触发、降到 40% 且处于战斗目标上下文时真实治疗主人从 10 到 20；同步把 `examples/hana.yml` 接入 Timer100，并新增 `examples/LiuPets_Hana_Support.yml`，Hana 探针 38/38。
- 已落地（第十一轮）：Damaged 触发支持 MythicMobs `CancelEvent` 真正取消原始伤害（`MythicSkills.cast` 捕获施法元数据并用 `IParentSkill` 取消监器；`PetListener` 仅当 Damaged 触发要求取消时取消事件）。实服验证自动 Hana Dodge 受击时宠物 30→30 且治疗主人 10→17，随后处于 GCD 的同一受击正常受伤 30→28.08；`examples/hana.yml` 加入 1/3 受击闪避分支，Hana 探针 43/43。
- 已落地（第十二轮，第三阶段起步）：成长阶段新增 `DamageMultiplier`（0.1–100，默认1），实际普攻/基础远程/MM `<pet.damagemodifier>`/API `combatDamage` 均按当前阶段倍率；`Skills` 对象新增 `UnlockLevel`（默认1），手动信号、触发技能与 Timer 均按当前等级门控，菜单显示未解锁提示；亲密度 25/50/75 档位将召回冷却从40降到30/20/10 tick，成长页展示倍率与信任收益。ActiveMob 包装改为只有真正调用 MythicMobs 动作的宠物才注册，普通狐狸带 MythicMobs 时跟随回归恢复 49/49。成长探针 19/19、单元测试 21/21、功能回归 73/73、Hana 探针 43/43。
- 已落地（第十三轮）：成长阶段新增可选 `Model`，`Growth.modelAt` 按最近已配置阶段继承并回退基础模型；升级时在同一个 ModelEngine `ModeledEntity` 先添加并确认新 `ActiveModel` 存在，再移除旧模型（`addModel` 返回的是同 ID 旧模型，不能把空 Optional 当失败）。实服验证 `pet_frost_wolf` 1级 → `hana` 2级后 `ModelEngineAPI.getModels()` 只有 `[hana]`，`currentModel` 同步更新；成长页显示当前/下一外观，API 增 `currentModel(UUID)`。成长探针 23/23、单测22/22、功能73/73、Hana43/43。
- 已落地（第十四轮）：图鉴卡片与详情展示 `Growth.unlockedModels` 的已解锁外观收藏数量与列表，详情战斗伤害显示阶段倍率后的实际值；亲密度增加第二项信任收益：成功喂食恢复生命按亲密度 25/50/75 为 6/8/12（原4），伙伴面板喂食/召回 Lore 动态显示当前实际数值。成长探针 27/27（含 4→12 喂食治疗验证）、单测22/22、菜单回归49/49、功能73/73、冷却24/24、Hana43/43。
- 已落地（第十五轮，第四阶段起步）：新增管理员 `/pets doctor`，报告配置份数/最近检查问题、ModelEngine/MythicMobs/CraftEngine/mcMMO/PlaceholderAPI 状态、需求模型/MM 的配置数量与当前运行上下文数量、实际存储后端/配置类型及连接问题，并给出中文阻塞警告；`PetDataStore` 记录 configuredType/lastIssue/backendName。`/pets check` 增加亲密度、当前外观模型、战斗状态；控制台实服执行 doctor/check 均返回成功并输出诊断行。成长探针仍 27/27、单测22/22、功能73/73、菜单49/49、冷却24/24、Hana43/43。
- 已落地（第十六轮）：升级配置迁移工具 `tools/migrate_pets.py`，新增 `--output` 支持；旧版每级 `DamageModifier` 自动转为 `Combat.Damage` 首级基准 + `Levels.*.DamageMultiplier`（示例2/4保持基准2、倍率1/2），未支持的旧属性仍在 `review.txt` 提示。新增 `tools/test_migrate_pets.py`（unittest，1/1通过）验证旧 MythicMob 宠物→新格式、模型/技能/定时提取、伤害倍率转换与 review 输出。未映射项（ResistanceModifier/Power/Announcement/背包扩展/皮肤等）与旧玩家数据仍明确不自动导入。
- 已落地（第十七轮）：`PetRecord.revision` 读回共享记录版本，`MySqlPetStore` 改为乐观并发写：revision=0 用普通 INSERT（重复即拒绝），已有记录用 `UPDATE ... WHERE player_uuid=? AND pet_id=? AND revision=?` 且 revision+1；行数不为1或 INSERT 唯一键冲突即抛中文冲突错误，不推进本地 revision、不覆盖较新数据。JDBC 双连接实库测 13/13：双端读 rev1、A更新rev2、B用rev1覆盖被拒且数据库保持A值、B重载后可更新rev3、重复INSERT被拒不覆盖。临时测试库与SSH tunnel已清理。
- 已落地（第十八轮，正式服磁盘部署）：生产备份 `/mc/backups/LiuPetsNext/20261219-054400/{99,zy,fb}`（436 个文件，含旧 jar、LiuPets 配置/Pets/PlayerData）；创建 MySQL `liupets` 库与仅授权该库的 `liupets_app` 账号；三服 `plugins/LiuPets/storage.yml` 同哈希并切为 mysql；从当前 99/zy 旧 Pets 重新用升级版工具迁移+结合 fb 的 fox 校验 24 份可加载配置后投放到三服，Hana 用 `examples/hana.yml`，三服 MythicMobs/skills 投放 `LiuPets_Hana_Support.yml`；三服主 jar 都更新为 4322063 字节 SHA-256 `ece53c10b82d752beb1876b104c887d64fb6fe1cd58bdf71cf1ed8a74a246b15`（旧 jar 是 110741 字节 `5adc...`）。旧玩家数据 187 个文件中仅1个非空（22只、全 Lvl_Common、经验全0），未自动导入。**运行中的三台旧进程尚未重启，磁盘部署不等于已加载；需维护窗口重启或重载后新插件/MySQL 才生效。**
- 已落地（第十九轮）：`Role.combatant()` 明确 GUARD/HUNTER/RANGER 为战斗角色，SUPPORT/MOUNT 为非战斗角色：`PetService.engage` 直接拒绝它们的目标获取，`PetListener` 主人主攻的 `Attack` 触发也只给 combatant；仍可跟随、Timer/Interact/Damaged 与手动信号。单元测试23/23，GUARD/HUNTER/RANGER 实服角色回归14/14。构建后主 jar 更新为 4322188 字节 SHA-256 `14c68a1b2b27c93c21f3e6fd77d979f01fd02f462ae66daee98cb52851e6e55e` 并同步到三服；旧一次部署 jar 已另存备份为 `LiuPets-before-role-support.jar`。**仍需维护窗口重启三台正式服，磁盘部署未加载。**
- 已落地（第二十轮）：新增 Hana 自动联动探针，用生产样例衍生配置（仅去权限、把基础近战 Cooldown 调到 100000 tick）实服验证 Timer40 随机战斗技能可自动触发、Timer100 半血治疗可自动把主人 10→20；首轮发现原 `Pet_Hana_Skill_Heal` 的 `offgcd` 会被 Timer40 随机技能 GCD 持续挡住（Timer100 150tick 内未治疗）。修复 `examples/LiuPets_Hana_Support.yml`：新增 `LiuPets_Hana_AutoHeal`（保留原真实治疗动作、25秒 Cooldown、incombat、82tick GCD/AI/动画，去掉 offgcd），`LiuPets_Hana_HealCheck` 改为调用它；复测自动组合 6/6，Timer40 基线后 4 tick 触发伤害、Timer100 在122 tick 将主人10→20。修正后的包装 sha256 `7ad496dde66cbbc54176b15b0bf6b00e2fe59990673f94033608ad7d8f2f6b40` 已同步三服，旧包装另存备份 `LiuPets_Hana_Support.before-auto-heal.yml`。
- 已落地（第二十一轮）：接入 `Skills.Timer.<周期>.Cooldown`：`SkillPlan.Timer` 保存冷却，`Companion` 用自身 `cooldownUntil` 的 `#timer:<period>` 键按伙伴独立计时，`SkillPlan.tick` 仅在到期周期且 `now>=until` 时执行并写入 `now+cooldown`；未写 Cooldown 默认取周期（保持原周期触发），显式0不设限，冷却未到的周期跳过不补发。实服 Timer 冷却探针7/7（Cooldown35、周期10：10/50/90 tick 三次治疗，75 tick 时仅2次，重召后15 tick状态独立），自动 Hana组合仍6/6。最新主 jar 4322514 字节 SHA-256 `b8aa183afb7a5f953e76f71b6b3f1c04e953b0b13ebe15226b64a07c0987ad38` 已同步三服；上一版另存为 `LiuPets-before-timer-cooldown.jar`。
- 已落地（第二十二轮）：补第二批次可交付样板 `examples/skeleton.yml`（`Role: RANGER`、PreferredDistance8、四件原版盔甲、成长倍率）与 `examples/LiuPets_Skeleton_Support.yml`（`LiuPets_Skeleton_Shot`：骷髅射声音效、目标暴击粒子、以 `<pet.damagemodifier>` 攻击 `@target`）；无 MythicMobs 时 RangedAttack 无编译动作自动回退内置远程伤害。实服样板探针7/7：骷髅样例可召唤、获取目标、真实 MM 技能把敌人99.535→95.599、保持8格。为了确认可选联动缺失不崩，临时禁用 lab 的 MythicMobsPremium.jar 与 ModelEngine jar 跑完整功能回归73/73（无 ClassNotFound/NoClassDefFound，测试后已还原 jar）。
- 尚未完成：重启三台正式服并现场验证 MySQL 同步/`/pets doctor`；外观皮肤主动切换/收藏变体选择、进化演出；Animation 模型执行；旧版 MCPets/LiuPets 玩家数据显式迁移；生产服目前没有骷髅 ModelEngine 蓝图，样板暂不写 Model。
