# LiuPets

独立的 Paper 宠物插件，使用 Java 21 和 Paper 1.21 API。运行 mvn clean package 构建。模型接口由 ModelEngine R4 提供，MythicMobs 通过可选的运行时接口调用。仅使用原版实体及内置动作时，两者均可省略。

## 项目架构

入口只负责组装组件，功能按职责分层，新增模型后端、联动、命令或玩法时不需要再改一个巨型主类。

```text
cn.liu.pets
├─ LiuPets.java                 插件启动：装配服务、命令、监听器和对外 API
├─ api/                         稳定对外接口
│  ├─ LiuPetsAPI.java           ServicesManager 获取的服务接口与只读快照
│  └─ PetChangeEvent.java       变更事件
├─ command/                     Bukkit 指令层
│  ├─ PetCommand.java           玩家/管理员指令与中文帮助、补全
│  └─ RewardCommand.java        发放、回收、经验与检查
├─ config/                     纯配置模型
│  ├─ Definition.java           单只伙伴的完整定义
│  ├─ Combat.java               协战配置
│  ├─ Growth.java               等级阶段与奖励
│  └─ PetCatalog.java          异步读取 YAML 与冲突检查
├─ runtime/                     核心运行时
│  ├─ PetService.java           伙伴生命周期与 LiuPetsAPI 实现
│  ├─ Companion.java            单个已召唤伙伴的状态
│  ├─ FollowKeeper.java         跟随、奔跑追赶与卡住传送兜底
│  ├─ CompanionCombat.java      事件驱动的协战目标控制器
│  ├─ SkillPlan.java            技能与定时器编译执行
│  └─ PetListener.java          Bukkit 事件适配层
├─ ui/                          中文图形界面
│  ├─ PetMenus.java             图鉴、详情页、右键交互面板与伙伴装备
│  └─ PetMenu.java              菜单容器、按钮与槽位动作
├─ model/                       模型抽象
│  ├─ PetModel.java             渲染/骑乘接口
│  └─ ModelEngineModel.java     ModelEngine R4 实现
├─ integration/                 可选联动适配
│  ├─ MythicSkills.java         MythicMobs 技能调用
│  ├─ mythic/                   Hana 兼容占位符/目标器（MythicMobs 5.14）
│  ├─ LevelGate.java            mcMMO 等级门槛
│  ├─ CraftEngineItems.java     CraftEngine 物品与图标
│  └─ PetPlaceholders.java      PlaceholderAPI 扩展
├─ storage/
│  ├─ PetDataStore.java         玩家数据的统一入口（PDC / MySQL 可切换）
│  ├─ MySqlPetStore.java        MySQL 共享存储与表结构
│  └─ PetRecord.java            单只伙伴的可变持久化记录
└─ util/
   └─ Text.java                 中文进度条与数字格式化
```

数据流保持单向：`command/ui/listener → PetService → config、storage、model、integration`。屏幕渲染和实体操作都在主线程；只有 YAML 文件遍历读取走异步。

## 第一只宠物

请在单独的测试服加载。新旧插件同名，不能共存，也不要让新版直接读取旧版数据目录。首次加载生成 plugins/LiuPets/Pets/fox.yml。复制该文件并改 Id 即可新增宠物，子目录也会读取。每位玩家同时召唤一只，下线或该宠物定义被修改或删除时收回。检查配置、加载失败或定义未改变时保留当前伙伴。右键自己的伙伴会打开专属交互面板，左键或潜行右键可触发互动技能。

- /pets 打开菜单，/pets help 查看游戏内指令说明。/pets spawn fox 召唤，/pets revoke 收回。
- /pets skill 列出当前宠物技能。/pets skill 治疗 为主人恢复 4 点生命。技能冷却按“伙伴 + 技能”独立计算；未写 Cooldown 的旧 Signals 技能沿用 20 tick 默认冷却。
- /pets validate 仅检查配置格式，/pets reload 检查通过后应用配置。两个命令都需要 liupets.admin。普通玩家默认拥有 liupets.use。Permission 留空即可公开。

### 修改配置的流程

