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
├─ storage/              PetDataStore：玩家 PDC 的唯一读写入口
└─ util/                 Text：中文进度条与数字格式化
```

数据流保持单向：`command/ui/listener → PetService → config、storage、model、integration`。`PetService` 负责生命周期和 API，单个已召唤伙伴的状态放 `Companion`，跟随与战斗是独立组件。新增模型后端、联动、命令或菜单应按职责进入对应包，保持 `LiuPets` 为薄入口。

## 运行时约束

- **线程**：所有 Bukkit 实体、物品、PDC、菜单和调度器修改都回到主线程。只有 `PetCatalog.read` 的 YAML 遍历读取放到异步，读取结果回主线程应用（见 `PetService.reloadConfig`）。生成宠物卡片等可能变慢的工作也要避免卡主线程。
- **战斗**：`CompanionCombat` 是事件驱动的，只处理实际发生的伤害事件，不扫描周围实体。`Combat.DEFAULTS` 是 `enabled=true, defend=true, damage=2, range=12, cooldown=30`；未写 `Combat` 节点也默认协战，只有显式 `Enabled: false` 才关闭。保持“主人/伙伴受击反击、主人攻击协助”的现有行为。主人自己的近战和其弹射物不能伤害自己的伙伴（在触发 `Damaged` 前取消），但怪物、环境和其他玩家的伤害仍要正常生效；不要用全宠物无敌来代替这项保护。
- **跟随**：`FollowKeeper` 约每 5 tick 重算路径，远离时加速，约 80 tick 没有进展时以粒子和音效传送到主人身边。待命、召回、骑乘、战斗结束等状态切换必须让它正确停下/恢复，避免与寻路争抢实体控制。
- **配置重载**：校验先异步读文件，通过后在主线程应用；目录为空或有错误时保留旧目录/旧宠物。只有对应定义实际改变或被删除时才收回该活跃伙伴。修改/新增资源默认配置不会自动覆盖正式服已有文件，交付时要写清迁移或手工调整步骤。
- **存储**：所有 PDC key 与读写都集中在 `PetDataStore`，Xp/亲密度/收藏/直接授权/改名/复活时间按宠物 ID 的 UUID 派生。为兼容旧数据，不要随意改已有前缀（如 `name_xp_`、`xp_`、`bond_`、`favorite_xp_`、`grant_xp_`、`respawn_xp_`）。数据在玩家 PDC 内，不跨服同步；改名显示名不应改宠物 ID。
- **可选联动**：先检查插件存在再注册/调用，失败要降级而不是抛到启动流程。ModelEngine 不可用时允许原版模型。CraftEngine 物品解析优先于原版 Material，失败回退不能导致菜单打不开。
- **外部 API**：`LiuPetsAPI` 与 `PetChangeEvent` 的公开包名是 `cn.liu.pets.api.*`，通过 ServicesManager 注册。新增 API 时同步更新 README 的“Bukkit 服务/事件”；不要无必要破坏已有签名。

## 界面与文案约定

- 右键自己的伙伴先触发 `Interact` 技能，再打开 `PetMenus.companion` 专属面板；图鉴、收藏、坐骑、详情、喂食、技能等入口保持可用，未拥有伙伴可在图鉴中预览但不能召唤或收藏。
- 使用 Adventure `Component` 构建物品名、Lore 和聊天中的本地化物品/技能名。不要向玩家显示 `SWEET_BERRIES` 之类原始配置键；原版名优先用可翻译名，CraftEngine 名优先用其物品名。通过 `PetMenu` 构建按钮时注意强制非斜体，避免默认斜体样式。
- 喂食按钮必须使用配置食物的真实图标；距离等数字用 `Text.number` 去掉多余的 `.0`。mcMMO 技能名通过 `LevelGate.skillName` 显示中文映射。
- 少数客户端模组会在工具提示底部额外绘制蓝色斜体 `Minecraft`。它不在服务端 ItemStack 的 tooltip 数据中，插件无法移除；不要为此继续堆 Lore 补丁或声称已屏蔽。
- 玩家反馈的行为回归优先：实服验证右键、聊天和 Lore 内容；客户端语言相关的可翻译文本需注意中文客户端环境。

## 配置与文档

- 默认宠物资源在 `src/main/resources/Pets/fox.yml`，运行时目录是服务端 `plugins/LiuPets/Pets`；首次目录不存在才保存默认狐狸。YAML 的数值/布尔不要加引号，未知 `Combat` 字段、重复 ID、非法范围等应报清晰中文错误并保留旧配置。
- 根命令 `/pets`（别名 `lpets`），玩家权限 `liupets.use` 默认开启，管理权限 `liupets.admin` 默认 op。配置项、命令、PlaceholderAPI 变量、API 行为变更时同步更新 `README.md`。
- 玩家文档、面向玩家的文案与提交信息用中文；代码注释可沿用现有的英文风格。日志/异常避免无上下文堆栈，玩家侧错误要能行动（保留旧配置、指出文件和原因）。

## 交付检查

1. `clean package` 通过，新逻辑有对应测试；没有验证过的行为不要写成已测。
2. 检查 `git diff` 与工作树，确认没有临时探针、`target/`、迁移产物或无关改动进入提交。
3. 行为/配置/API 变化已写入 README，文案与配置默认值一致。
4. 若发布：核对构建产物大小/SHA-256 与三台正式服一致，报告备份或回滚位置，并提醒维护窗口重启/重载。
