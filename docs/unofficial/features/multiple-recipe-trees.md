# 多配方树和记忆

## 做什么

配方树可以同时保存多份。打开某个目标物品时会恢复已有计划；这样从提取机切换去做卷板机，再切回来时，不用重新选择整棵树的配方。

## 怎么工作

- 当前列表最多显示 10 棵，最近打开的排前面。满 10 棵后会提示先收起一棵。
- 点列表里的 `X` 会收起配方树并保留全部记忆；收起的树数量不限，重新打开同一物品时自动恢复。
- 目标按物品及其 NBT 变体区分；多输出配方使用实际点选的输出作为目标。
- 每棵树保存分支配方、目标数量、批次数、制作模式、节点折叠状态、画布位置和缩放，以及上次活动树。
- 保存位置是当前游戏实例工作目录下的 `emi.json`，不是每个世界各存一份；重开游戏时恢复上次选中的树，但不自动打开树界面。
- `Ctrl+C` 只清空当前画布，不删除计划。
- EMI 设置中的“彻底删除当前配方树”快捷键默认为 `Ctrl+Shift+Backspace`。按下后需在 EMI 风格确认框确认；确认会清除当前物品的自选配方和设置，再按默认配方重建。取消或按 `Escape` 不改动配方树。
- 当前库存里的材料和制作进度会重新计算，不把旧背包进度写进存档。
- 制作模式由玩家切换；即使目标已在背包、没有待制作配方步骤，模式也会保持开启，并继续显示尚缺材料。材料全部齐备时，模式仍保持开启，进度显示为完成。
- 配方更新后若某个已选配方 ID 找不到，会保留该 ID 记录，并用当前默认配方显示该分支；计划不会因此被删除。

## 主要代码

- 计划集合、上限、加载/保存、目标查找和缺失配方回退：[BoM.java](../../../xplat/src/main/java/dev/emi/emi/bom/BoM.java)
- 每棵树的选择、视图和折叠数据：[MaterialTree.java](../../../xplat/src/main/java/dev/emi/emi/bom/MaterialTree.java)、[MaterialNode.java](../../../xplat/src/main/java/dev/emi/emi/bom/MaterialNode.java)
- `emi.json` 的 `recipe_trees` 字段：[EmiPersistentData.java](../../../xplat/src/main/java/dev/emi/emi/runtime/EmiPersistentData.java)
- 列表、切换、收起、确认删除和 `Ctrl+C`：[BoMScreen.java](../../../xplat/src/main/java/dev/emi/emi/screen/BoMScreen.java)
- 制作模式的剩余配方和材料清单刷新：[EmiFavorites.java](../../../xplat/src/main/java/dev/emi/emi/runtime/EmiFavorites.java)

## 出问题先看

1. 确认启动器的游戏目录就是正在检查的实例；`emi.json` 跟随实例工作目录。
2. 检查 `emi.json` 是否包含 `recipe_trees`，并确认目标物品序列化数据与打开的物品变体一致。
3. 若树存在但配方变回默认值，确认被保存的 recipe ID 当前仍存在；查看对应计划中的 `resolutions`。
4. 若出现上限提示，先从树列表收起一棵；收起的计划仍保存在 `recipe_trees.archived`。
5. 若材料进度看起来不同，先确认当前背包；进度是实时重算的。
6. 若切到制作模式后又变回查看，检查 `EmiFavorites.updateSynthetic` 是否在没有待制作配方时改写了模式；刷新清单不应替玩家切换模式。
7. 若某棵树没有恢复，确认物品及 NBT 与原来一致，并检查 `recipe_trees.archived` 是否有对应目标。

## 验证和限制

- Forge 1.20.1 `:forge:remapJar` 构建已通过。确认框独立绘制背景，不调用配方树界面的完整渲染，避免悬浮提示触发外部配方填充器；收起恢复、数量上限和确认框操作仍需在游戏内验证。
- 这份代码放在共用 `xplat` 源集，但本项目的交付验证目标是 Forge 1.20.1。
- 旧版 `emi.json` 中的 `recipe_trees.trees` 会继续作为当前列表读取；新增的 `archived` 字段缺失时按没有收起树处理。