编辑 Pets 下的 .yml 后运行 /pets validate。命令在后台读取配置，检查 YAML、重复 ID、实体类型、属性范围、等级门槛和触发器等。聊天区最多显示前五条错误，控制台列出全部文件及原因。格式检查无法验证外部插件里模型、物品和技能是否存在。确认配置后执行 /pets reload。启动时同步加载初始目录，运行中重载会在文件读取和解析完成后回到主线程更新目录。

- 数字和布尔值不要加引号。Skills.Timer 下的周期键可使用 '40'，代表每 40 tick 触发一次。
- 目录为空或存在错误时，不覆盖之前的目录。临时禁用一份配置时可把扩展名换成 .disabled。
- 修改或删除宠物时，仅收回对应的活跃伙伴，原因是 CONFIG_CHANGED。新增宠物、修改注释或执行无变化的重载不会触发收回。

## 伙伴管理

右键自己的伙伴打开**伙伴交互面板**，可在一个界面中查看当前生命、亲密度、等级和战斗状态，并直接切换跟随/待命、喂食、召回、骑乘、改名、施放技能或收回伙伴。普通右键只打开面板；左键或潜行右键伙伴会触发 `Interact` 互动技能，不会同时打开面板（潜行并手持食物时优先快速喂食，手持可穿戴盔甲时优先穿戴）。图鉴详情页也保留相同的管理入口。使用 /pets name 小白 自定义当前伙伴名，/pets name - 恢复默认名。名称按玩家和宠物 ID 保存，最长 16 个字符。改名只改变实体名和显示名，不会更改宠物 ID。

伙伴面板以**总览**为首页：肖像显示生命、亲密度、跟随距离和外观，等级入口显示经验，状态入口显示定位/PvP 策略/战斗辅助。下方是跟随/待命、喂食、召回、互动技能、坐骑、改名、收回等直接操作。其余内容分到子页：

- **成长**：经验条、当前阶段、下一阶段属性预览、亲密度与休养时间。
- **技能**：手动技能列表，每项显示冷却状态并可点击施放。
- **装备**：四个盔甲栏位、背包装备/卸下/全部卸下（仅原版可穿戴实体开放）。
- **详情**：完整图鉴介绍、收藏、成长和全部技能。

- 伙伴默认紧跟主人：每 5 tick 校正一次路径，奔跑时会加速追赶，距离过远时自动传送。待命不会强制加载区块，离开过远时实体可能被收回。
- /pets stay 原地待命并停止自动协战；/pets follow 恢复跟随与协战。
- /pets follow 恢复跟随。
- /pets recall 将伙伴传送到自己身边并恢复跟随，冷却两秒。

API 的 displayName、rename、follow、recall 对应上述操作。ActivePet.displayName() 表示玩家设置后的名字，PetInfo.name() 表示配置名。%liupets_name% 使用显示名，%liupets_following% 返回 true 或 false。

## 伙伴装备与阳光免疫

僵尸、骷髅射手及其原版变种（如尸壳、溺尸、流浪者）可以穿戴原版盔甲，支持头盔、胸甲、护腿和靴子四个栏位。手持对应盔甲右键自己的伙伴可直接穿上，生存模式会从主手消耗一件，换下的旧盔甲放回背包（背包满时掉落在主人脚边）。右键打开伙伴面板，点击“伙伴装备”可以查看当前装备：点击空槽会从背包自动装备第一件匹配护甲，点击已装备的护甲或“卸下全部盔甲”会把它放回背包。只从背包、快捷栏和副手取用护甲，不会拿走主人身上正穿着的盔甲。狐狸等原版不能穿戴盔甲的实体不会开放装备管理，也不会消耗手中的盔甲。

伙伴装备连同附魔、改名、CustomModelData 和当前耐久保存在玩家数据中（默认 PDC，可切换为跨服 MySQL），收回、换宠、被击倒或插件卸载时写回，再次召唤同一只伙伴会自动穿回。若更改宠物定义后新实体不能穿戴原栏位护甲，该件护甲会退回主人背包或掉落在脚边。

僵尸、骷髅射手和幻翼等会在白天被阳光点燃的亡灵伙伴，被召唤后不会在白天自燃；该保护只针对阳光，火焰、岩浆等伤害仍正常生效。

## 单文件示例

