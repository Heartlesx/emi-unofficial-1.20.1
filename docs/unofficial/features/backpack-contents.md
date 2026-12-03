# 精妙背包内容识别与填充

## 做什么

- 不打开精妙背包界面，EMI 也能把里面装的物品算进可用材料：配方树的“已获得/还剩”、待制作提示、配方界面的材料可用性、填充按钮状态都会反映出来。
- 自动填充时，即使材料只在背包里，也能直接抽出来放进合成格/机器输入槽。
- 背包里的流体容器（桶、GT 流体单元等）也算流体来源，参与流体填充。

## 范围

- 只认精妙背包（`sophisticatedbackpacks` 命名空间），不读潜影盒、GT 工具箱等其它容器物品。
- 读所有随身位置：主背包、快捷栏、副手、盔甲槽、Curios 背饰槽。
- 不读摆在世界上或箱子里的背包，也不读背包里的背包。

## 怎么工作

### 为什么需要服务端参与

精妙背包 3.x 把背包内容存在世界存档的 `BackpackStorage` 里，按每个背包的 UUID 索引，**不在物品 NBT 里**。客户端只有在收到 `BackpackContentsMessage` 之后才有内容缓存，而这条链路平时只在“Shift 查看内容”的 tooltip 里触发。

所以客户端会复用精妙背包自己的请求包 `RequestBackpackInventoryContentsMessage`，对每个随身背包最多每 2 秒请求一次；精妙背包回包后会刷新它自己的客户端缓存，我们再用背包的物品能力（`ForgeCapabilities.ITEM_HANDLER`）读内容。不新增网络包，也不需要改动精妙背包。

### 识别

`EmiPlayerInventory` 在原有槽位和流体之外，额外把 `EmiBackpackReader.contents(player)` 返回的物品加进库存。背包内容按 250ms 缓存，避免侧栏和配方界面每帧重复解析。

打开背包界面时，背包的存储槽本身就是当前界面的槽位（精妙背包给这个菜单注册了 EMI 配方处理器），此时会跳过读取背包内容，避免重复计数。

### 填充

- 客户端规划（`EmiRecipeFiller.getStacks`）在槽位之外把背包内容按物品和数量补进候选；只在服务端装了本 jar（EMI 的 ping 有回应）时这样做。
- 服务端插入（`FillRecipeC2SPacket`）先从槽位和合成格拿，不够的部分从随身背包的物品容器里 `extractItem` 补上，直接放进目标槽，不经过玩家背包。
- 抽取用的是背包物品自己暴露的共享 wrapper/handler，不是另建一份：精妙背包对物品栏里的背包会缓存自己的 handler，另建的副本抽完后会被它用旧内容覆盖回去（表现为“填了但背包不消耗”）。
- 总量仍然不够时按原有逻辑退回并中止。

### 流体

- 客户端统计可用流体时，会扫描背包里的流体容器（`FluidUtil.getFluidContained`），参与流体批数计算和配方树识别。
- 服务端灌流体时，背包里的容器也会被 `tryEmptyContainer` 清空；空容器放回背包对应槽，放不回去才交给玩家背包。

## 联机

- 识别依赖精妙背包自己的客户端/服务端协议：只要服务端装了精妙背包本体，识别就能用，不要求服务端装本 jar。
- 从背包抽物品需要服务端也装本 jar；服务端没装时只识别、不抽，不会报错。
- 精妙背包的请求/响应包走反射调用，版本大改时最坏情况是识别失效（会在日志里留一条警告），不会崩溃。

## 主要代码

- 平台钩子：[EmiBackpackReader.java](../../../xplat/src/main/java/dev/emi/emi/platform/EmiBackpackReader.java)
- Forge 实现（反射精妙背包/Curios、内容缓存、请求同步、抽取）：[ForgeBackpackReader.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/ForgeBackpackReader.java)
- 库存接入：[EmiPlayerInventory.java](../../../xplat/src/main/java/dev/emi/emi/api/recipe/EmiPlayerInventory.java) 的 `addBackpackContents`
- 填充规划：[EmiRecipeFiller.java](../../../xplat/src/main/java/dev/emi/emi/registry/EmiRecipeFiller.java) 的 `getStacks`
- 服务端抽取：[FillRecipeC2SPacket.java](../../../xplat/src/main/java/dev/emi/emi/network/FillRecipeC2SPacket.java) 的 `apply`
- 流体：[ForgeFluidFiller.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/ForgeFluidFiller.java)、[FluidFillServer.java](../../../forge/src/main/java/dev/emi/emi/platform/forge/FluidFillServer.java)

## 已知限制

- 背包内容最多每 2 秒同步一次；刚放进背包就立刻看/填，可能最多延迟一次刷新。
- 同时带两个背包、其中一个打开时，去重判断会暂时跳过所有背包内容，可能少算另一个背包。
- 精妙背包或 Curios 的类名/方法变了，反射会失败；失败时退回“只读槽位”，不会崩。
- 背包里的容器被抽空后，空容器优先放回背包原槽；放不回去才进玩家背包。
