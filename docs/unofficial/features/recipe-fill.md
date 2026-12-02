# 配方填充与流体填充

## 做什么

把 EMI 的“尽可能合成”填充（侧栏待制作节点 Shift+左键、配方右侧填充按钮按住 Shift）修到能稳定填进格雷机器，并在开关关闭时顺便把流体灌进机器。

同时，配方树和待制作提示会把“你携带的流体”算进已有材料，避免明明身上有水/产物却显示缺料。

## 怎么工作

### 物品填充

- 每个槽位的目标数量按“槽位上限 ÷ 单次消耗量”折算成批数。GT 组装机这类一次吃 8 个的配方，之前会算出每槽 256 个，超过槽位上限 64，服务端把整份材料退回背包，表现就是“点了完全没动静”。
- 单次消耗 1 个的普通配方行为不变；催化剂（不消耗的工具等）按 1 份放，不计入批数。
- 一次最多填到槽位放得下为止；目标批次更多时再点一次。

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

## 出问题先看

1. 先确认 EMI 配置里的“忽略流体材料”是关闭状态；默认是开启。
2. 流体填充只对格雷单方块机器（LDLib 界面）且界面打开时生效；别的工作台/机器不处理流体。
3. 联机没有流体效果时，确认服务端也装了同款 jar。
4. 确认流体在背包或快捷栏里；摆在世界的超级缸、箱子、AE 网络里的不算。
5. 机器 tank 里已有别的流体时不会灌，先清空或换机器。
6. 流体不够时只按能支持的批数填物品，不会把 tank 灌满。
7. 只在 Forge 1.20.1 验证过；Fabric/NeoForge 未验证。

## 验证和限制

- Forge 1.20.1 `:forge:remapJar` 构建已通过（2026-12-02）。
- 用户在 `Sky of Grind` 游戏内确认（2026-12-02）：
  - 组装机 32 批 × 每批 8 个可以正常填进机器，不再整份退回；
  - 搅拌机带流体的配方能从背包里的超级缸物品/流体单元抽水灌进机器输入 tank；
  - 配方树能识别携带的液态混凝土和水，不再误报缺料。
- 一次最多按机器 tank 剩余容量和背包流体量填，不会抽空所有容器。
- GT 机器的输入 tank 是通过 LDlib 控件树反射读取的；GT 大版本更新导致控件结构变化时会退回“只填物品”，不会崩溃。
- “已获得 / 还剩”只在客户端可见的库存范围内计算；联机时看不到别人或别的容器里的流体。