```yaml
Id: frost
Name: 霜狼
Entity: WOLF
Role: HUNTER
Model: pet_frost_wolf
Icon:
  Material: BRICK
  CustomModelData: 3506
  Description:
    - "§b寒冰獠牙"
    - "§7霜狼的撕咬能冻结敌人。"
Health: 60
Speed: 0.3
Distance: 5
TeleportDistance: 24
Invulnerable: false
Silent: true
Combat:
  Enabled: true
  Damage: 4
  Range: 12
  Cooldown: 30
  Defend: true
  Pvp: ASSIST
  PreferredDistance: 6
Skills:
  Spawn: hearts
  Interact: heal:2
  Attack: mm:Pet_Frost_Wolf_Skill
  Damaged: hearts
  Despawn: hearts
  Timer:
    '200': hearts
  Signals:
    寒冰: mm:Pet_Frost_Wolf_Skill
```

删除 Model 行即可使用原版外观。模型资源由 ModelEngine 加载。Entity 必须是可生成的 Mob，建议使用温和生物。插件移除默认 AI，使用 Paper 寻路跟随。Distance 和 TeleportDistance 单位为格。被地形挡住且约 3 秒没有进展时，伙伴会带粒子与音效传送到主人身边，避免永久走失。

`Silent` 控制是否屏蔽宠物实体自身的原版声音，默认 `true`：空闲叫声、受击声、死亡声、脚步与攻击声等都由实体静音标记拦截，避免 Hana 等 ModelEngine 外观下仍传出 HUSK 原版叫声。插件自己的提示音、ModelEngine 模型音效和 MythicMobs 技能里直接播放的音效不受影响。确实需要原版叫声时可单独写 `Silent: false`，改完执行 `/pets reload`；设为 `false` 的伙伴正在运行时重载会重新召唤以应用该设置。

动作可以是单个字符串或列表。hearts 显示粒子，heal:数值 治疗主人，mm:技能名 或裸技能名调用现有 MM 技能。`random:分支1,分支2,...` 每次触发随机选择一个分支，例如 `random:heal:2,heal:3` 或 Hana 的四个战斗技能轮换。施法者是宠物实体。Attack 由主人直接攻击触发，RangedAttack 由 RANGER 伙伴的自动射击触发，Damaged 由宠物受伤触发，若该触发中的 MythicMobs 技能执行 `CancelEvent`，则真正取消本次伤害；Interact 由主人左键或潜行右键触发（普通右键只打开面板），Despawn 仅手动收回时触发。Timer 使用 tick 周期。依赖 MM 生物专属变量、仇恨、主人或目标的技能需要调整。技能调用失败会在日志中提示一次。

`Role` 可选 `GUARD`、`HUNTER`、`RANGER`、`SUPPORT`、`MOUNT`，缺省 `HUNTER`。`GUARD` 在主人 6 格内接敌，`HUNTER` 在 `Range` 内近战追击，`RANGER` 保持 `PreferredDistance` 并触发 `RangedAttack`（未配置时使用基础远程伤害，不贴脸近战）。`SUPPORT` 和 `MOUNT` 是非战斗定位：不自动选取攻击目标、不会自动触发 `Attack`，继续跟随并可使用 Timer、Interact、Damaged 与手动技能。

每个触发或信号也可以写成配置对象，从而单独设置冷却：

```yaml
Skills:
  Interact:
    Actions: [heal:4]
    Cooldown: 60
  Signals:
    治疗:
      Actions: [heal:4]
      Cooldown: 200
    星辉:
      Actions: [heal:2]
      Cooldown: 100
```

`Cooldown` 单位为 tick，0 表示无冷却；省略时手动 `Signals` 沿用 20 tick，其他触发默认 0。不同技能各自冷却、互不阻塞，同一技能的左键、潜行右键、菜单和 `/pets skill` 共用冷却。冷却或施放失败会在 action bar 提示剩余秒数/原因；技能菜单的 Lore 会显示实时剩余冷却。旧的字符串/列表写法继续有效。

## MythicMobs 联动

MythicMobs 5.14 可用时，LiuPets 会注册旧 MCPets/Hana 宠物技能使用的兼容组件：

- `<pet.damagemodifier>`：返回该伙伴当前配置的 `Combat.Damage`，供 Hana 等技能按伙伴攻击力缩放。
- `@PetOwner`：解析为当前宠物的在线主人，供治疗、增益或只作用于主人的技能使用。

