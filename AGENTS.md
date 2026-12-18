# LiuPets 开发指南

本文件供在此仓库工作的代码代理使用。玩家与管理员文档见 `README.md`；改动前请阅读对应源码，不要只依赖本摘要。

## 项目速览

- LiuPets 是独立的 Paper 宠物插件，Java 21，Maven 单模块，源码全部位于 `cn.liu.pets` 下。
- `pom.xml` 以 `maven.compiler.release=21` 编译，使用 Paper API；ModelEngine、MythicMobs、CraftEngine、mcMMO、PlaceholderAPI 都是可选联动，缺失时不能阻止插件启动。
- 面向玩家的交互、提示、帮助和文档均为中文。新功能优先复用已有服务和组件，不引入新的运行时依赖或框架。

## 构建与测试

在仓库根目录运行。Windows 下配置的 JDK 与 Maven 路径如下（`.dsh/release.yml` 也使用同一组路径）：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-25.0.5.1'
& 'C:\Users\17689\AppData\Local\Programs\Apache\maven\apache-maven-3.9.16\bin\mvn.cmd' -o -B clean package
```

- 依赖已缓存在本机；保留 `-o` 离线构建。若离线缓存缺件，先查明缺少什么，不要悄悄改成在线构建。
- 主产物是 `target/LiuPets-1.0.0-SNAPSHOT.jar`。`target/` 与 `migration/` 已被忽略，不要提交。
- JUnit 5 测试位于 `src/test/java`，覆盖配置解析/校验、等级门槛、进度条数字格式等纯逻辑；`clean package` 会运行它们。改配置或格式化逻辑时补对应单测。
- 仓库没有签入真实服务端回归脚本。跟随、右键面板、协战、PDC 成长等 Bukkit 行为需在隔离测试服验证，不能仅凭单测称其通过。

## Git 与发布

- 当前 `main` 跟踪 `origin/liupets-next`，远端是 `git@github.com:liuxingyu2001-sys/LiuPets.git`。不要改 `origin/main`，不要 force push。
- 一个完整功能或修复单独提交，使用中文 Conventional Commit 前缀（如 `feat:`、`fix:`、`refactor:`、`test:`、`docs:`、`chore:`）。需要提交并推送时优先使用项目的 `/gitp` 流程：`git add -A`、commit、push 当前分支上游。
- 发布使用 `/mvnp`，配置在 `.dsh/release.yml`：离线 Maven 构建 → 通过 `ssh mc99` 替换三台正式服的插件 jar → 清理旧包 → 校验 SHA-256。三个目录是 `/mc/99/plugins/`、`/mc/zy/plugins/`、`/mc/fb/plugins/`；不要发到 `plugins/update`。
- 发布默认不升版本号，只有用户明确要求才提升。清理同目录旧包时保留 `LiuPets-1.0.0-SNAPSHOT.jar`、`*-api.jar`、`*-sources.jar`、`*-javadoc.jar` 和 `original-*.jar`。
- 分发只更新磁盘 jar，不会重启或重载在线服务器。交付时必须说明需要维护窗口重启或重载才会生效，且不要把磁盘已更新当成线上已加载。
- 正式服旧 MCPets 的配置格式需要迁移确认；不要让新版直接读取旧数据目录，也不要删除运维备份。

## 分层与职责

```text
cn.liu.pets
├─ LiuPets.java          只做启动装配与关闭清理，不把业务逻辑放回入口
├─ api/                  对外接口 LiuPetsAPI 与 PetChangeEvent（第三方面向它编译，谨慎改签名）
├─ command/              PetCommand、RewardCommand 及 Tab 补全
├─ config/               Definition、Growth、Combat、PetCatalog；纯配置模型与校验
├─ runtime/              PetService、Companion、FollowKeeper、CompanionCombat、SkillPlan、PetListener
├─ ui/                   PetMenus、PetMenu；菜单、按钮、槽位和展示
├─ model/                PetModel 接口与 ModelEngineModel 实现
├─ integration/          CraftEngineItems、MythicSkills、LevelGate、PetPlaceholders
├─ storage/              PetDataStore 门面、MySqlPetStore 共享库、PetRecord、PDC 回退/迁移
└─ util/                 Text：中文进度条与数字格式化
```

数据流保持单向：`command/ui/listener → PetService → config、storage、model、integration`。`PetService` 负责生命周期和 API，单个已召唤伙伴的状态放 `Companion`，跟随与战斗是独立组件。新增模型后端、联动、命令或菜单应按职责进入对应包，保持 `LiuPets` 为薄入口。

## 运行时约束

- **线程**：所有 Bukkit 实体、物品、PDC、菜单和调度器修改都回到主线程。只有 `PetCatalog.read` 的 YAML 遍历读取放到异步，读取结果回主线程应用（见 `PetService.reloadConfig`）。生成宠物卡片等可能变慢的工作也要避免卡主线程。
- **技能配置与冷却**：`Definition.skills/timers` 的值是 `SkillConfig(actions, cooldown, animation, unlockLevel)`；`Skills` 条目可为字符串/列表（兼容旧配置）或 `Actions/Cooldown/Animation/UnlockLevel` 对象（未知字段要报错）。`UnlockLevel` 默认1（须整数≥1）：`Companion.fire`/`fireDamaged` 和 `SkillPlan.tick` 都按 `progress.level()` 门控，`PetService.cast` 给未解锁 action bar，技能页展示解锁等级；`SkillPlan` 保存 unlockLevels 与 Timer.unlockLevel。`cooldown=-1` 表示未写：Signals 默认 20 tick，其他触发默认 0；显式 0 无冷却。`Companion.fire` 按“伙伴 + 触发键”写入冷却并拒绝冷却中的调用；不要再恢复全局 `nextCast`。成功/冷却中的手动施放和 Interact 用 action bar 给出秒数，菜单 Lore 读 `PetService.skillCooldownRemaining/Ticks` 显示剩余。`SkillPlan` 还支持 `random:分支1,分支2,...`（各分支递归编译，每次随机选一个执行；已用 Hana 技能轮换/实服治疗定时验证）。Timer 在 age%period==0 时触发，`SkillPlan.tick` 接收该 Companion 的 `cooldownUntil` 映射与 now：每个 Timer 的冷却键是 `SkillPlan.timerCooldownKey(period)`=`#timer:<period>`，未写 Cooldown 时默认取周期、显式0不设限；实际触发后写 `now+cooldown`，未到期的周期跳过不补发，状态按伙伴独立（SkillPlan 仅编译共享）。Animation 仍只解析尚未执行。
- **战斗**：`CompanionCombat` 是事件驱动的，只处理实际发生的伤害事件，不扫描周围实体。`Combat.DEFAULTS` 是 `enabled=true, defend=true, damage=2, range=12, cooldown=30, Pvp.ASSIST`；未写 `Combat` 节点也默认协战，只有显式 `Enabled: false` 才关闭。保持“主人/伙伴受击反击、主人攻击协助”的现有行为。主人自己的近战和其弹射物不能伤害自己的伙伴（在触发 `Damaged` 前取消），但怪物和环境伤害仍要正常生效；不要用全宠物无敌来代替这项保护。开启 PvP 的世界里还要按 `Combat.Pvp` 区分：`OFF` 不把玩家作为目标并取消其他玩家来源的伙伴伤害；`DEFEND` 只在主人或伙伴受击时反击；`ASSIST` 另外在主人主动攻击玩家时协战。`OFF` 可能被 YAML 解析为布尔 false（兼容）。PvP 关闭时一律取消玩家来源的伙伴伤害且不设玩家目标；主人主动攻击其他玩家时只有 `ASSIST` 才触发协战和 `Attack`。未参战的玩家不能被宠物主动攻击；目标有效性每 tick 复查（PvP 标志、模式、游戏模式、世界、距离）。`PetListener.damage` 还拦截伙伴造成的玩家伤害：只有 `c.fight.target()==victim` 且 `CompanionCombat.eligibleTarget` 通过才允许，即使 MythicMobs 的 AoE 覆盖主人或旁观者也取消伤害（实服 `@EIR{ignore=owner}` + 第二玩家探针验证）。
- **成长与信任收益**：`Growth.Stage` 在原有字段后新增 `damageMultiplier`（配置键 `DamageMultiplier`，默认1.0，范围0.1–100）与可选 `model`（配置键 `Model`，空=继承；`Growth.modelAt(level,baseModel)` 按最近已配置阶段继承并回退基础模型）。`Companion.effectiveDamage() = Combat.Damage × 当前阶段 damageMultiplier`，普攻/基础远程/`combatDamage`/`<pet.damagemodifier>` 均使用它。成长页显示当前/下一阶段倍率、外观。`PetService.createCompanion` 用 `modelAt(initialProgress.level(), d.model())` 选初始模型；`grantExperience` 升级时 `applyStageModel`，`ModelEngineModel.switchModel` 在同一个 `ModeledEntity` 先 `addModel` 新模型并用 `getModel(newId).isPresent()` 确认成功再 `removeModel(oldId)`（注意 `ModeledEntity.addModel` 返回的是同 ID 旧模型，新 ID 时 Optional.empty 正常，不能当失败）；失败保留旧模型并在日志说明。召回冷却用 `PetService.recallCooldown(bond)`：亲密度≥25/50/75 依次30/20/10 tick，否则40；成功喂食恢复用 `PetService.feedHealing(bond)`：依次6/8/12（否则4），伙伴面板喂食/召回 Lore 动态显示实际值。`Growth.unlockedModels(level,base)` 去重返回已解锁外观列表，图鉴卡片与详情展示数量/列表，详情战斗伤害显示当前阶段倍率后的实际值。新增 `GrowthProgressionTest` 5项（Growth.load直接测，注意 Definition.load 单测会触发 Paper Material RegistryAccess 不可用，不要那样写单测）。
- **Role 配置**：`Definition.role` 已解析 `Role.GUARD/HUNTER/RANGER/SUPPORT/MOUNT`（缺省 HUNTER）。`CompanionCombat.advance(Companion,tick)` 已按角色分流：`GUARD` 主人 6 格内接敌（`GUARD_RANGE`），`HUNTER` 在 `Combat.Range` 内近战，`RANGER` 以 `PreferredDistance`（Combat 默认 6，范围 2..32）接近/后撤并触发 `Skills.RangedAttack`，未配置时用基础远程伤害（不贴脸）；`Role.combatant()` 只有 GUARD/HUNTER/RANGER 为真；SUPPORT/MOUNT 是非战斗定位：`PetService.engage` 直接拒绝，`PetListener` 的主攻 `Attack` 分支也只给 combatant 角色触发；仍可跟随、Timer/Interact/Damaged 与手动信号。`RangedAttack` 是允许的触发键（旧字符串/列表和 `SkillConfig` 对象都支持），RANGER 与 settings.cooldown 共用节奏。
- **击倒与休养**：致命伤害不能触发伙伴永久死亡/掉落。`PetListener.damage` 在 `Damaged` 技能执行后检查是否仍未被取消且 `getFinalDamage() >= health`，此时取消伤害并调用 `PetService.downed`：下坐骑、写入休养截止时间、中文提示/音效/粒子、保存装备并 `remove(...,"DOWNED")`。`PetListener.death` 仅作异常兜底。休养秒数取当前等级 `Cooldowns.Respawn`，到时可重新召唤，不能丢掉装备或成长。
- **装备与亡灵**：僵尸、骷髅射手及其原版变种（`Zombie` / `AbstractSkeleton`）支持四件原版盔甲，不能用 Bukkit `canUseEquipmentSlot` 作为“能渲染盔甲”的充分条件（实测狐狸也返回 true）。装备统一经 `PetService`，存储集中在 `PetDataStore`；收回/击倒/卸载前保存实体当前装备，再次召唤穿回，不能把装备作为普通掉落。装备变更必须保留 ItemStack 元数据与数量守恒（换装退回旧件，背包满是掉落，不能复制或吞掉）。这些亡灵伙伴召唤时关闭白天自燃（`setShouldBurnInDay(false)`），但火/岩浆伤害照旧。
- **跟随**：`FollowKeeper` 约每 5 tick 重算路径，远离时加速，约 80 tick 没有进展时以粒子和音效传送到主人身边。待命、召回、骑乘、战斗结束等状态切换必须让它正确停下/恢复，避免与寻路争抢实体控制。
- **配置重载**：校验先异步读文件，通过后在主线程应用；目录为空或有错误时保留旧目录/旧宠物。只有对应定义实际改变或被删除时才收回该活跃伙伴。修改/新增资源默认配置不会自动覆盖正式服已有文件，交付时要写清迁移或手工调整步骤。
- **Doctor 与诊断**：管理员 `/pets doctor` 调 `PetService.doctor(sender)`；`applyCatalog` 把最近 `catalog.issues()` 存进 `lastConfigIssues`（即便有错误保留旧配置也会显示），doctor 报告配置数、ModelEngine/MythicMobs/CraftEngine/mcMMO/PlaceholderAPI 启用状态、需求模型/MM 的配置数、运行中的外观/MM 上下文数、`data.backendName()/configuredType()/lastIssue()`，有缺插件/MySQL回退/配置问题给出中文警告。`PetDataStore.reloadStorage` 维护 configuredType 与 lastIssue；`/pets check` 展示亲密度、当前外观、是否战斗。
- **存储**：`PetDataStore` 是唯一入口；默认 `storage.yml: pdc` 直接使用玩家 PDC，`mysql` 模式下按 UUID 缓存全部宠物记录并写穿 MySQL `liupets_` 前缀表（schema 在 `MySqlPetStore` 自动创建）。玩家加入时 `PetDataStore.load` 载入共享记录；若该玩家在共享库无任何记录，会把当前 PDC 值导入 MySQL 且不删 PDC。`.dsh/release.yml` 只部署 jar；生产启用 MySQL 需同步三台服务器的 `plugins/LiuPets/storage.yml` 并确保库存在，**不要把真实密码提交进仓库**。保留 PDC key 前缀（`name_xp_`、`xp_`、`bond_`、`favorite_xp_`、`grant_xp_`、`respawn_xp_`、`armor_<slot>_`）；MySQL 的 `pet_id` 使用 `utf8mb4_bin` 以保持 ID 大小写。连接失败要保留旧存储方式并记录警告；`/pets reload` 重连并重载在线玩家档案。`PetRecord.revision` 由 load 读回、INSERT 成功置1、UPDATE 成功+1；`MySqlPetStore.save`：rev0 普通 INSERT（碰唯一键抛“拒绝覆盖”），rev>0 用 `UPDATE ... WHERE uuid=? AND pet_id=? AND revision=?`，行数≠1 抛“已被其他服务器更新”且不推进 revision；不能恢复 ON DUPLICATE KEY UPDATE。JDBC 双连接回归脚本在 D:\mctest\temp\liupets-conc（临时，不入库），结果13/13。
- **可选联动**：先检查插件存在再注册/调用，失败要降级而不是抛到启动流程。ModelEngine 不可用时允许原版模型。CraftEngine 物品解析优先于原版 Material，失败回退不能导致菜单打不开。
- **MythicMobs 桥接**：`pom.xml` 以 `provided` 引入本地缓存的 `io.lumine:Mythic-Dist:5.12.1`（本机 jar 与生产 5.14.0 相同）。`MythicPetBridge.register` 仅在 `isPluginEnabled("MythicMobs")` 时调用，经 `CustomComponentRegistry` 注册 `integration.mythic.placeholders` / `targeters` 两个包。`@MythicPlaceholder(placeholder="pet.damagemodifier")` 返回 `LiuPetsAPI.combatDamage(entity)`（当前 Combat.Damage，未找到宠物回退 1）；`@MythicTargeter(name="petOwner")` 通过 `LiuPetsAPI.fromEntity` 找 owner。伙伴召唤时只有 `Definition.usesMythic()` 为真的宠物才 `attach`（配置任意技能/Timer 动作调用MM；`hearts`/`heal:` 不是MM，random会递归判断），否则不注册，避免普通狐狸在不必要地进入 Mythic tick 后跟随距离回归失败；`attach` 以 `new ActiveMob(AbstractEntity,MythicMob,1.0)` 注册轻量 ActiveMob（`HUSK` 等无 vanilla override 时回退到 `CAVE_SPIDER` 的 vanilla type，仅作为 caster 壳且 `DespawnMode.NEVER`，不调用 spawn 选项/技能），`setOwnerUUID`；`Companion.update` 调 `PetService.syncMythicTarget` → `ActiveMob.setTarget` / `resetTarget + voidTargetChange`（不清 newTarget 会残留战斗状态），`remove` 在 `Despawn` 触发后 `detach` 注销，避免残留。`SkillPlan.Action` 多一个 `LivingEntity target` 参数（可 null），`MythicSkills.invoke(caster,id,target,trigger)` 走 `castSkill(Entity,String,Consumer<SkillMetadata>)`，回调 `MythicPetBridge.applySkillTarget(metadata,target,trigger)`：`setEntityTarget`、把主人写入 `setTrigger`（Hana `owner{}` TriggerCondition 必需）、并同步 ActiveMob 目标；无 trigger 的旧三参重载以 caster 为 trigger。实测 `@target`、真实 `Pet_Hana_Skill_Heal/Sword/Magicsmash/Explode/Leap/Dodge`、`Pet_Interact_Hana`（AI 暂停/恢复）、`@EIR{ignore=owner}` 不伤主人/旁观者仍伤敌人、`examples/LiuPets_Hana_Support.yml` 的 `LiuPets_Hana_HealCheck` 半血条件（100%不触发、40%时主人 10→20），Hana 探针 43/43（含后续受击取消验证；该轮曾为 38/38）。受击取消通道：`MythicSkills.cast` 返回 `CastResult(accepted,cancelled)`，对每次带回调施法创建 `IParentSkill` 取消监器并经 `applySkillTarget(…,watcher)` 写入 `metadata.setCallingEvent`，只有技能实际执行 `CancelEvent` 时才 cancelled；`SkillPlan.fireCancellable` 只给 `Companion.fireDamaged()` 使用，`PetListener.damage` 在 Damaged 触发返回取消时取消原伤害（非全局取消，GCD 中条件失败仍正常受伤）。实服验证自动 Dodge 取消 30→30 并治疗主人 10→17，GCD 中同一受击正常 30→28.08；`examples/hana.yml` 用 `Damaged: random:mm:Pet_Hana_Skill_Dodge,heal:0,heal:0` 实现 1/3 受击闪避，Hana 探针 43/43。自动循环注意：原 `Pet_Hana_Skill_Heal` 带 `offgcd`，Timer40 的随机战斗技能几乎持续占 GCD 会让 Timer100 永远进不去；`examples/LiuPets_Hana_Support.yml` 现用 `LiuPets_Hana_AutoHeal` 复制原治疗动作/25秒Cooldown/82tick GCD/AI/动画和 `incombat true`，去掉 `offgcd`，`LiuPets_Hana_HealCheck` 只保留 `healthpercent{p=<50%}` 后调用它。自动组合探针实服6/6（Timer40 自动伤害4tick内、Timer100 将主人10→20 122tick），修正包装已同步三服。`examples/hana.yml` 是新版 Hana 样例，Timer100 引用该包装，部署时需把支持文件一并放入 MythicMobs 技能目录。无 MythicMobs 的实服模式已回归通过；不要在 `LiuPets` 静态初始化或任何必加载路径直接引用 Mythic 类型，否则缺少该插件时会 NoClassDefFound。
- **外部 API**：`LiuPetsAPI` 与 `PetChangeEvent` 的公开包名是 `cn.liu.pets.api.*`，通过 ServicesManager 注册。新增 API 时同步更新 README 的“Bukkit 服务/事件”；不要无必要破坏已有签名。`currentModel(UUID)` 返回当前阶段模型 ID（空=原版，非伙伴也空）；`combatDamage(UUID)` 已经是阶段倍率后的生效伤害。

