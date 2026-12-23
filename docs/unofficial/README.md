# EMI 非官方改动

这里记录目前核实到的本项目非官方改动，方便查功能位置和处理问题。当前仓库分支为 `main`（远端 `Heartlesx/emi-unofficial-1.20.1`）；本页只列本项目确认过的改动，不是与上游的完整差异清单。

## 项目范围

- 当前交付和验证目标：Minecraft 1.20.1 Forge。
- 配方树和选择界面代码位于共用的 `xplat` 源集；这不代表 Fabric 也经过本项目验证或支持。
- 修改功能时，请在同一次改动中更新对应说明和本页索引。
- `交接文档存放/` 是本地工作笔记，已在 `.gitignore` 中排除，不提交到仓库。

## 功能索引

| 功能 | 说明 | 出问题先看 |
| --- | --- | --- |
| Forge 启动崩溃修复 | [启动崩溃修复](features/startup-crash-fix.md) | 搜索 `MixinTargetAlreadyLoadedException`、`GlobalMixin` |
| 多配方树、收起记忆和重置 | [多配方树](features/multiple-recipe-trees.md) | 检查实例目录的 `emi.json` 和 `recipe_trees` |
| 多目标配方树（最多 5 个目标） | [多配方树](features/multiple-recipe-trees.md) | 检查 `emi.json` 的 `goals` 数组和当前树的目标数量 |
| 删除配方树确认框 | [多配方树](features/multiple-recipe-trees.md) | 确认框使用 EMI 九宫格面板，「彻底删除」为危险红文字 |
| 配方树选择列表 | [选择界面](features/recipe-tree-selector-ui.md) | 查看树列表是否出现、按钮状态和点击行为 |
| 待制作提示按组换算 | [组数提示](features/crafting-reminder-stacks.md) | 查看剩余数量是否达到物品堆叠上限，以及物品是否可堆叠 |
| 配方树总耗材与节点的组数提示 | [总耗材多出提示](features/recipe-tree-excess.md) | 确认身上数量大于总需求、节点数量达到一组，以及当前树的目标数量 |
| 配方填充与流体填充 | [配方填充](features/recipe-fill.md) | 先看配置开关“忽略流体材料”、是否打开了机器界面、流体是否在背包容器里 |
| 填充按钮显示与配方不替换 | [配方填充](features/recipe-fill.md) | 机器配方在合成终端里不显示填充按钮；选中的配方填不了时不会自动改填别的配方 |
| 精妙背包内容识别与填充 | [精妙背包](features/backpack-contents.md) | 确认背包在随身位置、精妙背包本体服务端也装了、等待一次 2 秒刷新 |
| 配方树 goal 字段兼容 | [goal 兼容](features/bom-goal-field-compat.md) | 打开配方树崩溃、日志出现 `NoSuchFieldError: goal` 时先看这里 |
| AE2 合成计划/合成状态界面的 EMI 支持 | [AE2 合成界面](features/ae2-crafting-plan.md) | 确认界面是 `CraftConfirmScreen` 或 `CraftingStatusScreen`，看日志里是否有 AE2 集成不可用的警告 |
| AE 终端网络库存提示 | [AE 终端网络库存](features/ae-terminal-network-stock.md) | 总耗材橙色=随身不够但网络可补，红色=网络也不够；待制作提示的绿色只代表随身材料够 |
| 跳过 JEI 标签信息分类 | [JEI 标签分类](features/jei-tag-category-skip.md) | 按 U 出现「方块标签/物品标签」、标签页物品堆叠或掉帧时看这里 |
| 跳过 Chipped 的 JEI 分类 | [Chipped 分类](features/jei-chipped-category-skip.md) | 日志刷 `Exception thrown adding adding JEI recipe`、EMI 里 Chipped 分类是空页面时看这里 |
| 搜索改为串行 | [搜索串行](features/search-serialization.md) | 搜索时日志刷 `Error when attempting to search`、搜索结果不刷新时看这里 |
| 封包编码器填不了终焉等工作台配方 | [分类 id 别名](features/avaritia-category-id-alias.md) | 封包配方编码器选终焉/终末/炼狱/幽匿后填充按钮是灰的时看这里 |
| 构建、版本线与 JAR 命名 | [构建说明](build-and-release.md) | 检查 JDK 17、Gradle 任务、产物文件名和 `gradle.properties` 的 `mod_version` |

