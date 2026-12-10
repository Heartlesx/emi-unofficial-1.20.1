# AE 终端网络库存识别

## 现象

在 AE2 的合成终端里打开 EMI 配方树时，网络里明明有材料，总耗材仍显示红色 `0/N`，填充按钮也不亮；把材料拿到物品栏后统计正常，但点填充后合成格收到的是网络里的另一个匹配物品（例如网络里的 GT 木板，而不是物品栏里的橡木木板）。

## 根因

- AE 终端的配方填充由 AE2 自带的 EMI 处理器（`EmiUseCraftingRecipeHandler`）负责，最终发 `FillCraftingGridFromRecipePacket`，由服务端从 ME 网络取料。所以填充用网络物品是 AE 的正常语义。
- EMI 的可用物品快照（`EmiPlayerInventory`）只统计屏幕槽位（物品栏、合成格）。网络库存不在槽位里，配方树、缺料提示和填充按钮都看不见它。
- 两者口径不一致：统计按物品栏，填充按网络。

## 处理口径

打开 AE 终端（任何带客户端仓库的 `MEStorageMenu`）时，把网络存量并入 EMI 的可用物品快照：

- **只统计存量**：`GridInventoryEntry.getStoredAmount() > 0`；「可合成但存量为 0」不算已有。
- **配方树不把网络算成「已有」**：总耗材、已获得、待制作提示仍然只按随身（物品栏 + 背包 + 合成格）计算，保证「缺什么材料要准备」的清单不被清空。
- **待制作提示的「能不能做」也只看随身**：侧栏合成条目的 `可以制作全部 N 份`（绿色）只在随身材料够时出现；如果随身不够、但当前网络能补，改成橙色提示「缺口可由当前网络补足」，不再谎称材料已在手上。
- **侧栏「可合成」列表保持只按随身**（`EmiPlayerInventory.getPredicate` 用不带网络的视图），和改动前一致。
- **网络库存只作提示**：制作模式下，总耗材里缺口能被网络补足的行显示为**橙色**，连网络也不够的显示为**红色**；悬停该行时 tooltip 多一行「网络：N」。具体数量不写在主界面上，保持简洁。
- **填充按钮按「随身 + 网络」判断**，AE 终端里能从网络直接填。
- 配方树变体自动解析（Shift 左键选变体）也认网络，方便直接选网络里有的变体。
- 只处理物品；网络里的流体不在这条链路上。
- 填充本身仍走 AE2 的处理器，从网络取料。

## 实现位置

- `xplat/src/main/java/dev/emi/emi/platform/EmiNetworkReader.java`
  - 平台钩子，返回已缓存的 `Map<EmiStack, EmiStack>` 网络快照；没有实现时为空。
- `forge/src/main/java/dev/emi/emi/platform/forge/ForgeNetworkReader.java`
  - 全反射 AE2：`MEStorageMenu#getClientRepo()` → `IClientRepo#getAllEntries()` → `GridInventoryEntry#getWhat()/getStoredAmount()`。
  - 用 `getAllEntries()` 而不是终端界面上的搜索过滤视图，避免在终端搜索框里输入内容后统计变少。
  - 按当前菜单实例 + 500ms 缓存；悬停填充按钮时 EMI 每帧构造库存，不能每帧重建网络快照。
  - 反射失败只记一次警告并降级为空。
- `EmiPlayerInventory`：网络快照单独存为 `external`，只参与填充/可合成判断和显示，不参与配方树进度；`inventory` 仍然是随身物品。
- `TreeCost.calculateProgress` 只按随身库存计算；`BoMScreen` 用 `external` 给总耗材行上色（橙 = 网络可补，红 = 都不够），tooltip 显示网络数量。
- `EmiFavorites.addSyntheticRecipe` 用 `canCraftCarried` 判定待制作提示的绿色状态；网络能补足时给 `EmiFavorite.Synthetic.networkCovered` 置位，tooltip 显示橙色提示。
- `EmiForge` 注册 `EmiNetworkReader.set(new ForgeNetworkReader())`。

## 与 AE2 自带开关的关系

AE2 自带客户端配置 `exposeInventoryToEmi`（`config/ae2/client.json`，默认 `false`），打开后 AE2 会把完整网络库存塞进它给 EMI 的库存，同时也会影响 EMI 侧栏并可能带来性能问题。

本功能与它互斥：检测到该开关为 `true` 时，`ForgeNetworkReader` 返回空，避免同一份网络物品被算两次。想用最小改动也可以直接打开 AE2 的开关，但侧栏「可合成」会一起变。

## 验证

在 `Sky of Grind`（AE2 15.4.12）确认：

1. 网络里有木板、随身没有：木棍配方树的总耗材显示**橙色** `0/14`，悬停显示「网络：14」；不把木板拿到物品栏也能点填充。
2. 网络和随身都没有的材料显示红色。
3. 物品栏与网络都有同类物品时，随身数量按物品栏算，tooltip 里的网络数量单独列。
4. 在终端搜索框输入过滤词后再打开配方树，网络提示仍是全网络。
5. 不在 AE 终端时，配方树与填充行为与改动前一致。
6. 侧栏「可合成」内容不变。
7. 只有锰粉在随身、其它材料在网络时，不锈钢粉的待制作提示不再显示绿色「可以制作全部」，改为橙色「缺口可由当前网络补足」。

以上行为已在 `Sky of Grind` 游戏内确认正常（2026-12-10）。

## 已知限制

- AE2 版本变化导致反射失效时，只会「识别不到网络」，日志一条警告，不崩游戏。
- 只覆盖 `MEStorageMenu` 系终端；不带客户端仓库的自定义终端不生效。
- 大网络首次枚举有一次性开销，由 500ms 缓存摊平。