定义中任意动作调用 MythicMobs 技能时，伙伴召唤时还会注册为轻量 MythicMobs ActiveMob（只使用内置动作的普通伙伴不注册，避免无谓开销），并把当前战斗目标与主人作为施法 trigger 同步给 MythicMobs，因此 `@target`、`incombat`、`offgcd`、`owner{}` 等原 Hana 技能条件可以按 LiuPets 的实际目标工作；同时写入主人关系，让原技能的 `ignore=owner` 过滤生效，收回、击倒和换宠时会注销，不把伙伴永久交给 MythicMobs 的独立 AI。隔离测试服用真实 MythicMobs 5.14 与 ModelEngine R4.1 验证过：`Model: hana` 能加载并关闭 `Hana.bbmodel`；`<pet.damagemodifier>` 和 `@PetOwner` 能让测试技能治疗主人；`@target` 能把伤害打到 LiuPets 选择的目标；真实的 `Pet_Hana_Skill_Heal`、`Sword`、`Magicsmash`、`Explode`、`Leap`、`Dodge` 与 `Pet_Interact_Hana` 均已通过；`Sword` 三段连击从 100 打到 78.34，`Magicsmash`、`Explode` 图腾与 `Leap` 范围伤害均生效；范围伤害不伤主人或旁观玩家但仍伤敌人；半血自动治疗包装在 100% 宠物生命时不触发、在低于 50% 时触发真实治疗；受击触发的 Dodge 通过原技能 `CancelEvent` 真正取消该次伤害并治疗主人，处于全局冷却时不会免伤（探针 43/43）。自动循环组合也已在实服验证：Timer40 的随机战斗技能在无手动施法时会自动造成伤害，Timer100 在宠物生命 40% 时将主人从 10 治到 20（6/6）。

新版 Hana 配置样例见 [examples/hana.yml](examples/hana.yml)：`random:` 定时随机施放四个战斗技能，`Damaged: random:mm:Pet_Hana_Skill_Dodge,heal:0,heal:0` 以 1/3 概率触发受击闪避，并通过 [examples/LiuPets_Hana_Support.yml](examples/LiuPets_Hana_Support.yml) 的 `LiuPets_Hana_HealCheck` 每 100 tick 检查半血自动治疗。包装调用 `LiuPets_Hana_AutoHeal`：它保留真实治疗动作、25 秒冷却与 `incombat`，但去掉了原 `Pet_Hana_Skill_Heal` 的 `offgcd`，否则 Timer40 的随机战斗技能会持续占据 GCD，使 Timer100 的自愈一直进不去。该包装文件需要放入三服的 MythicMobs 技能目录并重载。三台正式服的迁移配置和包装已投放到磁盘，需重启确认生效；不要直接把旧版 `rpg_pet_hana.yml` 里的 MythicMob 整个当作新版宠物实体使用，新版实体、跟随和冷却由 LiuPets 管理，MythicMobs 只负责技能表现。

骷髅样板见 [examples/skeleton.yml](examples/skeleton.yml)：`Role: RANGER`、保持 `PreferredDistance: 8`、通过 `RangedAttack: mm:LiuPets_Skeleton_Shot` 调用 [examples/LiuPets_Skeleton_Support.yml](examples/LiuPets_Skeleton_Support.yml) 的远程技能并读取 `<pet.damagemodifier>`；未启用 MythicMobs 时会回退到内置基础远程伤害。骷髅实体支持四件原版盔甲。生产服当前没有可用的骷髅 ModelEngine 蓝图，所以示例不写不存在的模型 ID；有真实蓝图后可在定义或成长阶段写 `Model`，成功加载后 `<pet.damagemodifier>`、目标上下文和阶段倍率同样适用。

## ModelEngine 坐骑

把以下字段写入宠物文件，模型需要有驾驶座骨骼。MountType 是 ModelEngine 的控制器名，默认 walking。飞行坐骑使用 flying。仅在需要额外骑乘权限时设置 MountPermission。

```yaml
Model: pet_frost_wolf
Mountable: true
MountType: flying
MountPermission: liupets.ride.frost
```