## 使用指南

- [在 ATM9 Expert 里手动安装 EMI 并与 JEI 共存](atm9e-emi-guide.md)：关闭 JEI/neiaddon 覆盖层、开启 EMI 作弊取物、解决 A 键收藏冲突。

## 排错顺序

1. 先确认启动器运行的实例目录，以及其中实际加载的 EMI JAR。
2. 根据错误日志中的关键词打开上表对应说明。
3. 按说明中的文件位置检查配置和代码。
4. 用 Forge 1.20.1 构建验证；需要游戏内确认的行为，记录实例、操作步骤和结果。

## 当前验证记录

- Forge `:forge:remapJar` 构建已通过（2026-12-01，2026-12-02）。
- `GlobalMixin` 启动崩溃修复已由用户在 `Sky of Grind` 整合包确认正常。
- 多目标配方树、加入当前树按钮、单栏移除、目标置顶与蓝色星标已在 `Sky of Grind` 游戏内确认正常（2026-12-01）。
- 待制作提示的“还剩 N 组”已在 `Sky of Grind` 游戏内确认正常（2026-12-01）。
- 配方填充修复（单槽数量超过上限导致整份退回）已在 `Sky of Grind` 游戏内确认正常（2026-12-02）。
- 流体自动填充（背包容器 → 机器输入 tank）和配方树流体库存识别已在 `Sky of Grind` 游戏内确认正常（2026-12-02）。
- 精妙背包内容识别（背包界面关闭时也能识别物品和流体）与从背包直接自动填充已在 `Sky of Grind` 游戏内确认正常（2026-12-03）。
- 总耗材多出提示、目标行/节点的组数换算已在 `Sky of Grind` 游戏内确认正常（2026-12-06）。
- 删除配方树确认框改为 EMI 九宫格面板、「彻底删除」使用危险红文字，已在 `Sky of Grind` 游戏内确认正常（2026-12-06）。
- 版本线切换为独立语义化版本 `2.0.0`，JAR 更名为 `emi-unofficial-2.0.0-1.20.1-forge.jar`，构建已通过（2026-12-05）。
- 在 ATM9 Expert 中手动安装 EMI 并与 JEI 共存（关闭 JEI/neiaddon 覆盖层、EMI 作弊取物、A 键收藏）已由用户实机确认正常（2026-12-06）。
- AE2 终端网络库存提示（总耗材橙色=随身不够但网络可补、红色=都不够；待制作提示只按随身判断，缺口可由网络补足时显示橙色提示）已在 `Sky of Grind` 游戏内确认正常（2026-12-10）。
- 填充按钮只在当前界面能执行的配方上显示（组装机等机器配方在合成终端里不再出现按钮）、侧栏待制作提示不再自动改填其它配方，已在 `Sky of Grind` 游戏内确认正常（2026-12-10）。
- `:forge:remapJar` 构建通过（2026-12-10）。
- 跳过 JEI 标签信息分类（方块/物品/流体标签不再导入 EMI，修复标签页物品堆叠与掉帧）已在 `Sky of Grind` 游戏内确认正常，`:forge:remapJar` 构建通过（2026-12-11）。
- 搜索改为串行、跳过 Chipped 的 JEI 分类已在 `Sky of Grind` 游戏内确认正常（搜索速度与改动前一致，两类报错在日志里归零），`:forge:remapJar` 构建通过（2026-12-22）。
- 封包配方编码器填不了终焉等工作台配方的问题已修复（Re-Avaritia 的 EMI 分类 id 与 PackagedAvaritia 只认的 JEI 分类 id 不一致），已在 `Sky of Grind` 游戏内确认正常，`:forge:remapJar` 构建通过（2026-12-23）。
- 单目标树沿用原有行为；旧 `emi.json` 的读取兼容以实际加载结果为准。
- 当前 JAR 文件名为 `emi-unofficial-2.1.2-1.20.1-forge.jar`；内部模组版本文本为 `2.1.2+1.20.1+forge`，基于上游 EMI 1.1.24。
- 仓库分支为 `main`，最新提交以 `git log` 为准。
