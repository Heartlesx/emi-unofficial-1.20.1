# 跳过 JEI 标签信息分类

## 现象

在 EMI 里对方块（例如花岗岩）按 U 查询用途时，会出现「方块标签」和「物品标签」两个分类（分类 id 为 `minecraft:tag_recipes/block` / `minecraft:tag_recipes/item`）：

- 配方页只有一个压在左上角的物品，其余区域是空的大框，看起来像「很多其他物品跌在了这个方块上」；
- 大标签页（如 `minecraft:mineable/pickaxe` 8496 项、`cucumber:mineable/paxel` 11463 项）帧数会掉到 30 以下；
- 重载日志出现大量 `Exception adding JEMI extras`。

## 原因

- 这两个分类是 JEI 的 tag 信息配方，不是 EMI 原生分类，由内置的 Jemi 桥接导入。
- 一个 tag 信息配方的内容是该 tag 的全部成员，每个成员一个槽位，全部 `addSlot(0,0)`；正常由 `createRecipeExtras` 里的 JEI 滚动网格排版。
- 本项目 Jemi 编译时用的是 JEI 15.20（`gradle.properties` 的 `jei_version`），运行时是 JEI 15.75。`JemiTextWidget` 没有实现 15.75 新增的 `ITextWidget.setPosition`，`createRecipeExtras` 抛 `AbstractMethodError`，滚动网格没建起来，所有槽位留在 (0,0)。
- 于是每个 tag 成员都是一个坐标相同的槽位控件，每帧全部渲染并参与 tooltip 命中；小 tag 看不出来，几千项的大 tag 就直接把帧数拖垮。

## 处理方式

`xplat/src/main/java/dev/emi/emi/jemi/JemiPlugin.java` 的 `register` 在遍历 JEI 分类时，跳过 `RecipeType` 的 uid 路径以 `tag_recipes/` 开头的分类（方块/物品/流体三种标签信息），并打印一行 `[JEMI] Skipping recipe category ...`。

影响范围：

- EMI 不再出现「方块标签」「物品标签」分类，对应的物品堆叠、空框和掉帧一起消失。
- 物品标签、流体标签仍可通过 EMI 原生「标签」（`emi:tag`）分类查看。
- 方块标签在 EMI 里没有可浏览入口（EMI 原生标签只注册了物品和流体适配器）。

## 已知限制：Chipped 配方缺失

JEI 15.75 的 `IRecipeSlotBuilder` 新增了 6 参 `setPosition`，`JemiRecipeSlotBuilder` 没有实现。Chipped 的 `ChippedRecipeCategory.setRecipe` 调用了该方法，因此其 512 个配方在 EMI 加载时抛 `AbstractMethodError` 被丢弃，EMI 里看不到 Chipped 分类。

日志关键词：`Exception thrown adding adding JEI recipe`、`JemiRecipeSlotBuilder does not define`。

只补这个 6 参方法还不能恢复 Chipped：它的输出槽位同样依赖 JEI 滚动网格（`addScrollGridWidget(outputs, 7, 5)`），Jemi 侧同样没有实现，恢复后输出仍会全部叠在左上角。要完整恢复需要给 Jemi 实现滚动网格排版、裁剪和滚轮分发。

## 排错

1. 又出现「方块标签」「物品标签」或标签页掉帧：确认实例里装的 EMI JAR 包含本次改动，并检查 `JemiPlugin` 的 `tag_recipes/` 跳过逻辑。
2. 需要方块标签浏览：可给 EMI 注册方块注册表适配器，让方块标签进入原生「标签」分类；代价是重载时要多解析约 800 个方块标签（含数千项的大标签），重载耗时和内存会上升，改前先实测。
3. Chipped 缺失按上节处理，和标签分类跳过是两件事。

## 验证记录

- 跳过 JEI 标签信息分类后，花岗岩按 U 只剩 EMI 原生「标签」，方块标签/物品标签分类与对应掉帧消失，`Exception adding JEMI extras` 不再出现，已在 `Sky of Grind` 游戏内确认正常（2026-12-11）。