## 界面与文案约定

- 普通右键自己的伙伴只打开 `PetMenus.companion` 专属面板，不能同时触发 `Interact`；左键或潜行右键触发 `Interact`，不能再打开面板。僵尸/骷髅家庭的手持护甲右键优先穿戴；潜行+手持食物仍优先快速喂食；其他不能穿戴的伙伴忽略护甲并走普通交互。图鉴、收藏、坐骑、详情、喂食、技能等入口保持可用，未拥有伙伴可在图鉴中预览但不能召唤或收藏。面板结构固定为总览（11 成长、13 肖像、15 状态、16 装备、20/22/24 跟随/喂食/召回、30 互动、38/40/42 坐骑/改名/收回、46 技能页、48 详情、49 关闭）与 `growth` / `skills` / `equipment` / `details` 子页；子页用 48 返回伙伴面板、49 关闭。装备子页使用真实装备物品展示（保留元数据），支持空槽从背包装备、点击已装备件卸下和全部卸下。改动槽位必须同步更新实服菜单探针。
- 使用 Adventure `Component` 构建物品名、Lore 和聊天中的本地化物品/技能名。不要向玩家显示 `SWEET_BERRIES` 之类原始配置键；原版名优先用可翻译名，CraftEngine 名优先用其物品名。通过 `PetMenu` 构建按钮时注意强制非斜体，避免默认斜体样式。
- 喂食按钮必须使用配置食物的真实图标；距离等数字用 `Text.number` 去掉多余的 `.0`。mcMMO 技能名通过 `LevelGate.skillName` 显示中文映射。
- 少数客户端模组会在工具提示底部额外绘制蓝色斜体 `Minecraft`。它不在服务端 ItemStack 的 tooltip 数据中，插件无法移除；不要为此继续堆 Lore 补丁或声称已屏蔽。
- 玩家反馈的行为回归优先：实服验证右键、聊天和 Lore 内容；客户端语言相关的可翻译文本需注意中文客户端环境。