召唤后在 5 格内点击详情页的鞍，或使用 /pets mount。/pets dismount 下坐骑。骑乘时暂停跟随和召回。API 提供 mount、dismount、ActivePet.riding() 和 PetInfo.mountable()。%liupets_riding% 表示当前是否骑乘自己的伙伴。

## 战斗协助

Combat 默认启用：即使宠物文件没有写 Combat 节点，也会以默认伤害 2、范围 12、间隔 30 tick 协助主人。可用下面的配置调整，显式设置 Enabled: false 才会关闭。

```yaml
Combat:
  Enabled: true
  Damage: 4
  Range: 12
  Cooldown: 30
  Defend: true
  Pvp: ASSIST
  PreferredDistance: 6
```

- Enabled 默认 true。关闭后伙伴不会自动选择战斗目标，原有的 Attack、Damaged 等技能触发仍可使用。
- Damage 是每次命中的基础伤害，默认 2，须大于 0 且不超过 1024。
- Range 是目标与主人的最大距离（格），默认 12，范围 2 至 48。Cooldown 是两次命中的最短间隔（tick），默认 30，至少为 5。
- PreferredDistance 是 RANGER 的期望站位距离，默认 6，范围 2 至 32 格；伙伴会接近/后撤来保持该距离。
- Defend 默认 true。启用后，主人或伙伴被敌对生物攻击时，伙伴会反击攻击者；设为 false 后，只在主人攻击可攻击目标时协助。玩家射出的弹射物也按该玩家攻击处理。
- Pvp 默认 ASSIST，可选 OFF、DEFEND、ASSIST，且仍受世界 PvP 开关限制。OFF：不把玩家设为战斗目标，并取消其他玩家来源的伙伴伤害；DEFEND：只有主人或伙伴被玩家攻击时才反击；ASSIST：另外会在主人主动攻击玩家时协战。YAML 会把未加引号的 `OFF` 读成布尔值 false，插件同样按 OFF 处理；`ASSIST`、`DEFEND` 建议保持大写或加引号。
- 主人不能伤害自己的伙伴：近战、横扫和主人射出的弹射物都会被拦截，不扣生命，也不会触发 `Damaged`。在开启 PvP 的世界中，`Pvp: OFF` 会取消其他玩家对伙伴的伤害；默认 `ASSIST` 和 `DEFEND` 允许其他玩家伤害伙伴，伙伴会按策略反击。需要完全免疫常规伤害时可设置 `Invulnerable: true`。
- 伙伴造成的玩家伤害同样受目标控制：只有当前战斗目标且符合 PvP 策略的玩家才会受伤；其他围观玩家和主人会被拦截，即使 MythicMobs 的范围技能覆盖了他们也不会误伤。

伙伴不会主动攻击没有参战的玩家，也不会把盔甲架或其他 LiuPets 伙伴当作目标。普通情况下它协助攻击 Bukkit Enemy；开启 PvP 的世界中，其他玩家攻击主人或伙伴、或主人攻击其他玩家时，该玩家会成为协战或反击目标。PvP 关闭的世界中，其他玩家对伙伴的玩家来源伤害会被取消，伙伴也不会把玩家设为目标。目标来自实际发生的伤害事件，不扫描周围实体。主人再次攻击会刷新目标；目标死亡、离开范围、切换世界，或 8 秒内既未被再次指定也未被伙伴命中时，伙伴会停止追击并恢复跟随。待命、召回、骑乘、收回和主人死亡都会结束当前战斗。

### 击倒与休养

宠物不会永久死亡。受到致命伤害时会取消这次死亡结算并进入休养而不是掉落装备：停止战斗、若正在骑乘则先让主人安全下坐骑、保存装备耐久、写入休养截止时间并收回实体。主人会收到中文提示和音效/粒子反馈。PvP 开启时其他玩家可以把伙伴打到击倒；弹射物、火焰、摔落等致命伤害也使用同一流程。休养时间取当前成长阶段的 `Cooldowns.Respawn` 秒数，期间无法再次召唤；时间结束后可满生命重新召唤并自动穿回装备。`Invulnerable: true` 仍会使伙伴免疫常规伤害。

