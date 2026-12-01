# EMI 非官方改动

这里记录目前核实到的本项目非官方改动，方便查功能位置和处理问题。它不是与上游完整比较后的差异清单：当前工作目录没有 Git 历史，无法证明已包含所有历史改动。

## 项目范围

- 当前交付和验证目标：Minecraft 1.20.1 Forge。
- 配方树和选择界面代码位于共用的 `xplat` 源集；这不代表 Fabric 也经过本项目验证或支持。
- 修改功能时，请在同一次改动中更新对应说明和本页索引。

## 功能索引

| 功能 | 说明 | 出问题先看 |
| --- | --- | --- |
| Forge 启动崩溃修复 | [启动崩溃修复](features/startup-crash-fix.md) | 搜索 `MixinTargetAlreadyLoadedException`、`GlobalMixin` |
| 多配方树、收起记忆和重置 | [多配方树](features/multiple-recipe-trees.md) | 检查实例目录的 `emi.json` 和 `recipe_trees` |
| 配方树选择列表 | [选择界面](features/recipe-tree-selector-ui.md) | 查看树列表是否出现、按钮状态和点击行为 |
| 构建及 JAR 命名 | [构建说明](build-and-release.md) | 检查 JDK 17、Gradle 任务和产物文件名 |

## 排错顺序

1. 先确认启动器运行的实例目录，以及其中实际加载的 EMI JAR。
2. 根据错误日志中的关键词打开上表对应说明。
3. 按说明中的文件位置检查配置和代码。
4. 用 Forge 1.20.1 构建验证；需要游戏内确认的行为，记录实例、操作步骤和结果。

## 当前验证记录

- Forge `:forge:remapJar` 构建已通过。
- `GlobalMixin` 启动崩溃修复已由用户在 `Sky of Grind` 整合包确认正常。
- 用户反馈多配方树功能未发现问题；本文没有独立重跑完整游戏验收。
- 当前 JAR 文件名为 `emi-1.1.24-1.20.1-forge-unofficial.jar`；内部模组版本仍是 `1.1.24+1.20.1+forge`。