## 配置与文档

- 骷髅 RANGER 样板：`examples/skeleton.yml` 引用 `examples/LiuPets_Skeleton_Support.yml` 的 `LiuPets_Skeleton_Shot`（`<pet.damagemodifier>` @target）；MM 缺失时 RangedAttack 无动作会回退内置基础远程。样板探针7/7（敌人99.535→95.599、保持8格）。当前生产只有 Hana.bbmodel，所以示例不写不存在的骷髅 Model，真实蓝图可用后再加 `Model`。
- 旧版 MCPets/LiuPets 迁移用 `tools/migrate_pets.py <plugins> [--output file.zip]`，只读旧目录生成 Pets 副本+=review.txt；旧 Levels.DamageModifier 转为 Combat.Damage 首级值 + 每级 DamageMultiplier（相对倍率），未支持的旧属性/技能行进 review。`python -X utf8 -m unittest -v tools/test_migrate_pets.py` 是纯 Python 单测；脚本不要自动写入/覆盖任何正式服目录。
- 默认宠物资源在 `src/main/resources/Pets/fox.yml`，运行时目录是服务端 `plugins/LiuPets/Pets`；首次目录不存在才保存默认狐狸。YAML 的数值/布尔不要加引号，未知 `Combat` 字段、重复 ID、非法范围等应报清晰中文错误并保留旧配置。
- 根命令 `/pets`（别名 `lpets`），玩家权限 `liupets.use` 默认开启，管理权限 `liupets.admin` 默认 op。配置项、命令、PlaceholderAPI 变量、API 行为变更时同步更新 `README.md`。
- 玩家文档、面向玩家的文案与提交信息用中文；代码注释可沿用现有的英文风格。日志/异常避免无上下文堆栈，玩家侧错误要能行动（保留旧配置、指出文件和原因）。

## 交付检查

1. `clean package` 通过，新逻辑有对应测试；没有验证过的行为不要写成已测。
2. 检查 `git diff` 与工作树，确认没有临时探针、`target/`、迁移产物或无关改动进入提交。
3. 行为/配置/API 变化已写入 README，文案与配置默认值一致。
4. 若发布：核对构建产物大小/SHA-256 与三台正式服一致，报告备份或回滚位置，并提醒维护窗口重启/重载。