宠物造成伤害时，伤害来源是该宠物实体。Attack 等 MythicMobs 技能仍由对应触发调用，其实际作用范围和控制效果由技能配置决定，插件不保证第三方技能不会波及友方。伙伴击杀敌怪时，若主人与伙伴同世界且相距不超过 32 格，主人会获得 Experience.Kill 经验。%liupets_fighting% 表示伙伴当前是否正在协助战斗。

## 迁移

在装有 Python 3 和 PyYAML 的环境运行 `python3 tools/migrate_pets.py /mc/fb/plugins --output pets.zip`（Linux；也可用标准输出重定向）。脚本只读取配置。压缩包内 Pets 为转换副本，review.txt 列出未转换条目。旧版 Levels 的 `DamageModifier` 会转换为 `Combat.Damage` 基础值加每级 `DamageMultiplier`，保留原来的相对成长；`ResistanceModifier`、Power、Announcement、背包扩展、皮肤和自定义图标模型数据仍未映射。先检查技能、实体与模型，再复制到独立测试服。模型附加参数、复杂条件、原 AI 和技能目标不会自动还原；玩家数据不会迁移。

## 图鉴与喂养

顶部的书、星星和马鞍分别切换全部伙伴、我的收藏和我的坐骑。全部伙伴页会列出所有已配置的宠物，已拥有的排在前面，尚未拥有的以灰色显示。左键可打开任意宠物的图鉴详情，尚未拥有的伙伴会显示所需权限和解锁提示，但不能召唤或加入收藏；星标页和坐骑页只列出已拥有且符合条件的伙伴。点击详情页的星星添加或取消收藏。/pets favorites 直达收藏页，/pets info 查看当前伙伴，/pets info fox 查看指定宠物的图鉴详情（尚未拥有的也可以预览）。收藏按玩家与宠物 ID 保存在玩家数据中。

左键查看详情；已拥有的伙伴可右键快速召唤或收回。下方指南针打开当前伙伴，紫水晶施放手动技能。图鉴每页 28 只。右键已召唤的伙伴打开交互面板，点击“喂食伙伴”会从背包任意位置消耗一份匹配食物，每次恢复 4 点宠物生命并增加 5 点亲密度；也可以潜行并手持食物右键快速喂食。满血且亲密度达 100 后不消耗。亲密度按宠物 ID 保存在玩家数据中，改 ID 即视为另一只宠物。

界面中的物品名使用可翻译文本，原版 `SWEET_BERRIES` 会按中文客户端显示为“甜浆果”；CraftEngine 食物优先读取物品自身名称，找不到翻译时才回退到配置 ID。喂食按钮直接使用该食物的真实图标，距离等数值会省略多余的 `.0`。少数客户端模组会在工具提示底部额外绘制物品来源（如蓝色斜体的 `Minecraft`），这一行不来自插件数据，服务端无法关闭。

下列键直接放入对应宠物文件。Icon.Material 和可选的 Icon.CustomModelData 是 CraftEngine 图标不可用时的备用配置，需要客户端资源包提供对应贴图。Icon.Description 的文本列表显示在详情页。Food 可以填原版材质名或 CraftEngine 完整 ID。只使用原版物品时删除 CraftEngine 行。

```yaml
Icon:
  Material: BONE
  CraftEngine: garden:fox_icon
Food: garden:berry
mcMMO:
  Skill: TAMING
  Level: 15
```

不需要等级要求时删掉整个 mcMMO 节点。未启用 mcMMO 时带等级门槛的宠物无法召唤。已召唤宠物每秒重新检查一次权限和等级。

## 伙伴成长

每只宠物独立累计经验，数据与亲密度一样保存在玩家绑定存储中（默认 PDC，可切换 MySQL 跨服同步）。示例狐狸击败 10 只敌怪即可升级。宠物须在主人同一世界且距离不超过 32 格。成功消费食物也能获得经验。下例中的 Kill 和 Feed 是每次奖励，ExperienceThreshold 是累计门槛，首档必须为 0，各档不能重复。未配置 Levels 时不累积经验。

```yaml
Experience:
  Kill: 10
  Feed: 5
Levels:
  start:
    Name: 初识
    ExperienceThreshold: 0
    MaxHealth: 24
    Cooldowns:
      Respawn: 15
  friend:
    Name: 挚友
    ExperienceThreshold: 100
    MaxHealth: 32
    Regeneration: 0.5
    DamageMultiplier: 1.5
    Model: awakened_fox
    Cooldowns:
      Respawn: 10
```

