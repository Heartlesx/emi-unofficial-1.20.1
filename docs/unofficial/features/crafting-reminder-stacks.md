# 待制作提示的组数换算

## 做什么

制作模式下，侧栏里每个待制作步骤和材料的悬浮提示会在“还剩 X 个”下面多一行，把数量换算成“组”，方便判断还差多少格、要几个箱子。

## 怎么工作

- 一组按物品自身的堆叠上限计算：铁粉 64 个一组，雪球等 16 个一组；只能堆 1 个的物品不显示这一行。
- 剩余正好是整组时显示“还剩 N 组”；有余数时显示“还剩 N 组 M 个”。
- 剩余不足一整组时不显示新行，原来的“还剩 X 个”已经说明数量。
- 非物品（例如流体，`getItemStack()` 为空）不显示这一行。
- 原来的“还剩 X 个”“已获得 /Y”两行保持不变。

## 主要代码

- 提示的构建：[EmiFavorite.java](../../../xplat/src/main/java/dev/emi/emi/runtime/EmiFavorite.java) 的 `Synthetic.getTooltip`
- 文案：[zh_cn.json](../../../xplat/src/main/resources/assets/emi/lang/zh_cn.json)、[en_us.json](../../../xplat/src/main/resources/assets/emi/lang/en_us.json) 中的 `tooltip.emi.synfav.remaining_stacks` 和 `tooltip.emi.synfav.remaining_stacks_partial`

## 出问题先看

1. 先看剩余数量是否达到该物品的堆叠上限；不足一组本来就不显示。
2. 确认物品本身可堆叠（堆叠上限大于 1）；机器、工具不会出现组数行。
3. 如果中文没有生效，检查语言资源包是否覆盖了同名 key。玩家实例的 EMI 汉化包通常只覆盖旧 key，新 key 由本模组提供。

## 验证和限制

- Forge 1.20.1 `:forge:remapJar` 构建已通过（2026-12-01）。
- 用户已在 `Sky of Grind` 游戏内确认显示正常（2026-12-01）。
- 只改悬浮提示，不影响合成数量、材料统计和侧栏排序。
