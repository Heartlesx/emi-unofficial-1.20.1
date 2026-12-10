# 配方填充与流体填充

## 做什么

把 EMI 的“尽可能合成”填充（侧栏待制作节点 Shift+左键、配方右侧填充按钮按住 Shift）修到能稳定填进格雷机器，并在开关关闭时顺便把流体灌进机器。

同时，配方树和待制作提示会把“你携带的流体”算进已有材料，避免明明身上有水/产物却显示缺料。

## 怎么工作

### 物品填充

- 每个槽位的目标数量按“槽位上限 ÷ 单次消耗量”折算成批数。GT 组装机这类一次吃 8 个的配方，之前会算出每槽 256 个，超过槽位上限 64，服务端把整份材料退回背包，表现就是“点了完全没动静”。
- 单次消耗 1 个的普通配方行为不变；催化剂（不消耗的工具等）按 1 份放，不计入批数。
- 带流体输入的配方（例如电路组装机 6 物品 + 72mB 焊锡）：发给服务端的物品清单会裁掉流体占位项，和机器的物品输入槽对齐。之前清单比槽位多一项，服务端校验不过会整段跳过，表现就是“只灌流体、物品一个都不进”。
- 一次最多填到槽位放得下为止；目标批次更多时再点一次。

### 填充按钮显示条件

配方页上的填充按钮只在该配方能被**当前打开的界面**填充时才显示（`EmiRecipeFiller.isSupportedOnCurrentScreen`）。例如在 AE 合成终端里打开组装机/搅拌机/压模机配方时不会再显示按钮（之前显示的是灰的「不适用」，点了也没反应），终端里只显示原版合成配方；在 GT 机器界面里打开 GT 配方仍正常显示。没有打开任何容器界面时退回原来的全局判断。

这样做是为了避免“对着明明需要在组装机里做的物品，在合成终端里尝试填充”的误解：AE 合成终端没有非合成配方的处理器，填充能力只属于对应机器界面。

### 不会自动换成别的配方

合成侧栏的待制作提示/收藏条目如果绑定了具体配方（例如配方树里给目标选的是组装机配方），而这个配方在当前界面填不了，现在**直接不填**，不会再退回“默认优选配方”去填同物品的另一个配方。

之前的行为是：选中的组装机配方在 AE 合成终端里失败后，兜底逻辑会用同一物品的工作台配方再试一次，结果就是“我明明选了组装机，合成格却按工作台配方填好了”。现在填不了就什么都不做；只有在条目本身没有绑定配方时，才会按默认优选配方填充。

### 流体填充

开关是 EMI 配置里的 `ui.ignore-fluid-ingredients`（默认 `true`，即只填物品）。

关闭忽略后：

1. 客户端先算可用流体：机器输入 tank 里已有的 + 背包/快捷栏里流体容器能提供的，按 tank 剩余容量截断。
2. 本次填的批数取“物品够几批”和“流体够几批”里较小的那个；流体完全为 0 时仍然填物品，只是不灌流体。
3. 物品填完后，客户端通过私有通道 `emiunofficial:fluid` 请求服务端灌流体；服务端从背包容器抽流体写进当前打开机器的输入 tank，空容器（空桶、空单元）放回背包。
4. tank 里已经有同种流体时只补差额；tank 里是别的流体时不灌，避免混液。

流体来源只认 Forge 的流体容器能力，所以原版铁桶、GT 流体单元、GT 各种材质的桶、带流体的超级缸物品都能用。**不读摆在世界里的超级缸方块**，也不读箱子、AE 等别处的容器。

### 联机

- 单机直接可用。
- 联机时服务端也要装同款 jar：客户端登录时服务端会发一个能力包，收到后才启用流体填充；服务端没装时自动退回“只填物品”，不会报错或掉线。

### 配方树识别流体

`EmiPlayerInventory` 现在会把两类流体算进库存：

- 背包/快捷栏里流体容器装的流体；
- 当前打开机器的输入 tank 里的流体（这样填充把水从桶里搬进机器后，配方树不会反过来又说缺水）。

这些量参与配方树的“已获得 / 还剩”和材料清单计算。流体 NBT 比较时，空标签和 `null` 视为同一标签（超级缸物品读出来的标签格式和桶可能不同）。

### 合成站

合成站（`craftingstation:crafting_station`）没有原生处理器时，EMI 会走兜底逻辑、再被 JEI 桥接（Jemi）接管。JEI 在要求“完整套数”时取配方各槽的最小堆叠上限，工具的上限是 1，于是所有格子都被限成 1，带锉刀/锤子的配方 shift 填充只填一份。

现在给该菜单注册了 EMI 原生 `StandardRecipeHandler`，走 EMI 自己的算法（工具按催化剂处理），shift 能填到最大批次。没装合成站时查表为 null，直接跳过。

## 主要代码

