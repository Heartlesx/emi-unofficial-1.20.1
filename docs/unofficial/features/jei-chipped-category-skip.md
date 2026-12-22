# 跳过 Chipped 的 JEI 分类

## 现象

- 进存档重载时日志刷 `Exception thrown adding adding JEI recipe`（`Sky of Grind` 一次重载 6536 条），堆栈是 `earth.terrarium.chipped.common.compat.jei.ChippedRecipeCategory.setRecipe` → `mezz.jei.api.gui.builder.IRecipeSlotBuilder.setPosition` → `JemiRecipeSlotBuilder`。
- EMI 里 Chipped 的 7 个分类（植物学家工作台、吹玻璃、木工台、织布台、石匠台、炼金台、修补台）页面是空的，一条配方都没有。

## 原因

Chipped 的 7 个 JEI 分类（`chipped:botanist_workbench`、`chipped:glassblower`、`chipped:carpenters_table`、`chipped:loom_table`、`chipped:mason_table`、`chipped:alchemy_bench`、`chipped:tinkering_table`）都用同一个 `ChippedRecipeCategory`：

- 输入槽用 JEI 15.75 新增的 6 参 `setPosition(int, int, int, int, HorizontalAlignment, VerticalAlignment)`，`JemiRecipeSlotBuilder` 没实现 → `AbstractMethodError`；
- 输出槽不带坐标，靠 `createRecipeExtras` 里的 `addScrollGridWidget(slots, 7, 5)` 排版，而 Jemi 侧的 `JemiScrollGridWidget` 是空壳（只有旧版 2 参 `setPosition`，`getSlotUnderMouse` 直接返回空）；
- 另外 EMI 传给 JEI 的槽位视图是 `null`（`JemiRecipe.addWidgets` 里 `new JemiRecipeExtrasBuilder(null)`），Chipped 取槽位会空指针。

所以只补 6 参 `setPosition` 不够：报错会换一条继续刷，输出槽仍然会全部叠在左上角。

## 处理方式

`xplat/src/main/java/dev/emi/emi/jemi/JemiPlugin.java` 的 `register` 在遍历 JEI 分类时，跳过 uid 命名空间为 `chipped` 的分类，并打印一行 `[JEMI] Skipping recipe category ...`。

影响范围：

- EMI 里不再出现 Chipped 的 7 个分类（原本就是空的），重载日志不再刷那 6536 条。
- JEI 里 Chipped 的配方照常显示，不受影响。
- Chipped 物品在 EMI 里按 U / R 查不到配方——和改动前一样，改动前配方也没导入成功。
- 按命名空间跳过：以后 Chipped 新增的 JEI 分类也会被跳过。

## 排错

1. 日志又出现 `Exception thrown adding adding JEI recipe` 且调用方是 Chipped：确认实例里装的 EMI JAR 包含本次改动。
2. 想让 Chipped 真正显示出来：需要给 Jemi 补 6 参 `setPosition`、实现滚动网格（排版、裁剪、滚轮分发），并把真实的槽位视图传给 `JemiRecipeExtrasBuilder`。属于大改，改前先评估回归风险。

## 验证记录

- 已在 `Sky of Grind` 游戏内确认正常（2026-12-22）：`Exception thrown adding adding JEI recipe` 由 6536 条降到 0，7 个 Chipped 分类各跳过 1 次，JEI 里 Chipped 配方照常显示。
- `:forge:remapJar` 构建通过（2026-12-22）。
