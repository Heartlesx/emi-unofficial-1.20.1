# 封包编码器里填不了终焉/终极工作台配方（分类 id 别名）

## 现象

在 PackagedAuto 的封包配方编码器界面里选了「终焉」「终末」「炼狱」「幽匿」任一类型后，在 EMI 里打开对应工作台（终极工作台等，分类 id 形如 `avaritia:extreme_crafting_table`）的配方，填充按钮是灰的，无法把配方填进编码器网格；日志里没有报错。朋友用的是 JEI，可以正常填写。

## 原因

- Re-Avaritia 的 JEI 插件和 EMI 插件给四个工作台分类起了不同的 id：

  | 工作台 | EMI 分类 id | JEI 分类 id |
  | --- | --- | --- |
  | 终末工作台 | `avaritia:end_crafting_table` | `avaritia:end_craft` |
  | 炼狱工作台 | `avaritia:nether_crafting_table` | `avaritia:nether_craft` |
  | 幽匿工作台 | `avaritia:sculk_crafting_table` | `avaritia:sculk_craft` |
  | 终焉工作台 | `avaritia:extreme_crafting_table` | `avaritia:extreme_craft` |

- PackagedAvaritia 的四种封包配方类型（终末/炼狱/幽匿/终焉）的 `getEMICategories()` 直接用了 `getJEICategories()`（即上表的 JEI id），没有为 EMI 的 id 做适配。
- PackagedAuto 的 `EncoderRecipeHandler.canCraft` 第一步就检查 `recipeType.getEMICategories().contains(recipe.getCategory().getId())`；EMI 的 id 不在列表里，直接返回 false，填充按钮变灰。
- 同样地，`EncoderRecipeHandler.craft` 也会因此无法触发。JEI 那边直接注册的是 JEI 分类，id 对得上，所以能填。
- PackagedAuto 原生类型（如 `minecraft:crafting`）在 EMI 里的分类 id 和 JEI 一致，不受影响。

## 处理方式

`xplat/src/main/java/dev/emi/emi/registry/EmiRecipeFiller.java`：

- 新增 `HANDLER_CATEGORY_ALIASES`：把上表四个 EMI 分类 id 映射到对应的 JEI 分类 id；
- 新增 `forHandler(EmiRecipe)`：遇到这些分类时返回一个 `HandlerRecipe` 包装（`getCategory()` 换成带别名 id 的分类，其余全部委托原配方，`getBackingRecipe()` 也委托，保证按 id 查配方不受影响）；
- 在所有调用配方处理器（`EmiRecipeHandler` 的 `supportsRecipe` / `canCraft` / `craft` / `render` / `getTooltip`）的位置改为传入包装后的配方：`EmiRecipeFiller` 自己的几个方法、`RecipeFillButtonWidget`、`EmiPlayerInventory.getPredicate`、`EmiUtil.getPreferredRecipe`、`EmiRenderHelper`、`RecipeScreen`。

影响范围：

- 只改「跟配方处理器打交道时」看到的分类 id；EMI 界面里显示的四个分类、名称、图标、翻译键都不变（翻译键仍是 `emi.category.avaritia.extreme_crafting_table` 这些）。
- 封包编码器里四种类型都能用 EMI 的填充按钮/侧栏填充填配方，和 JEI 的体验一致。
- 别的模组不受影响：只有这四个 avaritia 分类 id 有别名，其它配方原样传给处理器。

## 排错

1. 封包编码器里填充按钮仍然灰：确认实例里装的 EMI JAR 包含本次改动，再确认当天的分类 id 是不是又和 Re-Avaritia 新版本不一致（对照上表检查 `EmiRecipeFiller.HANDLER_CATEGORY_ALIASES`）。
2. 其他模组的配方处理器行为异常：先确认 `forHandler` 是否把不该包装的配方也包装了（只有上表四个 id 会进）。
3. Re-Avaritia 以后改 id 的话，别名表要同步更新。

## 验证记录

- 已在 `Sky of Grind` 游戏内确认正常（2026-12-23）：封包配方编码器选「终焉」，打开终极工作台配方，填充按钮可点，配方能填进网格。
- `:forge:remapJar` 构建通过（2026-12-22）。