- 填充规划、批量折算、流体判定：[EmiRecipeFiller.java](../../../xplat/src/main/java/dev/emi/emi/registry/EmiRecipeFiller.java) 的 `getStacks`、`getBatches`、`isFluidIngredient`
- 填充完成后触发流体：[StandardRecipeHandler.java](../../../xplat/src/main/java/dev/emi/emi/api/recipe/handler/StandardRecipeHandler.java) 的 `craft`
- 库存（含流体）：[EmiPlayerInventory.java](../../../xplat/src/main/java/dev/emi/emi/api/recipe/EmiPlayerInventory.java)
- 平台钩子：[EmiFluidFiller.java](../../../xplat/src/main/java/dev/emi/emi/platform/EmiFluidFiller.java)
- 客户端可用量与发包：[ForgeFluidFiller.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/ForgeFluidFiller.java)
- 服务端灌 tank：[FluidFillServer.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/FluidFillServer.java)
- 读取 GT 机器输入 tank（反射，无编译依赖）：[GtTankAccess.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/GtTankAccess.java)
- 私有网络通道：[EmiFluidNetworking.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/EmiFluidNetworking.java)
- 开关字段：[EmiConfig.java](../../../xplat/src/main/java/dev/emi/emi/config/EmiConfig.java) 的 `ui.ignore-fluid-ingredients`
- 合成站处理器：[CraftingStationRecipeHandler.java](../../../xplat/src/main/java/dev/emi/emi/handler/CraftingStationRecipeHandler.java)，在 [VanillaPlugin.java](../../../xplat/src/main/java/dev/emi/emi/VanillaPlugin.java) 的 `register` 里按菜单 id 注册
- 填充按钮只在当前界面能执行的配方上显示：[EmiRecipeFiller.java](../../../xplat/src/main/java/dev/emi/emi/registry/EmiRecipeFiller.java) 的 `isSupportedOnCurrentScreen`，由 [RecipeDisplay.java](../../../xplat/src/main/java/dev/emi/emi/screen/RecipeDisplay.java) 构造按钮时调用
- 不自动改填别的配方：[EmiScreenManager.java](../../../xplat/src/main/java/dev/emi/emi/screen/EmiScreenManager.java) 的 `stackInteraction`，条目自带配方时不再走“默认优选配方”兜底
- 待制作提示的随身/网络口径：[EmiFavorites.java](../../../xplat/src/main/java/dev/emi/emi/runtime/EmiFavorites.java) 的 `addSyntheticRecipe`、[EmiFavorite.java](../../../xplat/src/main/java/dev/emi/emi/runtime/EmiFavorite.java) 的 `Synthetic.networkCovered`、[EmiPlayerInventory.java](../../../xplat/src/main/java/dev/emi/emi/api/recipe/EmiPlayerInventory.java) 的 `canCraftCarried` / `carriedOnly`

## 出问题先看

1. 先确认 EMI 配置里的“忽略流体材料”是关闭状态；默认是开启。
2. 流体填充只对格雷单方块机器（LDLib 界面）且界面打开时生效；别的工作台/机器不处理流体。
3. 联机没有流体效果时，确认服务端也装了同款 jar。
4. 确认流体在背包或快捷栏里；摆在世界的超级缸、箱子、AE 网络里的不算。
5. 机器 tank 里已有别的流体时不会灌，先清空或换机器。
6. 流体不够时只按能支持的批数填物品，不会把 tank 灌满。
7. 只在 Forge 1.20.1 验证过；Fabric/NeoForge 未验证。
8. 组装机/搅拌机/压模机这类机器配方在 AE 合成终端里**没有填充按钮**是预期行为，要站在对应机器界面里填充。
9. 配方树和待制作提示的缺料数只按随身计算；橙色表示缺口可由当前 AE 网络补足，红色表示网络也不够（详见 [AE 终端网络库存](ae-terminal-network-stock.md)）。

## 验证和限制

- Forge 1.20.1 `:forge:remapJar` 构建已通过（2026-12-02）。
- 填充按钮显示条件和“不替换配方”行为已在 `Sky of Grind` 游戏内确认正常（2026-12-10）。
- 用户在 `Sky of Grind` 游戏内确认（2026-12-02）：
  - 组装机 32 批 × 每批 8 个可以正常填进机器，不再整份退回；
  - 搅拌机带流体的配方能从背包里的超级缸物品/流体单元抽水灌进机器输入 tank；
  - 配方树能识别携带的液态混凝土和水，不再误报缺料。
- 一次最多按机器 tank 剩余容量和背包流体量填，不会抽空所有容器。
- GT 机器的输入 tank 是通过 LDlib 控件树反射读取的；GT 大版本更新导致控件结构变化时会退回“只填物品”，不会崩溃。
- “已获得 / 还剩”只在客户端可见的库存范围内计算；联机时看不到别人或别的容器里的流体。