升级保留血量比例，可配置 Skills.LevelUp。Regeneration 为每秒恢复生命值，Cooldowns.Respawn 是被击倒后的休养秒数。`DamageMultiplier`（可选，默认 1.0，范围 0.1–100）按当前阶段缩放实际伤害：普通近战/远程、MM 的 `<pet.damagemodifier>` 和 API `combatDamage` 都返回 `Combat.Damage × 当前阶段倍率`。外部插件可调用 progress(player, id) 读取当前等级及经验，满级 nextThreshold 为 -1。调用 grantExperience(player, id, amount) 授予正数经验，达到最高门槛后停止累加。当前生命上限取 ActivePet.progress().maxHealth()，PetInfo.maxHealth() 是基础配置值。

技能的 `UnlockLevel`（可选，默认 1）按成长阶段解锁手动信号、触发技能和 Timer；未解锁时菜单显示“需要 Lv.N 解锁”，手动施放会在 action bar 给出提示：

```yaml
Skills:
  Signals:
    星击:
      Actions: [heal:4]
      UnlockLevel: 3
  Timer:
    '100':
      Actions: [heal:1]
      UnlockLevel: 2
```

`Skills.Timer.<周期>` 同样支持 `Actions` / `Cooldown` / `UnlockLevel` 对象。Timer 的 `Cooldown` 表示同一伙伴这个 Timer 两次实际触发之间的最小 tick 间隔，并按伙伴独立计算；未写时按指定周期触发（等效于以周期为最小间隔），显式 `0` 不增加额外限制。冷却未到的周期会被跳过，不会补发。

亲密度提供信任收益：召回冷却随亲密度 25 / 50 / 75 从 40 tick 缩短为 30 / 20 / 10 tick；成功喂食恢复的生命也从 4 提升到 6 / 8 / 12。伙伴面板的喂食与召回说明会按当前亲密度显示实际数值，成长面板显示当前信任收益。图鉴卡片和详情会展示已解锁的外观收藏数量与列表。

阶段也可以指定 `Model`（ModelEngine 模型 ID）实现外观进化：省略时继承上一阶段，再回退到基础 `Model`；普通原版外观不写模型。升级时会先加载新阶段模型并确认存在，再移除旧模型，某一级未写 Model 会沿用上一阶段。模型加载失败会保留当前外观并在日志给出原因，召回/击倒后的重召也使用当前阶段模型。成长页会显示当前和下一阶段外观，API `currentModel(entity)` 返回当前生效的模型 ID。

## 跨服共享存储

首次启动会在 `plugins/LiuPets/storage.yml` 生成存储配置；默认 `type: pdc` 仅使用单服玩家 PDC。需要让 99、zy、fb 共享宠物数据时，三台服务器都填写同一个 MySQL 数据库并设置 `type: mysql`：

```yaml
storage:
  type: mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: liupets
    username: root
    password: '在这里填写实际密码'
    table-prefix: liupets_
    connect-timeout-seconds: 5
```

表 `liupets_player_pets` 会在首次连接时自动创建，不需要手工建表。玩家加入时从共享库读取最新数据；经验、亲密度、收藏、直接授权、休养时间、改名、装备的每次修改都会写回。首次在共享库找不到某位玩家时，会把该玩家在当前服务器的 PDC 数据导入 MySQL（PDC 不删除）。数据管理失败时保留原存储方式并写控制台警告；执行 `/pets reload` 会重新连接并重新加载在线玩家数据。共享记录使用 `revision` 乐观锁：写入只在该版本仍与数据库一致时成功并把版本 +1，其他服务器已推进版本时旧连接的覆盖会被拒绝并记录警告，不会用旧数据覆盖新数据；冲突后重新进入服务器或执行 `/pets reload` 获取最新记录。旧版 MCPets/LiuPets 的 YAML 数据不会自动导入。

## PlaceholderAPI

%liupets_level%、%liupets_rank%、%liupets_xp% 分别表示等级序号、等级名和累计经验。%liupets_active%、%liupets_fighting% 返回 true 或 false。%liupets_id%、%liupets_name%、%liupets_model% 在无宠物时为空。%liupets_health%、%liupets_max_health%、%liupets_bond% 在无宠物时为 0。主线程每 10 tick 更新生命、亲密度和战斗状态快照，异步查询只读取快照。

## 商城、战令和管理命令

控制台或 liupets.admin 管理员可以使用以下命令。玩家必须在线，使用完整玩家名。永久授权保存在玩家绑定存储中；启用共享 MySQL 时在 99、zy、fb 之间同步，仍使用 PDC 时只在本服生效。

| 命令 | 用途 |
| --- | --- |
| /pets unlock 玩家 ID | 发放宠物，重复发放不会重复通知 |
| /pets lock 玩家 ID | 撤销直接授权，失去归属时自动收回 |
| /pets doctor | 诊断配置、联动插件、当前伙伴外观/MM上下文与存储后端；管理员和命令台可用 |
| /pets check 玩家 ID | 查看直接授权、归属、可用条件、等级、经验、亲密度、当前外观与是否战斗 |
| /pets xp 玩家 ID 数量 | 发放正整数经验，达到最高门槛后停止 |

只对获得奖励的玩家开放时，请设置独立的 Permission 并确保普通玩家默认没有该权限。空 Permission 表示公开。lock 不会删除权限插件授予的权限，也不会抹去成长数据。授权不能跳过 mcMMO 门槛、使用权限或骑乘权限。

## Bukkit 服务

第三方插件编译时以 provided 引入本插件 jar，在 plugin.yml 声明 depend: [LiuPets]。在主线程通过 ServicesManager 获取 cn.liu.pets.api.LiuPetsAPI。catalog 返回宠物定义列表，active 按主人 UUID 查询，fromEntity 按宠物实体 UUID 查询。available 检查条件，spawn 和 revoke 管理召唤，cast 请求施放手动技能，feed 从玩家背包取用匹配食物喂食当前伙伴，affinity 和 setAffinity 读取或设置 0 到 100 的亲密度，openMenu 打开图鉴。combatDamage 返回活跃伙伴当前生效伤害（Combat.Damage × 当前阶段 DamageMultiplier，0 表示不是伙伴），currentModel 返回当前阶段模型 ID（空字符串表示原版外观），供联动技能读取。ActivePet.fighting() 表示伙伴当前是否正在协助战斗。cast 返回 true 表示已接受请求，不保证第三方技能产生效果。

```java
import cn.liu.pets.api.LiuPetsAPI;

LiuPetsAPI api = Bukkit.getServicesManager().load(LiuPetsAPI.class);
if (api != null && api.available(player, "fox")) {
    api.spawn(player, "fox");
    api.active(player.getUniqueId()).ifPresent(state -> player.sendMessage(state.pet().name()));
}
```

granted 查询直接授权，owned 包含公开、权限和直接授权三种来源。unlock 和 lock 仅在授权记录发生改变时返回 true。重复发奖应结合 granted 判断。available 表示满足权限和等级要求，实际召唤仍需检查休养冷却和模型可用性。

favorite(player, id) 查询收藏，setFavorite(player, id, enabled) 在收藏状态改变时返回 true。openDetails(player, id) 打开任意已配置伙伴的图鉴详情，尚未拥有的伙伴也可预览。

### 事件

监听 cn.liu.pets.api.PetChangeEvent 可获取变更通知。getPlayer() 和 getPetId() 标识归属。getAction() 包括 UNLOCK、LOCK、SPAWN、REMOVE、RENAME、SKILL、FEED、LEVEL_UP、FAVORITE。收藏事件的 getDetail() 返回 true 或 false。SPAWN 和 REMOVE 可读取 getEntityId()，其他类型返回 null。getDetail() 对应改名后的名字、请求的手动技能、喂食后的亲密度、升级后的等级序号或移除原因。通知同步执行且不可取消。需要再次改变宠物状态时请排到下一 tick。

```java
@EventHandler
public void onReward(PetChangeEvent event) {
    if (event.getAction() == PetChangeEvent.Action.UNLOCK) {
        getLogger().info(event.getPlayer().getUniqueId() + " 解锁 " + event.getPetId());
    }
}
```
